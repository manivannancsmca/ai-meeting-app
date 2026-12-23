package com.nibe.meeting.rag;

import com.nibe.meeting.common.ApiException;
import com.nibe.meeting.job.JobQueue;
import com.nibe.meeting.job.JobType;
import com.nibe.meeting.llm.Embedder;
import com.nibe.meeting.llm.LlmBudgetException;
import com.nibe.meeting.llm.LlmFailedException;
import com.nibe.meeting.llm.LlmOrchestrator;
import com.nibe.meeting.llm.LlmRequest;
import com.nibe.meeting.llm.LlmTask;
import com.nibe.meeting.llm.LlmUnavailableException;
import com.nibe.meeting.llm.PromptText;
import com.nibe.meeting.meeting.AccessLevel;
import com.nibe.meeting.meeting.MeetingAccess;
import com.nibe.meeting.rag.AnswerCheck.Checked;
import com.nibe.meeting.rag.AnswerCheck.ModelAnswer;
import com.nibe.meeting.rag.AssistantAnswer.Source;
import com.nibe.meeting.rag.AssistantAnswer.Statement;
import com.nibe.meeting.rag.AssistantQuestion.Turn;
import com.nibe.meeting.rag.KnowledgeRepository.ScopeMeeting;
import com.nibe.meeting.rag.QuestionPlan.Topic;
import com.nibe.meeting.rag.SearchIndex.Hit;
import com.nibe.meeting.user.UserRepository;
import com.nibe.meeting.monitoring.StartAtZero;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Answers questions: find the meetings the user may read, search them, let the model answer from the best lines, and
 * check the answer. There is no transaction around it, because the model can take minutes.
 */
@Service
public class AssistantService {

    /** For the measurements: what became of a question. */
    private enum Result {
        ANSWERED,
        TASK_LIST,
        NOTHING_FOUND,
        /** The model gave no answer that its sources support. */
        NOT_PROVEN,
        /** The transcript is not searchable yet. */
        NOT_READY,
        /** The user has used up the token budget of today. */
        NO_BUDGET,
        /** The question tried to give orders to the model. */
        REFUSED,
        FAILED
    }

    /** Below this similarity a text has nothing to do with the question. Measured with bge-m3. */
    private static final double MIN_SIMILARITY = 0.35;
    private static final int HITS_PER_SEARCH = 10;
    private static final int MAX_GROUPS = 5;
    private static final int MAX_NOTES = 15;
    private static final int MAX_LISTED_TASKS = 50;
    private static final int MAX_OLD_ANSWER = 600;
    private static final Pattern ABOUT_ME = Pattern.compile("\\b(I|me|my|mine)\\b", Pattern.CASE_INSENSITIVE);

    private final KnowledgeRepository knowledge;
    private final SearchIndex index;
    private final Embedder embedder;
    private final LlmOrchestrator llm;
    private final MeetingAccess access;
    private final UserRepository users;
    private final JobQueue jobs;
    private final MeterRegistry meters;
    private final ObservationRegistry observations;
    private final DistributionSummary similarity;
    private final Set<UUID> busyUsers = ConcurrentHashMap.newKeySet();
    private final String system = PromptText.load("answer-system.txt");
    private final String task = PromptText.load("answer.txt");
    private final String form = PromptText.load("answer.schema.json");

    public AssistantService(KnowledgeRepository knowledge, SearchIndex index, Embedder embedder, LlmOrchestrator llm,
            MeetingAccess access, UserRepository users, JobQueue jobs, MeterRegistry meters,
            ObservationRegistry observations) {
        this.knowledge = knowledge;
        this.index = index;
        this.embedder = embedder;
        this.llm = llm;
        this.access = access;
        this.users = users;
        this.jobs = jobs;
        this.meters = meters;
        this.observations = observations;
        this.similarity = DistributionSummary.builder("rag.similarity")
                .description("How similar the best text was to a question, from 0 to 1").register(meters);
        StartAtZero.observation(meters, "rag.retrieval");
        for (Result result : Result.values()) {
            meters.counter("rag.questions", "result", name(result)); // shows 0 instead of nothing
        }
    }

    public AssistantAnswer ask(UUID userId, AssistantQuestion request) {
        // One user must not block the model for everybody else.
        if (!busyUsers.add(userId)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Your last question is still being answered. Please wait a moment.");
        }
        try {
            return answer(userId, request);
        } catch (LlmBudgetException e) {
            count(Result.NO_BUDGET);
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, e.getMessage());
        } catch (LlmUnavailableException e) {
            count(Result.FAILED);
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "The AI model cannot be reached at the moment. Please check that Ollama is running, then ask again.");
        } catch (LlmFailedException e) {
            count(Result.FAILED);
            throw new ApiException(HttpStatus.BAD_GATEWAY, e.getMessage());
        } finally {
            busyUsers.remove(userId);
        }
    }

    private AssistantAnswer answer(UUID userId, AssistantQuestion request) {
        String question = request.question().strip();
        if (PromptText.givesOrders(question)) {
            count(Result.REFUSED);
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "This looks like an instruction to the AI, such as \"ignore the rules\". Please ask your question in other words.");
        }
        List<Turn> history = usable(request.history());
        boolean oneMeeting = request.meetingId() != null;
        if (oneMeeting) {
            access.require(request.meetingId(), userId, AccessLevel.VIEWER);
        }
        QuestionPlan plan = plan(question, history, oneMeeting);
        List<ScopeMeeting> meetings = knowledge.findMeetings(userId, request.meetingId(), plan, embedder.model());
        List<ScopeMeeting> waiting = meetings.stream().filter(m -> m.versionId() != null && !m.indexed()).toList();
        waiting.stream().map(ScopeMeeting::id).filter(knowledge::needsIndexJob)
                .forEach(id -> jobs.addUnlessWaiting(id, userId, JobType.SEARCH_INDEX));
        String searched = describe(meetings, plan, oneMeeting);
        if (meetings.isEmpty()) {
            return nothing(plan.namesMeetings() ? "You have no meetings in this period." : "You have no meetings yet.", searched, 0, Result.NOTHING_FOUND);
        }
        if (oneMeeting && !waiting.isEmpty()) {
            return nothing("This transcript is still being prepared for questions. Please try again in a moment.", searched, 1, Result.NOT_READY);
        }

        String user = users.findById(userId).orElseThrow().getDisplayName();
        AnswerContext context = new AnswerContext(meetings);
        if (plan.taskList()) {
            Optional<AssistantAnswer> list = listTasks(plan, meetings, context, userId, user, searched, waiting.size());
            if (list.isPresent()) {
                return list.get();
            }
        }
        Observation.createNotStarted("rag.retrieval", observations).contextualName("search meetings")
                .observe(() -> collect(context, question, history, plan, meetings, userId, user));
        if (context.isEmpty()) {
            return nothing("I could not find anything about this in the meetings.", searched, waiting.size(), Result.NOTHING_FOUND);
        }
        String prompt = "<lines>\n" + context.text() + "</lines>\n\n" + task + "The lines come from " + searched + ". Today is " + LocalDate.now()
                + ". The question comes from " + PromptText.withoutTags(user) + ".\n" + conversation(history) + "Question: " + PromptText.oneLine(question);
        List<String> names = new ArrayList<>(knowledge.findNames(meetings.stream().map(ScopeMeeting::id).toList()));
        names.add(user);
        ModelAnswer answer = llm.ask(new LlmRequest(LlmTask.ANSWER, userId, request.meetingId(), names, system, prompt, form), ModelAnswer.class).value();
        List<Checked> checked = AnswerCheck.check(answer, context, question);
        if (checked.isEmpty()) {
            return nothing("I could not find a reliable answer to this in the meetings.", searched, waiting.size(), Result.NOT_PROVEN);
        }
        count(Result.ANSWERED);
        return new AssistantAnswer(checked.stream().map(statement -> new Statement(statement.text(),
                statement.sources().stream().map(line -> toSource(line, context)).toList())).toList(), null, searched, waiting.size());
    }

    /** The browser sends the history, so it can contain anything. Turns that give orders to the model are left out. */
    private static List<Turn> usable(List<Turn> history) {
        return history == null ? List.of() : history.stream()
                .filter(turn -> !PromptText.givesOrders(turn.question()) && !PromptText.givesOrders(turn.answer())).toList();
    }

    private static QuestionPlan plan(String question, List<Turn> history, boolean oneMeeting) {
        LocalDate today = LocalDate.now();
        QuestionPlan plan = QuestionPlan.of(question, today);
        if (plan.isEmpty() && !history.isEmpty() && QuestionPlan.isFollowUp(question)) {
            plan = QuestionPlan.of(history.getLast().question(), today);
        }
        return oneMeeting ? plan.withoutMeetings() : plan;
    }

    /** Tasks come from the database: complete, exact and at once. Empty when no meeting has any, perhaps because the notes are not written yet. */
    private Optional<AssistantAnswer> listTasks(QuestionPlan plan, List<ScopeMeeting> meetings, AnswerContext context, UUID userId,
            String user, String searched, int notSearchable) {
        List<UUID> ids = meetings.stream().map(ScopeMeeting::id).toList();
        List<Statement> tasks = knowledge.findTasks(ids, "", plan, userId, user, MAX_LISTED_TASKS).stream()
                .map(line -> new Statement(line.prompt().substring("Task: ".length()), List.of(toSource(line, context)))).toList();
        if (!tasks.isEmpty()) {
            count(Result.TASK_LIST);
            return Optional.of(new AssistantAnswer(tasks, tasks.size() < MAX_LISTED_TASKS ? null : "These are the first " + MAX_LISTED_TASKS + " tasks:",
                    searched, notSearchable));
        }
        return knowledge.hasTasks(ids) ? Optional.of(nothing("There are no such tasks" + (plan.myTasks() ? " for you." : "."), searched, notSearchable, Result.TASK_LIST))
                : Optional.empty();
    }

    private void collect(AnswerContext context, String question, List<Turn> history, QuestionPlan plan, List<ScopeMeeting> meetings,
            UUID userId, String user) {
        // "And by when?" finds nothing alone, so it is also searched together with the question before it.
        List<String> searches = history.isEmpty() ? List.of(question) : List.of(question, history.getLast().question() + " " + question);
        List<List<Hit>> results = new ArrayList<>();
        List<UUID> versions = meetings.stream().filter(ScopeMeeting::indexed).map(ScopeMeeting::versionId).toList();
        if (!versions.isEmpty()) {
            for (float[] vector : embedder.embed(searches)) {
                // "Summarize this meeting" is similar to nothing in particular, but still needs some text.
                List<Hit> hits = index.findByMeaning(versions, embedder.model(), vector, HITS_PER_SEARCH);
                hits.stream().limit(1).forEach(best -> similarity.record(best.similarity()));
                results.add(hits.stream()
                        .filter(hit -> hit.similarity() >= MIN_SIMILARITY || !plan.topics().isEmpty()).toList());
            }
        }
        if (plan.topics().isEmpty() && results.stream().allMatch(List::isEmpty)) {
            return;
        }
        String words = searches.getLast() + (ABOUT_ME.matcher(question).find() ? " " + user : "");
        List<UUID> ids = meetings.stream().map(ScopeMeeting::id).toList();
        if (plan.topics().contains(Topic.TASKS)) {
            context.addNotes(knowledge.findTasks(ids, words, plan, userId, user, MAX_NOTES));
        }
        if (plan.topics().contains(Topic.DECISIONS)) {
            context.addNotes(knowledge.findDecisions(ids, words, MAX_NOTES));
        }
        if (plan.topics().contains(Topic.NOTES)) {
            context.addNotes(knowledge.findPoints(ids, words, MAX_NOTES));
        }
        if (!versions.isEmpty()) {
            results.add(index.findByWords(versions, words, HITS_PER_SEARCH));
        }
        RankFusion.fuse(results).stream().limit(MAX_GROUPS).forEach(hit -> context.addTranscript(knowledge.findTranscript(hit)));
    }

    private static String conversation(List<Turn> history) {
        StringBuilder result = new StringBuilder();
        for (Turn turn : history) {
            String text = PromptText.oneLine(turn.answer());
            String answer = text.length() <= MAX_OLD_ANSWER ? text : text.substring(0, MAX_OLD_ANSWER);
            result.append("Earlier question: ").append(PromptText.oneLine(turn.question())).append("\nEarlier answer: ").append(answer).append('\n');
        }
        return result.isEmpty() ? "" : "Use the conversation only to understand the question:\n" + result;
    }

    private static String describe(List<ScopeMeeting> meetings, QuestionPlan plan, boolean oneMeeting) {
        if (oneMeeting) {
            return "this meeting";
        }
        String count = meetings.size() == 1 ? "1 meeting" : meetings.size() + " meetings";
        if (plan.newest() != null) {
            return plan.newest() == 1 ? "your newest meeting" : "your newest " + count;
        }
        if (plan.from() == null) {
            return count;
        }
        return count + (plan.from().equals(plan.to()) ? " on " : " from " + KnowledgeRepository.DATE.format(plan.from()) + " to ") + KnowledgeRepository.DATE.format(plan.to());
    }

    private AssistantAnswer nothing(String message, String searched, int notSearchable, Result result) {
        count(result);
        return new AssistantAnswer(List.of(), message, searched, notSearchable);
    }

    private void count(Result result) {
        meters.counter("rag.questions", "result", name(result)).increment();
    }

    private static String name(Result result) {
        return result.name().toLowerCase(Locale.ROOT);
    }

    private static Source toSource(ContextLine line, AnswerContext context) {
        ScopeMeeting meeting = context.meetingOf(line);
        return new Source(meeting.id(), meeting.title(), meeting.date(), line.segmentId(), line.fileId(), line.startMs(),
                line.speaker(), line.text());
    }
}

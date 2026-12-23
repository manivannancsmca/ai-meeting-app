package com.nibe.meeting.insight;

import com.nibe.meeting.common.Sha256;
import com.nibe.meeting.insight.MeetingNotes.Action;
import com.nibe.meeting.insight.MeetingNotes.Choice;
import com.nibe.meeting.insight.MeetingNotes.Point;
import com.nibe.meeting.job.JobProgress;
import com.nibe.meeting.llm.LlmAnswer;
import com.nibe.meeting.llm.LlmOrchestrator;
import com.nibe.meeting.llm.LlmRequest;
import com.nibe.meeting.llm.LlmTask;
import com.nibe.meeting.llm.PromptText;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Asks the language model for notes and keeps only what the transcript supports. */
@Component
public class InsightGenerator {

    private static final int MAX_TITLE = 300;
    /** Such as "bye". Only for the Latin alphabet, because some languages write without spaces. */
    private static final Pattern SINGLE_WORD = Pattern.compile("\\p{IsLatin}+\\W*");

    private final LlmOrchestrator llm;
    private final NotesCache cache;
    private final int partBytes;
    private final String system = PromptText.load("system.txt");

    public InsightGenerator(LlmOrchestrator llm, NotesCache cache, @Value("${app.notes.part-bytes}") int partBytes) {
        this.llm = llm;
        this.cache = cache;
        this.partBytes = partBytes;
    }

    /** @param userId the person whose token budget is used */
    MeetingNotes generate(MeetingSource source, UUID userId, JobProgress progress) {
        List<Point> points = new ArrayList<>();
        List<Action> actions = new ArrayList<>();
        List<Choice> decisions = new ArrayList<>();
        Set<String> used = new HashSet<>();
        List<TranscriptPart> parts = TranscriptPart.split(source.segments(), partBytes);
        int steps = parts.size() * 3 + 1;
        int step = 0;
        for (TranscriptPart part : parts) {
            // The transcript comes first and the task last: Ollama then reads the transcript only once for all three.
            String transcript = "<transcript>\n" + part.text() + "</transcript>\n\n";
            progress.report(100 * step++ / steps);
            addPoints(points, part, ask(LlmTask.MEETING_NOTES, "meeting-notes", source, userId, transcript, used, ModelAnswers.Notes.class).value());
            progress.report(100 * step++ / steps);
            addActions(actions, part, source,
                    ask(LlmTask.ACTION_ITEMS, "action-items", source, userId, transcript, used, ModelAnswers.ActionItems.class).value());
            progress.report(100 * step++ / steps);
            addDecisions(decisions, part, source,
                    ask(LlmTask.DECISIONS, "decisions", source, userId, transcript, used, ModelAnswers.Decisions.class).value());
        }
        decisions.removeIf(d -> d.type() == DecisionType.PROPOSED && (isTask(d, actions) || Evidence.isAboutOnePerson(d.title(), source.people())));
        progress.report(100 * step / steps);
        // The overview is written from the checked notes, so that rejected claims cannot come back.
        LlmAnswer<ModelAnswers.Overview> answer = ask(LlmTask.OVERVIEW, "overview", source, userId,
                "<notes>\nTitle: " + PromptText.withoutTags(source.title()) + "\n" + notesText(points, actions, decisions) + "</notes>\n\n", used, ModelAnswers.Overview.class);
        cache.keepOnly(source.meetingId(), used);
        String overview = Evidence.overview(answer.value().overview(), decisions.stream().map(Choice::type).toList());
        return new MeetingNotes(answer.model(), Evidence.clean(answer.value().objective()),
                overview == null ? "No summary could be written for this transcript." : overview, points, actions, decisions);
    }

    /** Asks the model, unless it has already answered exactly the same request for this meeting. */
    private <T> LlmAnswer<T> ask(LlmTask task, String name, MeetingSource source, UUID userId, String content, Set<String> used,
            Class<T> type) {
        String request = content + PromptText.load(name + ".txt");
        String form = PromptText.load(name + ".schema.json");
        String hash = Sha256.of(String.join("\n", llm.modelsFor(task).toString(), system, request, form));
        used.add(hash);
        return cache.find(source.meetingId(), hash, type).orElseGet(() -> {
            List<String> names = source.people().stream().map(MeetingSource.Person::name).toList();
            LlmAnswer<T> answer = llm.ask(new LlmRequest(task, userId, source.meetingId(), names, system, request, form), type);
            cache.add(source.meetingId(), hash, answer);
            return answer;
        });
    }

    private static void addPoints(List<Point> points, TranscriptPart part, ModelAnswers.Notes notes) {
        addPoints(points, part, PointKind.TOPIC, notes.topics());
        addPoints(points, part, PointKind.POINT, notes.points());
        addPoints(points, part, PointKind.QUESTION, notes.questions());
        addPoints(points, part, PointKind.RISK, notes.risks());
        addPoints(points, part, PointKind.NEXT_STEP, notes.nextSteps());
    }

    private static void addPoints(List<Point> points, TranscriptPart part, PointKind kind, List<ModelAnswers.Entry> entries) {
        Set<String> known = new HashSet<>();
        points.stream().filter(p -> p.kind() == kind).forEach(p -> known.add(key(p.text())));
        for (ModelAnswers.Entry entry : orEmpty(entries)) {
            String text = Evidence.clean(entry.text());
            boolean fragment = kind != PointKind.TOPIC && text != null && SINGLE_WORD.matcher(text).matches();
            if (text != null && !fragment && known.add(key(text))) {
                part.segmentAt(entry.line()).ifPresent(segment -> points.add(new Point(kind, segment, text)));
            }
        }
    }

    private static void addActions(List<Action> actions, TranscriptPart part, MeetingSource source, ModelAnswers.ActionItems answer) {
        Set<String> known = new HashSet<>();
        actions.forEach(a -> known.add(key(a.title())));
        for (ModelAnswers.ActionItems.Item item : orEmpty(answer.actionItems())) {
            String title = title(item.title());
            if (title != null && known.add(key(title))) {
                String due = Evidence.dueText(item.due(), part, item.line());
                part.segmentAt(item.line()).ifPresent(segment -> actions.add(new Action(segment, title,
                        Evidence.clean(item.description()),
                        Evidence.assignment(item.assignee(), part, segment, source.people()),
                        DueDates.parse(due, source.meetingDate()), due,
                        item.priority() == null ? Priority.MEDIUM : item.priority())));
            }
        }
    }

    private static void addDecisions(List<Choice> decisions, TranscriptPart part, MeetingSource source, ModelAnswers.Decisions answer) {
        Set<String> known = new HashSet<>();
        decisions.forEach(d -> known.add(key(d.title())));
        for (ModelAnswers.Decisions.Item item : orEmpty(answer.decisions())) {
            String title = title(item.title());
            if (title != null && known.add(key(title))) {
                part.segmentAt(item.line()).ifPresent(segment -> decisions.add(new Choice(segment, title,
                        Evidence.clean(item.description()), Evidence.decisionType(item.type(), title, part, item.line()),
                        Evidence.knownName(item.owner(), part, source.people()),
                        item.category() == null ? DecisionCategory.OTHER : item.category())));
            }
        }
    }

    /** Models also list accepted tasks as proposals. Such an entry has no word that the task does not have. */
    private static boolean isTask(Choice decision, List<Action> actions) {
        List<String> words = List.of(key(decision.title()).split(" "));
        return actions.stream().anyMatch(a -> List.of(key(a.title()).split(" ")).containsAll(words));
    }

    /** The most important notes first. The rest is left out when a very long meeting has too many. */
    private static String notesText(List<Point> points, List<Action> actions, List<Choice> decisions) {
        List<String> lines = new ArrayList<>();
        points.stream().filter(p -> p.kind() == PointKind.TOPIC).forEach(p -> lines.add("Topic: " + p.text()));
        decisions.forEach(d -> lines.add(label(d.type()) + ": " + d.title()
                + (d.description() == null ? "" : ". " + d.description())));
        points.stream().filter(p -> p.kind() == PointKind.RISK).forEach(p -> lines.add("Risk: " + p.text()));
        actions.forEach(a -> lines.add("Task: " + a.title()));
        points.stream().filter(p -> p.kind() == PointKind.POINT).forEach(p -> lines.add("Fact: " + p.text()));
        points.stream().filter(p -> p.kind() == PointKind.QUESTION).forEach(p -> lines.add("Open question: " + p.text()));
        StringBuilder result = new StringBuilder();
        for (String line : lines) {
            if ((result.length() + line.length()) * 3 > TranscriptPart.MAX_BYTES * 2) {
                break;
            }
            result.append(line).append('\n');
        }
        return result.toString();
    }

    private static String label(DecisionType type) {
        return switch (type) {
            case CONFIRMED -> "Decided";
            case PROPOSED -> "Proposed";
            case OPEN -> "Not decided yet";
            case REJECTED -> "Proposal that was refused";
        };
    }

    private static String title(String text) {
        String title = Evidence.clean(text);
        return title == null || title.length() <= MAX_TITLE ? title : title.substring(0, MAX_TITLE);
    }

    private static String key(String text) {
        return text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").strip();
    }

    private static <T> List<T> orEmpty(List<T> list) {
        return list == null ? List.of() : list;
    }
}

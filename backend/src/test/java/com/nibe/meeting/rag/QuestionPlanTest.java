package com.nibe.meeting.rag;

import static org.assertj.core.api.Assertions.assertThat;

import com.nibe.meeting.rag.QuestionPlan.Topic;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class QuestionPlanTest {

    private static final LocalDate WEDNESDAY = LocalDate.of(2026, 12, 23);

    @ParameterizedTest
    @CsvSource(textBlock = """
            What did we discuss in last week's project meeting?, 2026-12-14, 2026-12-20
            What happened yesterday?,                            2026-12-22, 2026-12-22
            Summarize the last two weeks,                        2026-12-09, 2026-12-23
            What was decided last month?,                        2026-11-01, 2026-11-30
            What was said in this week's meetings?,              2026-12-21, 2026-12-23
            """)
    void readsThePeriod(String question, LocalDate from, LocalDate to) {
        QuestionPlan plan = QuestionPlan.of(question, WEDNESDAY);
        assertThat(plan.from()).isEqualTo(from);
        assertThat(plan.to()).isEqualTo(to);
        assertThat(plan.newest()).isNull();
    }

    @Test
    void readsTheNumberOfMeetings() {
        assertThat(QuestionPlan.of("What issues were discussed across the last five meetings?", WEDNESDAY).newest()).isEqualTo(5);
        assertThat(QuestionPlan.of("What were the pending action items from the previous meeting?", WEDNESDAY).newest()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"What is due this week?", "What did Lena say in the last meeting about payments?",
        "When is the portal released?", "What do we plan for next month?"})
    void doesNotLimitTheMeetingsByMistake(String question) {
        assertThat(QuestionPlan.of(question, WEDNESDAY).namesMeetings()).isFalse();
    }

    @Test
    void readsTheTopics() {
        assertThat(QuestionPlan.of("What decisions were made about the payment module?", WEDNESDAY).topics()).containsExactly(Topic.DECISIONS);
        assertThat(QuestionPlan.of("Who was assigned the database migration task?", WEDNESDAY).topics()).containsExactly(Topic.TASKS);
        assertThat(QuestionPlan.of("Summarize this meeting", WEDNESDAY).topics()).containsExactly(Topic.NOTES);
        assertThat(QuestionPlan.of("What does the tool cost?", WEDNESDAY).topics()).isEmpty();
        assertThat(QuestionPlan.of("Which tasks are still open?", WEDNESDAY).openTasksOnly()).isTrue();
        assertThat(QuestionPlan.of("List all tasks", WEDNESDAY).openTasksOnly()).isFalse();
    }

    @Test
    void recognizesQuestionsThatOnlyAskForTasks() {
        for (String question : List.of("What are my open tasks?", "List all action items", "What tasks do I have?",
                "What were the pending action items from the previous meeting?", "Show the tasks of the last two weeks.")) {
            assertThat(QuestionPlan.of(question, WEDNESDAY).taskList()).as(question).isTrue();
        }
        for (String question : List.of("Who was assigned the database migration task?", "What are the open tasks of Lena?",
                "Which tasks are overdue?", "What is open?", "What was decided?")) {
            assertThat(QuestionPlan.of(question, WEDNESDAY).taskList()).as(question).isFalse();
        }
        assertThat(QuestionPlan.of("What are my open tasks?", WEDNESDAY).myTasks()).isTrue();
        assertThat(QuestionPlan.of("List all tasks", WEDNESDAY).myTasks()).isFalse();
    }

    @Test
    void recognizesFollowUpQuestions() {
        assertThat(QuestionPlan.isFollowUp("And by when?")).isTrue();
        assertThat(QuestionPlan.isFollowUp("Did we decide to buy it?")).isTrue();
        assertThat(QuestionPlan.isFollowUp("When is the portal released?")).isFalse();
    }
}

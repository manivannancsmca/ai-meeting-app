package com.nibe.meeting.insight;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nibe.meeting.insight.MeetingSource.Person;
import com.nibe.meeting.llm.LlmBudgetException;
import com.nibe.meeting.llm.LlmOrchestrator;
import com.nibe.meeting.llm.LlmRequest;
import com.nibe.meeting.transcript.ParsedSegment;
import com.nibe.meeting.transcript.TranscriptSegment;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class InsightGeneratorTest {

    /** Without the names, they would not be hidden from a model outside of this computer. */
    @Test
    void tellsWhoIsInTheMeeting() {
        LlmOrchestrator llm = mock(LlmOrchestrator.class);
        when(llm.ask(any(), any())).thenThrow(new LlmBudgetException("stop here"));
        var line = new TranscriptSegment(null, null, 0, new ParsedSegment(null, null, null, "Hello"));
        var source = new MeetingSource(UUID.randomUUID(), UUID.randomUUID(), "Demo", LocalDate.of(2026, 12, 1),
                List.of(new Person("Ana Silva", null), new Person("Ravi", null)), List.of(line));
        assertThatThrownBy(() -> new InsightGenerator(llm, mock(NotesCache.class), 6000).generate(source, UUID.randomUUID(), percent -> { }))
                .isInstanceOf(LlmBudgetException.class);
        var request = ArgumentCaptor.forClass(LlmRequest.class);
        verify(llm).ask(request.capture(), any());
        assertThat(request.getValue().names()).containsExactly("Ana Silva", "Ravi");
    }
}

package com.nibe.meeting.insight;

import com.nibe.meeting.transcript.TranscriptSegment;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** The checked result of one generation, ready to be stored. */
record MeetingNotes(String model, String objective, String overview, List<Point> points, List<Action> actions,
        List<Choice> decisions) {

    record Point(PointKind kind, TranscriptSegment segment, String text) {
    }

    record Action(TranscriptSegment segment, String title, String description, Assignment assignment,
            LocalDate dueDate, String dueText, Priority priority) {
    }

    record Choice(TranscriptSegment segment, String title, String description, DecisionType type, String owner,
            DecisionCategory category) {
    }

    /**
     * @param name              null when nobody was named
     * @param participantId     the participant with this name, or null
     * @param needsConfirmation true when the transcript does not clearly support the name
     */
    record Assignment(String name, UUID participantId, boolean needsConfirmation) {
    }
}

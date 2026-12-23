package com.nibe.meeting.insight;

import com.nibe.meeting.common.BaseEntity;
import com.nibe.meeting.transcript.TranscriptSegment;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MappedSuperclass;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.hibernate.annotations.UpdateTimestamp;

/** What action items and decisions have in common. Both can come from the AI or from a person. */
@MappedSuperclass
abstract class MeetingItem extends BaseEntity {

    private UUID meetingId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "segment_id")
    private TranscriptSegment segment;

    private String title;

    /** What the AI wrote, or null if a person created the item. */
    private String originalTitle;

    private String description;

    /** True as soon as a person has changed the item. It is then never replaced by the AI. */
    private boolean edited;

    /** A removed AI item stays in the table, so that the next generation does not bring it back. */
    private boolean removed;

    @UpdateTimestamp
    private Instant updatedAt;

    protected MeetingItem() {
    }

    /** @param segment the proof for an AI item, or null for an item created by a person */
    protected MeetingItem(UUID meetingId, TranscriptSegment segment, String title, String description) {
        this.meetingId = meetingId;
        this.segment = segment;
        this.title = title;
        this.originalTitle = segment == null ? null : title;
        this.description = description;
    }

    protected void edit(String title, String description) {
        this.title = title;
        this.description = description;
        this.edited = true;
    }

    void remove() {
        this.removed = true;
    }

    /** True when the AI found the same thing again: the same place in the meeting and mostly the same words. */
    boolean isSameAs(TranscriptSegment otherSegment, String otherTitle) {
        if (originalTitle == null) {
            return title.equalsIgnoreCase(otherTitle);
        }
        Set<String> mine = words(originalTitle);
        Set<String> other = words(otherTitle);
        Set<String> common = new HashSet<>(mine);
        common.retainAll(other);
        boolean similar = 2 * common.size() >= Math.min(mine.size(), other.size());
        boolean samePlace = segment.getText().equals(otherSegment.getText())
                || segment.getStartMs() != null && segment.getStartMs().equals(otherSegment.getStartMs());
        return originalTitle.equalsIgnoreCase(otherTitle) || samePlace && similar;
    }

    private static Set<String> words(String text) {
        return Arrays.stream(text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+"))
                .filter(word -> word.length() > 2).collect(Collectors.toSet());
    }

    boolean isFromAi() {
        return originalTitle != null;
    }

    public UUID getMeetingId() {
        return meetingId;
    }

    public TranscriptSegment getSegment() {
        return segment;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public boolean isRemoved() {
        return removed;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}

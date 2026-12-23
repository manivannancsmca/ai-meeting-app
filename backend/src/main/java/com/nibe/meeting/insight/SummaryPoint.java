package com.nibe.meeting.insight;

import com.nibe.meeting.common.BaseEntity;
import com.nibe.meeting.transcript.TranscriptSegment;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "summary_points")
public class SummaryPoint extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "summary_id")
    private Summary summary;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "segment_id")
    private TranscriptSegment segment;

    @Enumerated(EnumType.STRING)
    private PointKind kind;

    private int position;
    private String text;

    protected SummaryPoint() {
    }

    SummaryPoint(Summary summary, int position, MeetingNotes.Point point) {
        this.summary = summary;
        this.position = position;
        this.segment = point.segment();
        this.kind = point.kind();
        this.text = point.text();
    }

    public TranscriptSegment getSegment() {
        return segment;
    }

    public PointKind getKind() {
        return kind;
    }

    public String getText() {
        return text;
    }
}

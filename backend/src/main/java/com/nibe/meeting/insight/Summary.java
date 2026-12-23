package com.nibe.meeting.insight;

import com.nibe.meeting.common.BaseEntity;
import com.nibe.meeting.transcript.TranscriptVersion;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** One version of a meeting summary. Versions never change: generating again creates the next one. */
@Entity
@Table(name = "meeting_summaries")
public class Summary extends BaseEntity {

    private UUID meetingId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "transcript_version_id")
    private TranscriptVersion transcriptVersion;

    private int versionNumber;
    private String objective;
    private String overview;
    private String llmModel;

    @OneToMany(mappedBy = "summary", cascade = CascadeType.PERSIST)
    @OrderBy("position")
    private List<SummaryPoint> points = new ArrayList<>();

    protected Summary() {
    }

    Summary(UUID meetingId, TranscriptVersion transcriptVersion, int versionNumber, MeetingNotes notes) {
        this.meetingId = meetingId;
        this.transcriptVersion = transcriptVersion;
        this.versionNumber = versionNumber;
        this.objective = notes.objective();
        this.overview = notes.overview();
        this.llmModel = notes.model();
        notes.points().forEach(point -> points.add(new SummaryPoint(this, points.size(), point)));
    }

    public TranscriptVersion getTranscriptVersion() {
        return transcriptVersion;
    }

    public int getVersionNumber() {
        return versionNumber;
    }

    public String getObjective() {
        return objective;
    }

    public String getOverview() {
        return overview;
    }

    public String getLlmModel() {
        return llmModel;
    }

    public List<SummaryPoint> getPoints() {
        return points;
    }
}

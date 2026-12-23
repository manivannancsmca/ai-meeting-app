package com.nibe.meeting.transcript;

import com.nibe.meeting.common.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "transcript_segments")
public class TranscriptSegment extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "version_id")
    private TranscriptVersion version;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "speaker_id")
    private Speaker speaker;

    private int position;
    private Long startMs;
    private Long endMs;
    private String text;
    private Float confidence;

    protected TranscriptSegment() {
    }

    public TranscriptSegment(TranscriptVersion version, Speaker speaker, int position, ParsedSegment parsed) {
        this.version = version;
        this.speaker = speaker;
        this.position = position;
        this.startMs = parsed.startMs();
        this.endMs = parsed.endMs();
        this.text = parsed.text();
        this.confidence = parsed.confidence();
    }

    public TranscriptVersion getVersion() {
        return version;
    }

    public Speaker getSpeaker() {
        return speaker;
    }

    public Long getStartMs() {
        return startMs;
    }

    public Long getEndMs() {
        return endMs;
    }

    public String getText() {
        return text;
    }

    public Float getConfidence() {
        return confidence;
    }

    public ParsedSegment toParsed() {
        return new ParsedSegment(speaker == null ? null : speaker.getLabel(), startMs, endMs, text, confidence);
    }
}

package com.nibe.meeting.transcript;

import com.nibe.meeting.common.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

/** A voice in one meeting. The label comes from the transcript and does not prove a real identity. */
@Entity
@Table(name = "meeting_speakers")
public class Speaker extends BaseEntity {

    private UUID meetingId;
    private String label;

    protected Speaker() {
    }

    public Speaker(UUID meetingId, String label) {
        this.meetingId = meetingId;
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}

package com.nibe.meeting.transcript;

import com.nibe.meeting.common.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.UUID;

/** One state of a transcript. Versions never change: a correction creates the next one. */
@Entity
@Table(name = "transcript_versions")
public class TranscriptVersion extends BaseEntity {

    private UUID meetingId;
    private UUID sourceFileId;
    private int versionNumber;

    @Enumerated(EnumType.STRING)
    private TranscriptOrigin origin;

    private UUID createdBy;
    private String language;
    private String speechModel;

    /** Only for RESTORE: the version that this one repeats. */
    private Integer restoredVersion;

    protected TranscriptVersion() {
    }

    private TranscriptVersion(UUID meetingId, UUID sourceFileId, TranscriptOrigin origin) {
        this.meetingId = meetingId;
        this.sourceFileId = sourceFileId;
        this.origin = origin;
    }

    static TranscriptVersion imported(UUID meetingId, UUID sourceFileId) {
        return new TranscriptVersion(meetingId, sourceFileId, TranscriptOrigin.IMPORT);
    }

    static TranscriptVersion transcribed(UUID meetingId, UUID sourceFileId, String language, String speechModel) {
        TranscriptVersion version = new TranscriptVersion(meetingId, sourceFileId, TranscriptOrigin.SPEECH);
        version.language = language;
        version.speechModel = speechModel;
        return version;
    }

    /** A correction of this version. It keeps where the text originally came from. */
    TranscriptVersion editedBy(UUID userId) {
        return followedBy(TranscriptOrigin.EDIT, userId);
    }

    /** A copy of this version that becomes the current one. */
    TranscriptVersion restoredBy(UUID userId) {
        TranscriptVersion version = followedBy(TranscriptOrigin.RESTORE, userId);
        version.restoredVersion = versionNumber;
        return version;
    }

    private TranscriptVersion followedBy(TranscriptOrigin origin, UUID userId) {
        TranscriptVersion version = new TranscriptVersion(meetingId, sourceFileId, origin);
        version.language = language;
        version.speechModel = speechModel;
        version.createdBy = userId;
        return version;
    }

    void setVersionNumber(int versionNumber) {
        this.versionNumber = versionNumber;
    }

    public UUID getMeetingId() {
        return meetingId;
    }

    public UUID getSourceFileId() {
        return sourceFileId;
    }

    public int getVersionNumber() {
        return versionNumber;
    }

    public TranscriptOrigin getOrigin() {
        return origin;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public Integer getRestoredVersion() {
        return restoredVersion;
    }

    public String getLanguage() {
        return language;
    }
}

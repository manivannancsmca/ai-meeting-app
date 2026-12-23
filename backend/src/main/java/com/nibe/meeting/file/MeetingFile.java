package com.nibe.meeting.file;

import com.nibe.meeting.common.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "meeting_files")
public class MeetingFile extends BaseEntity {

    private UUID meetingId;
    private UUID uploadedBy;

    @Enumerated(EnumType.STRING)
    private FileType fileType;

    private String originalName;
    private long sizeBytes;

    @JdbcTypeCode(SqlTypes.CHAR)
    private String sha256;

    private String storageKey;
    private String language;

    protected MeetingFile() {
    }

    public MeetingFile(UUID meetingId, UUID uploadedBy, FileType fileType, String originalName, long sizeBytes,
            String sha256, String storageKey) {
        this.meetingId = meetingId;
        this.uploadedBy = uploadedBy;
        this.fileType = fileType;
        this.originalName = originalName;
        this.sizeBytes = sizeBytes;
        this.sha256 = sha256;
        this.storageKey = storageKey;
    }

    public UUID getMeetingId() {
        return meetingId;
    }

    public UUID getUploadedBy() {
        return uploadedBy;
    }

    public FileType getFileType() {
        return fileType;
    }

    public String getOriginalName() {
        return originalName;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public String getStorageKey() {
        return storageKey;
    }

    /** Language code chosen by a user, or null when the speech model detects it. */
    public String getLanguage() {
        return language;
    }

    void setLanguage(String language) {
        this.language = language;
    }
}

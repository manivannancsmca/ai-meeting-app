package com.nibe.meeting.file;

import com.nibe.meeting.job.JobView;
import java.time.Instant;
import java.util.UUID;

/**
 * @param canDelete true when the current user may delete this file
 * @param job       processing state, or null when the file needs no processing
 */
public record FileResponse(
        UUID id, String name, FileType.Kind kind, String contentType, long sizeBytes, Instant uploadedAt,
        boolean canDelete, JobView job) {

    static FileResponse from(MeetingFile file, boolean canDelete, JobView job) {
        return new FileResponse(file.getId(), file.getOriginalName(), file.getFileType().kind(),
                file.getFileType().contentType(), file.getSizeBytes(), file.getCreatedAt(), canDelete, job);
    }
}

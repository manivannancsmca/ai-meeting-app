package com.nibe.meeting.file;

import com.nibe.meeting.audit.AuditAction;
import com.nibe.meeting.audit.AuditService;
import com.nibe.meeting.common.ApiException;
import com.nibe.meeting.job.JobQueue;
import com.nibe.meeting.job.JobType;
import com.nibe.meeting.job.JobView;
import com.nibe.meeting.meeting.AccessLevel;
import com.nibe.meeting.meeting.MeetingAccess;
import com.nibe.meeting.meeting.MeetingRepository;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

@Service
public class FileService {

    private static final long MAX_TRANSCRIPT_BYTES = 20L * 1024 * 1024;
    private static final int MAX_NAME_LENGTH = 255;

    /** What users can choose for a recording. The same list is in frontend/src/utils/languages.js. */
    private static final Set<String> LANGUAGES = Set.of("ar", "bn", "de", "en", "es", "fr", "gu", "hi", "id", "it", "ja",
            "kn", "ko", "ml", "mr", "nl", "pa", "pt", "ru", "ta", "te", "tr", "ur", "zh");

    private final MeetingFileRepository files;
    private final MeetingAccess access;
    private final MeetingRepository meetings;
    private final FileStorage storage;
    private final FileLinks links;
    private final JobQueue jobs;
    private final AuditService audit;
    private final TransactionTemplate transaction;
    private final MeterRegistry meters;

    public FileService(MeetingFileRepository files, MeetingAccess access, MeetingRepository meetings, FileStorage storage, FileLinks links, JobQueue jobs,
            AuditService audit, TransactionTemplate transaction, MeterRegistry meters) {
        this.files = files;
        this.access = access;
        this.meetings = meetings;
        this.storage = storage;
        this.links = links;
        this.jobs = jobs;
        this.audit = audit;
        this.transaction = transaction;
        this.meters = meters;
        for (FileType.Kind kind : FileType.Kind.values()) {
            countUploads(kind, 0); // shows 0 instead of nothing
        }
    }

    public List<FileResponse> list(UUID meetingId, UUID userId) {
        AccessLevel level = access.levelOf(access.require(meetingId, userId, AccessLevel.VIEWER), userId);
        Map<UUID, JobView> jobByFile = jobs.findByMeeting(meetingId).stream()
                .filter(job -> job.fileId() != null)
                .collect(Collectors.toMap(JobView::fileId, job -> job, (older, newer) -> newer));
        return files.findByMeetingIdOrderByCreatedAtDesc(meetingId).stream()
                .map(file -> FileResponse.from(file, mayDelete(file, userId, level), jobByFile.get(file.getId()))).toList();
    }

    /** Not one transaction: a large copy must not keep a database connection busy. */
    public FileResponse upload(UUID meetingId, UUID userId, MultipartFile upload, String language) throws IOException {
        access.require(meetingId, userId, AccessLevel.EDITOR);
        String name = cleanName(upload.getOriginalFilename());
        FileType type = checkType(name, upload);
        String spoken = type.kind() == FileType.Kind.RECORDING ? checkLanguage(language) : null;
        String sha256 = sha256(upload);
        if (files.existsByMeetingIdAndSha256(meetingId, sha256)) {
            throw duplicate();
        }

        String key;
        try (InputStream content = upload.getInputStream()) {
            key = storage.store(meetingId, content);
        }
        try {
            FileResponse saved = transaction.execute(status -> {
                meetings.lock(meetingId); // of two recordings uploaded together, only one starts a transcription
                var added = new MeetingFile(meetingId, userId, type, name, upload.getSize(), sha256, key);
                added.setLanguage(spoken);
                MeetingFile file = files.saveAndFlush(added);
                if (type.kind() == FileType.Kind.TRANSCRIPT) {
                    jobs.add(meetingId, file.getId(), userId, JobType.TRANSCRIPT_IMPORT);
                } else if (!jobs.hasTranscriptOrWork(meetingId)) {
                    jobs.add(meetingId, file.getId(), userId, JobType.TRANSCRIPTION);
                } // otherwise the existing transcript is kept until a user asks for a new one
                audit.record(userId, AuditAction.FILE_UPLOADED, file.getId());
                return FileResponse.from(file, true, null);
            });
            countUploads(type.kind(), 1);
            return saved;
        } catch (RuntimeException e) {
            storage.delete(key);
            if (e instanceof DataIntegrityViolationException) {
                access.require(meetingId, userId, AccessLevel.EDITOR); // 404 if it was deleted meanwhile
                throw duplicate();
            }
            throw e;
        }
    }

    private void countUploads(FileType.Kind kind, int number) {
        meters.counter("files.uploaded", "kind", kind.name().toLowerCase(Locale.ROOT)).increment(number);
    }

    public void transcribe(UUID fileId, UUID userId, String language) {
        MeetingFile file = find(fileId);
        access.require(file.getMeetingId(), userId, AccessLevel.EDITOR);
        if (file.getFileType().kind() != FileType.Kind.RECORDING) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Only recordings can be transcribed.");
        }
        String spoken = checkLanguage(language);
        transaction.executeWithoutResult(status -> {
            meetings.lock(file.getMeetingId()); // two clicks must not start two jobs
            if (jobs.isFileInWork(fileId)) {
                throw new ApiException(HttpStatus.CONFLICT, "This recording is already being transcribed.");
            }
            find(fileId).setLanguage(spoken); // loaded in this transaction, so the change is saved with the job
            jobs.add(file.getMeetingId(), fileId, userId, JobType.TRANSCRIPTION);
        });
    }

    /**
     * Deletes the original file for good. Its processing stops, but a transcript that was already made from it stays,
     * so that a large or private recording can be removed without losing the notes.
     */
    public void delete(UUID fileId, UUID userId) {
        UUID meetingId = find(fileId).getMeetingId();
        AccessLevel level = access.levelOf(access.require(meetingId, userId, AccessLevel.EDITOR), userId);
        String key = transaction.execute(status -> {
            meetings.lock(meetingId); // same order as a finishing job, so the two cannot block each other
            MeetingFile file = find(fileId);
            if (!mayDelete(file, userId, level)) {
                throw new ApiException(HttpStatus.FORBIDDEN, "Only the owner of the meeting or the person who uploaded this file can delete it.");
            }
            files.delete(file);
            audit.record(userId, AuditAction.FILE_DELETED, fileId);
            return file.getStorageKey();
        });
        storage.delete(key);
    }

    private static boolean mayDelete(MeetingFile file, UUID userId, AccessLevel level) {
        return level == AccessLevel.OWNER || level == AccessLevel.EDITOR && file.getUploadedBy().equals(userId);
    }

    public String createLink(UUID fileId, UUID userId) {
        MeetingFile file = find(fileId);
        access.require(file.getMeetingId(), userId, AccessLevel.VIEWER);
        audit.record(userId, AuditAction.FILE_OPENED, fileId);
        return links.create(fileId, userId);
    }

    /** Checks access again, so that a link stops working as soon as sharing is withdrawn. */
    public MeetingFile openLink(UUID fileId, UUID userId, long expires, String signature) {
        if (!links.isValid(fileId, userId, expires, signature)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "This link is not valid any more.");
        }
        MeetingFile file = find(fileId);
        access.require(file.getMeetingId(), userId, AccessLevel.VIEWER);
        return file;
    }

    private MeetingFile find(UUID fileId) {
        return files.findById(fileId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "This meeting was not found."));
    }

    private static String checkLanguage(String language) {
        if (language == null || language.isBlank()) {
            return null;
        }
        if (!LANGUAGES.contains(language)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "This language is not supported.");
        }
        return language;
    }

    private static FileType checkType(String name, MultipartFile upload) throws IOException {
        FileType type = FileType.fromFileName(name).orElseThrow(() -> new ApiException(
                HttpStatus.UNSUPPORTED_MEDIA_TYPE, "This file type is not supported."));
        if (upload.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "The file is empty.");
        }
        if (type.kind() == FileType.Kind.TRANSCRIPT && upload.getSize() > MAX_TRANSCRIPT_BYTES) {
            throw new ApiException(HttpStatus.CONTENT_TOO_LARGE, "Transcript files can be up to 20 MB.");
        }
        try (InputStream content = upload.getInputStream()) {
            if (!type.matches(content.readNBytes(FileType.HEADER_SIZE))) {
                throw new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                        "The content of this file does not match its type (" + type.name() + ").");
            }
        }
        return type;
    }

    /** Keeps the last path part without control characters. The name is only for display. */
    private static String cleanName(String original) {
        String name = original == null ? "" : original.replaceAll("^.*[/\\\\]", "").replaceAll("\\p{Cntrl}", "").strip();
        return name.length() <= MAX_NAME_LENGTH ? name : name.substring(name.length() - MAX_NAME_LENGTH);
    }

    private static String sha256(MultipartFile upload) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream content = new DigestInputStream(upload.getInputStream(), digest)) {
                content.transferTo(OutputStream.nullOutputStream());
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ApiException duplicate() {
        return new ApiException(HttpStatus.CONFLICT, "This file was already uploaded to this meeting.");
    }
}

package com.nibe.meeting.file;

import com.nibe.meeting.common.CurrentUserId;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1")
public class FileController {

    private final FileService files;
    private final FileStorage storage;

    public FileController(FileService files, FileStorage storage) {
        this.files = files;
        this.storage = storage;
    }

    @GetMapping("/meetings/{meetingId}/files")
    public List<FileResponse> list(@PathVariable UUID meetingId, @CurrentUserId UUID userId) {
        return files.list(meetingId, userId);
    }

    @PostMapping(path = "/meetings/{meetingId}/files", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    public FileResponse upload(@PathVariable UUID meetingId, @CurrentUserId UUID userId,
            @RequestParam MultipartFile file, @RequestParam(required = false) String language) throws IOException {
        return files.upload(meetingId, userId, file, language);
    }

    /**
     * Transcribes a recording again, for example in another language, or for the first time if the meeting already had a
     * transcript when it was uploaded. The earlier transcript stays in the history.
     */
    @PostMapping("/files/{id}/transcription")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void transcribe(@PathVariable UUID id, @CurrentUserId UUID userId,
            @RequestParam(required = false) String language) {
        files.transcribe(id, userId, language);
    }

    @DeleteMapping("/files/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id, @CurrentUserId UUID userId) {
        files.delete(id, userId);
    }

    @PostMapping("/files/{id}/link")
    public Map<String, String> createLink(@PathVariable UUID id, @CurrentUserId UUID userId) {
        return Map.of("url", files.createLink(id, userId));
    }

    /** Public path: the signed link replaces the access token. Spring answers range requests, so seeking works. */
    @GetMapping("/files/{id}/content")
    public ResponseEntity<Resource> content(@PathVariable UUID id, @RequestParam UUID user,
            @RequestParam long expires, @RequestParam String signature) {
        MeetingFile file = files.openLink(id, user, expires, signature);
        // Documents are always downloaded, never displayed, so they cannot run anything on our site.
        var disposition = file.getFileType().kind() == FileType.Kind.RECORDING
                ? ContentDisposition.inline() : ContentDisposition.attachment();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.getFileType().contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        disposition.filename(file.getOriginalName(), StandardCharsets.UTF_8).build().toString())
                .body(storage.read(file.getStorageKey()));
    }
}

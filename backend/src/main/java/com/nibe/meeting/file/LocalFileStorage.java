package com.nibe.meeting.file;

import com.nibe.meeting.config.StorageProperties;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.springframework.util.FileSystemUtils;

/** Stores files as {@code <meeting id>/<random id>}. User-supplied names are never part of a path. */
@Component
public class LocalFileStorage implements FileStorage {

    private static final Logger log = LoggerFactory.getLogger(LocalFileStorage.class);

    private final Path root;

    public LocalFileStorage(StorageProperties properties) {
        this.root = Path.of(properties.root()).toAbsolutePath().normalize();
    }

    @Override
    public String store(UUID meetingId, InputStream content) throws IOException {
        String key = meetingId + "/" + UUID.randomUUID();
        Path target = root.resolve(key);
        Files.createDirectories(target.getParent());
        try {
            Files.copy(content, target);
        } catch (IOException e) {
            Files.deleteIfExists(target);
            throw e;
        }
        return key;
    }

    @Override
    public Resource read(String key) {
        return new FileSystemResource(root.resolve(key));
    }

    @Override
    public void delete(String key) {
        try {
            Files.deleteIfExists(root.resolve(key));
        } catch (IOException e) {
            log.warn("Could not delete stored file {}", key, e);
        }
    }

    @Override
    public void deleteMeeting(UUID meetingId) {
        try {
            FileSystemUtils.deleteRecursively(root.resolve(meetingId.toString()));
        } catch (IOException e) {
            log.warn("Could not delete the files of meeting {}", meetingId, e);
        }
    }
}

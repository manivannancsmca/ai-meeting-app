package com.nibe.meeting.file;

import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;
import org.springframework.core.io.Resource;

/** Where uploaded files live. Local disk today; an S3 version can be added for production. */
public interface FileStorage {

    /** Stores the content and returns the key needed to read it again. */
    String store(UUID meetingId, InputStream content) throws IOException;

    Resource read(String key);

    void delete(String key);

    /** Removes everything stored for a meeting. */
    void deleteMeeting(UUID meetingId);
}

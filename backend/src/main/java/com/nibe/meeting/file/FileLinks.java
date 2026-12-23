package com.nibe.meeting.file;

import com.nibe.meeting.config.AuthProperties;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/**
 * Creates and checks signed, expiring file links. Browsers cannot send the access token from a video
 * element, so the link itself proves who asked for it. It is valid for one file and one user only.
 */
@Component
public class FileLinks {

    private static final Duration LIFETIME = Duration.ofHours(4);

    private final SecretKeySpec key;

    public FileLinks(AuthProperties properties) {
        this.key = new SecretKeySpec(properties.jwtSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    public String create(UUID fileId, UUID userId) {
        long expires = Instant.now().plus(LIFETIME).getEpochSecond();
        return "/api/v1/files/%s/content?user=%s&expires=%d&signature=%s"
                .formatted(fileId, userId, expires, sign(fileId, userId, expires));
    }

    public boolean isValid(UUID fileId, UUID userId, long expires, String signature) {
        byte[] expected = sign(fileId, userId, expires).getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, signature.getBytes(StandardCharsets.UTF_8))
                && Instant.now().getEpochSecond() < expires;
    }

    private String sign(UUID fileId, UUID userId, long expires) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            // The prefix keeps this signature from ever being valid for a login token.
            String message = "file-link:%s:%s:%d".formatted(fileId, userId, expires);
            return HexFormat.of().formatHex(mac.doFinal(message.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}

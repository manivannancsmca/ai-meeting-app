package com.nibe.meeting.auth;

import com.nibe.meeting.audit.AuditAction;
import com.nibe.meeting.audit.AuditService;
import com.nibe.meeting.auth.dto.AuthResponse;
import com.nibe.meeting.auth.dto.LoginRequest;
import com.nibe.meeting.auth.dto.RegisterRequest;
import com.nibe.meeting.common.ApiException;
import com.nibe.meeting.config.AuthProperties;
import com.nibe.meeting.user.Role;
import com.nibe.meeting.user.RoleRepository;
import com.nibe.meeting.user.User;
import com.nibe.meeting.user.UserRepository;
import com.nibe.meeting.user.UserResponse;
import com.nibe.meeting.workspace.Workspace;
import com.nibe.meeting.workspace.WorkspaceRepository;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// noRollbackFor: a rejected request must still save its audit entry and token revocation.
@Service
@Transactional(noRollbackFor = ApiException.class)
public class AuthService {

    /** The refresh token travels in a cookie, so it is kept apart from the JSON body. */
    public record Session(AuthResponse body, String refreshToken) {
    }

    private static final int BCRYPT_MAX_BYTES = 72;

    private final UserRepository users;
    private final RoleRepository roles;
    private final WorkspaceRepository workspaces;
    private final RefreshTokenRepository refreshTokens;
    private final TokenService tokens;
    private final PasswordEncoder passwordEncoder;
    private final AuditService audit;
    private final AuthProperties properties;
    private final String dummyHash;

    public AuthService(UserRepository users, RoleRepository roles, WorkspaceRepository workspaces,
            RefreshTokenRepository refreshTokens, TokenService tokens, PasswordEncoder passwordEncoder,
            AuditService audit, AuthProperties properties) {
        this.users = users;
        this.roles = roles;
        this.workspaces = workspaces;
        this.refreshTokens = refreshTokens;
        this.tokens = tokens;
        this.passwordEncoder = passwordEncoder;
        this.audit = audit;
        this.properties = properties;
        this.dummyHash = passwordEncoder.encode("dummy-password");
    }

    public Session register(RegisterRequest request) {
        String email = normalize(request.email());
        if (request.password().getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "The password is too long.");
        }
        if (users.existsByEmail(email)) {
            throw new ApiException(HttpStatus.CONFLICT, "An account with this email already exists.");
        }
        String name = request.displayName().strip();
        User user = users.save(new User(
                email, name, passwordEncoder.encode(request.password()), roles.getByName(Role.USER)));
        workspaces.save(new Workspace(name + "'s workspace", user));
        audit.record(user.getId(), AuditAction.USER_REGISTERED, user.getId());
        return openSession(user);
    }

    public Session login(LoginRequest request) {
        User user = users.findByEmail(normalize(request.email())).orElse(null);
        // Always check a hash, so response time does not reveal whether the email exists.
        boolean matches = passwordEncoder.matches(request.password(), user == null ? dummyHash : user.getPasswordHash());
        if (user == null || !matches || !user.isEnabled()) {
            audit.record(user == null ? null : user.getId(), AuditAction.LOGIN_FAILED, null);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Email or password is incorrect.");
        }
        audit.record(user.getId(), AuditAction.LOGIN_SUCCEEDED, null);
        return openSession(user);
    }

    /** Exchanges a refresh token for a new pair. Each token works once. */
    public Session refresh(String rawToken) {
        RefreshToken token = refreshTokens.findByTokenHash(TokenService.hash(rawToken))
                .orElseThrow(AuthService::sessionEnded);
        User user = token.getUser();
        if (token.isRevoked()) {
            // An already used token came back: it may be stolen, so end every session of this user.
            audit.record(user.getId(), AuditAction.REFRESH_TOKEN_REUSED, null);
            refreshTokens.revokeAllForUser(user.getId(), Instant.now());
            throw sessionEnded();
        }
        token.revoke();
        if (token.isExpired() || !user.isEnabled()) {
            throw sessionEnded();
        }
        return openSession(user);
    }

    public void logout(String rawToken) {
        refreshTokens.findByTokenHash(TokenService.hash(rawToken)).ifPresent(token -> {
            token.revoke();
            audit.record(token.getUser().getId(), AuditAction.LOGOUT, null);
        });
    }

    private Session openSession(User user) {
        var body = new AuthResponse(
                tokens.createAccessToken(user), properties.accessTokenTtl().toSeconds(), UserResponse.from(user));
        return new Session(body, tokens.createRefreshToken(user));
    }

    private static ApiException sessionEnded() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "Your session has ended. Please sign in again.");
    }

    private static String normalize(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }
}

package com.nibe.meeting.auth;

import com.nibe.meeting.auth.AuthService.Session;
import com.nibe.meeting.auth.dto.AuthResponse;
import com.nibe.meeting.auth.dto.LoginRequest;
import com.nibe.meeting.auth.dto.RegisterRequest;
import com.nibe.meeting.common.ApiException;
import com.nibe.meeting.config.AuthProperties;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.Duration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    static final String REFRESH_COOKIE = "refresh_token";

    private final AuthService auth;
    private final AuthProperties properties;
    private final LoginLimiter limiter;

    public AuthController(AuthService auth, AuthProperties properties, LoginLimiter limiter) {
        this.auth = auth;
        this.properties = properties;
        this.limiter = limiter;
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request, HttpServletRequest http) {
        if (!properties.registrationEnabled()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "New accounts cannot be created here. Please ask your administrator.");
        }
        limiter.beforeRegistration(http.getRemoteAddr());
        return respond(HttpStatus.CREATED, auth.register(request));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        limiter.beforeLogin(request.email(), http.getRemoteAddr());
        Session session = auth.login(request);
        limiter.afterLogin(request.email(), http.getRemoteAddr());
        return respond(HttpStatus.OK, session);
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refresh(@CookieValue(name = REFRESH_COOKIE, required = false) String token) {
        if (token == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "You are not signed in.");
        }
        return respond(HttpStatus.OK, auth.refresh(token));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@CookieValue(name = REFRESH_COOKIE, required = false) String token) {
        if (token != null) {
            auth.logout(token);
        }
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO))
                .build();
    }

    private ResponseEntity<AuthResponse> respond(HttpStatus status, Session session) {
        return ResponseEntity.status(status)
                .header(HttpHeaders.SET_COOKIE, cookie(session.refreshToken(), properties.refreshTokenTtl()))
                .body(session.body());
    }

    private String cookie(String value, Duration maxAge) {
        return ResponseCookie.from(REFRESH_COOKIE, value)
                .httpOnly(true)
                .secure(properties.cookieSecure())
                .sameSite("Strict")
                .path("/api/v1/auth")
                .maxAge(maxAge)
                .build()
                .toString();
    }
}

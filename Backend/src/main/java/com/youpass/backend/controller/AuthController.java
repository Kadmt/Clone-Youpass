package com.youpass.backend.controller;


import com.youpass.backend.dto.request.LoginRequest;
import com.youpass.backend.dto.request.RegisterRequest;
import com.youpass.backend.dto.response.AuthResponse;
import com.youpass.backend.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final String COOKIE = "youpass_refresh";
    private static final String COOKIE_PATH = "/api/auth";
    private final AuthService authService;
    private final boolean secureCookie;
    private final String sameSite;

    public AuthController(AuthService authService,
                          @Value("${app.auth.refresh-cookie-secure:true}") boolean secureCookie,
                          @Value("${app.auth.refresh-cookie-same-site:Lax}") String sameSite) {
        if (!java.util.Set.of("Lax","Strict","None").contains(sameSite) || ("None".equals(sameSite) && !secureCookie))
            throw new IllegalArgumentException("Invalid refresh cookie SameSite configuration");
        this.authService = authService;
        this.secureCookie = secureCookie;
        this.sameSite = sameSite;
    }

    @PostMapping(value="/register", consumes=MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request,
                                                  @CookieValue(name=COOKIE,required=false) String previousToken) {
        return sessionResponse(HttpStatus.CREATED,authService.register(request,previousToken));
    }

    @PostMapping(value="/login", consumes=MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request,
                                               @CookieValue(name=COOKIE,required=false) String previousToken) {
        return sessionResponse(HttpStatus.OK,authService.login(request,previousToken));
    }

    @PostMapping(value="/refresh", consumes=MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> refresh(@CookieValue(name=COOKIE,required=false) String token) {
        var session = authService.refresh(token);
        if (session.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).cacheControl(CacheControl.noStore())
                    .body(Map.of("code","REFRESH_SESSION_INVALID","message","Phiên đăng nhập đã hết hiệu lực."));
        }
        return sessionResponse(HttpStatus.OK,session.get());
    }

    @PostMapping(value="/logout", consumes=MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Void> logout(@CookieValue(name=COOKIE,required=false) String token) {
        authService.logout(token);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore())
                .header(HttpHeaders.SET_COOKIE,cookie("",0).toString()).build();
    }

    private ResponseEntity<AuthResponse> sessionResponse(HttpStatus status, AuthService.Session session) {
        long seconds = Math.max(0,Duration.between(Instant.now(),session.expiresAt()).toSeconds());
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore())
                .header(HttpHeaders.SET_COOKIE,cookie(session.refreshToken(),seconds).toString())
                .body(session.response());
    }

    private ResponseCookie cookie(String value, long seconds) {
        return ResponseCookie.from(COOKIE,value).path(COOKIE_PATH).httpOnly(true).secure(secureCookie)
                .sameSite(sameSite).maxAge(seconds).build();
    }
}

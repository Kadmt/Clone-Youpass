package com.youpass.backend.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class RefreshSessionService {
    private static final Pattern TOKEN_FORMAT = Pattern.compile("[A-Za-z0-9_-]{43}");
    private static final SecureRandom RANDOM = new SecureRandom();
    private final JdbcTemplate db;
    private final long lifetimeSeconds;

    public RefreshSessionService(JdbcTemplate db, @Value("${app.auth.refresh-days:7}") long lifetimeDays) {
        if (lifetimeDays < 1) throw new IllegalArgumentException("app.auth.refresh-days must be positive");
        this.db = db;
        this.lifetimeSeconds = Duration.ofDays(lifetimeDays).getSeconds();
    }

    public record Grant(long userId, String token, Instant expiresAt) {}
    private record State(long userId, Instant expiresAt, boolean active, boolean used) {}

    @Transactional
    public Grant open(long userId, String previousToken) {
        revoke(previousToken);
        UUID sessionId = UUID.randomUUID();
        Instant expiresAt = db.queryForObject("""
                insert into auth_refresh_sessions(id,user_id,expires_at)
                values (?,?,clock_timestamp() + (? * interval '1 second'))
                returning expires_at
                """, (rs,n) -> rs.getObject(1,OffsetDateTime.class).toInstant(), sessionId,userId,lifetimeSeconds);
        return issue(sessionId,userId,expiresAt);
    }

    @Transactional
    public Optional<Grant> rotate(String token) {
        byte[] hash = tokenHash(token);
        return lockSession(hash).flatMap(sessionId -> {
            State state = db.queryForObject("""
                    select s.user_id,s.expires_at,
                        s.revoked_at is null and s.expires_at > clock_timestamp() as active,
                        t.used_at is not null as used
                    from auth_refresh_sessions s join auth_refresh_tokens t on t.session_id=s.id
                    where s.id=? and t.token_hash=?
                    """, (rs,n) -> new State(rs.getLong("user_id"),
                    rs.getObject("expires_at",OffsetDateTime.class).toInstant(),rs.getBoolean("active"),rs.getBoolean("used")),
                    sessionId,hash);
            if (!state.active()) return Optional.empty();
            if (state.used()) {
                revokeSession(sessionId);
                return Optional.empty();
            }
            db.update("update auth_refresh_tokens set used_at=clock_timestamp() where token_hash=?",hash);
            return Optional.of(issue(sessionId,state.userId(),state.expiresAt()));
        });
    }

    @Transactional
    public void revoke(String token) {
        lockSession(tokenHash(token)).ifPresent(this::revokeSession);
    }

    private Grant issue(UUID sessionId, long userId, Instant expiresAt) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        db.update("insert into auth_refresh_tokens(token_hash,session_id) values (?,?)",tokenHash(token),sessionId);
        return new Grant(userId,token,expiresAt);
    }

    private Optional<UUID> lockSession(byte[] hash) {
        if (hash == null) return Optional.empty();
        return db.queryForList("""
                select s.id from auth_refresh_sessions s join auth_refresh_tokens t on t.session_id=s.id
                where t.token_hash=? for update of s
                """, UUID.class, hash).stream().findFirst();
    }

    private void revokeSession(UUID id) {
        db.update("update auth_refresh_sessions set revoked_at=clock_timestamp() where id=? and revoked_at is null",id);
    }

    private byte[] tokenHash(String token) {
        if (token == null || !TOKEN_FORMAT.matcher(token).matches()) return null;
        try {
            return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable",e);
        }
    }
}

package com.youpass.backend.security;


import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Value;
import io.jsonwebtoken.Jwts;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.UUID;


@Service
public class JwtService {

    @Value("${jwt.secret}")  // biến tử application.properties
    private String secret;

    @Value("${jwt.access-expiration}")  // biến tử application.properties
    private long accessExpiration;


    //chuyển secret key từ dạng plain text sang binary string
    private SecretKey getSigningKey() {
        return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    // Generate token
    public String generateToken(Long userId, String email, String role) {
        long issuedAt = System.currentTimeMillis();
        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .subject(email)
                .claim("userId", userId)
                .claim("role", role)
                .issuedAt(new Date(issuedAt))
                .expiration(new Date(issuedAt + accessExpiration))
                .signWith(getSigningKey())
                .compact();
    }


    // Read claims ( đồng thời verify chữ kí + hạn sử dụng)
    public Claims extractClaims(String token) {
        return Jwts.parser()
                .verifyWith(getSigningKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    // Kiểm tra token hợp lệ ( đúng chữ kí, chưa hết hạn)
    public boolean isTokenValid(String token) {
        try {
            extractClaims(token);
            return true;
        } catch (JwtException | IllegalArgumentException e ) {
            return false;
        }
    }

    public String extractEmail(String token) {
        return extractClaims(token).getSubject();
    }

    public Long extractUserId(String token) {
        Object val = extractClaims(token).get("userId");
        if (val instanceof Number number) {
            return number.longValue();
        }
        return null;
    }

    public String extractRole(String token) {
        return extractClaims(token).get("role", String.class);
    }

}




package com.youpass.backend.service;

import com.youpass.backend.dto.request.LoginRequest;
import com.youpass.backend.dto.request.RegisterRequest;
import com.youpass.backend.dto.response.AuthResponse;
import com.youpass.backend.entity.User;
import com.youpass.backend.exception.system.EmailAlreadyExistException;
import com.youpass.backend.exception.system.InvalidCredentialException;
import com.youpass.backend.repository.UserRepository;
import com.youpass.backend.security.JwtService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.Optional;


@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RefreshSessionService sessions;

    public record Session(AuthResponse response, String refreshToken, Instant expiresAt) {}

    @Transactional
    public Session register(RegisterRequest request, String previousToken) {
        if (userRepository.findByEmail(request.getEmail()).isPresent()) {
            throw new EmailAlreadyExistException("Email already registered: " + request.getEmail());
        }
        User user = new User();
        user.setEmail(request.getEmail());
        user.setPassword(passwordEncoder.encode(request.getPassword()));
        user.setUsername(request.getUsername());
        user.setRole("USER");
        userRepository.save(user);

        return buildSession(user,sessions.open(user.getId(),previousToken));
    }

    private AuthResponse buildAuthResponse(User user) {
        String token = jwtService.generateToken(user.getId(), user.getEmail(), user.getRole());

        return AuthResponse.builder()
                .accessToken(token)
                .userId(user.getId())
                .email(user.getEmail())
                .role(user.getRole())
                .build();

    }

    @Transactional
    public Session login(LoginRequest request, String previousToken) {
        User user = userRepository.findByEmail(request.getEmail()).orElseThrow(() -> new InvalidCredentialException("Invalid email or password"));

        if (!passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            throw new InvalidCredentialException("Invalid email or password");
        }

        return buildSession(user,sessions.open(user.getId(),previousToken));

    }

    @Transactional
    public Optional<Session> refresh(String token) {
        return sessions.rotate(token).flatMap(grant -> userRepository.findById(grant.userId())
                .map(user -> buildSession(user,grant)));
    }

    public void logout(String token) {
        sessions.revoke(token);
    }

    private Session buildSession(User user, RefreshSessionService.Grant grant) {
        return new Session(buildAuthResponse(user),grant.token(),grant.expiresAt());
    }
}

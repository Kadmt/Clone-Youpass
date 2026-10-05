package com.youpass.backend.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@Component
@RequiredArgsConstructor
public class JwtAuthFilter extends OncePerRequestFilter {
    private final JwtService jwtService;

    private final CustomUserDetailService customUserDetailService;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        // 1. Lấy header Authorization
        String authHeader = request.getHeader("Authorization");

        // 2. Không có header hoặc sai định dạng -> cho đi tiếp
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }
        // 3. Cắt bỏ tiền tố "Bearer " để lấy token
        String token = authHeader.substring(7);

        // 4. Token hợp lệ và request này chưa được xác thực
        if (jwtService.isTokenValid(token) && SecurityContextHolder.getContext().getAuthentication() == null) {

            // Lấy thông tin User trực tiếp từ token
            String email = jwtService.extractEmail(token);
            Long userId = jwtService.extractUserId(token);
            String role = jwtService.extractRole(token);

            List<SimpleGrantedAuthority> authorities = (role != null && !role.isBlank())
                    ? List.of(new SimpleGrantedAuthority(role.startsWith("ROLE_") ? role : "ROLE_" + role))
                    : List.of();

            CustomUserDetails userDetails = CustomUserDetails.builder()
                    .id(userId)
                    .email(email)
                    .password(null) // không cần password khi verify token
                    .authorities(authorities)
                    .build();

            UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                    userDetails, null, userDetails.getAuthorities());
            authentication.setDetails(
                    new WebAuthenticationDetailsSource().buildDetails(request));

            // 5. Đánh dấu request này là "đã đăng nhập"
            SecurityContextHolder.getContext().setAuthentication(authentication);
        }

        // 6. Luôn cho đi tiếp đến filter kế tiếp
        filterChain.doFilter(request, response);
    }
}

package com.youpass.backend.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CustomUserDetailsTest {

    @Test
    void testGetAuthoritiesReturnsAssignedAuthorities() {
        CustomUserDetails userDetails = CustomUserDetails.builder()
                .id(1L)
                .email("admin@youpass.com")
                .authorities(List.of(new SimpleGrantedAuthority("ROLE_ADMIN")))
                .build();

        assertEquals(1, userDetails.getAuthorities().size());
        assertTrue(userDetails.getAuthorities().contains(new SimpleGrantedAuthority("ROLE_ADMIN")));
    }

    @Test
    void testGetAuthoritiesReturnsEmptyWhenNull() {
        CustomUserDetails userDetails = CustomUserDetails.builder()
                .id(2L)
                .email("user@youpass.com")
                .authorities(null)
                .build();

        assertTrue(userDetails.getAuthorities().isEmpty());
    }
}

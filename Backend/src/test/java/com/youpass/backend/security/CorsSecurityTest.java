package com.youpass.backend.security;

import com.youpass.backend.controller.StreakController;
import com.youpass.backend.service.StreakService;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringJUnitWebConfig(classes = {CorsSecurityTest.Mvc.class, SecurityConfig.class,
        JwtAuthFilter.class, JwtService.class, StreakController.class})
@TestPropertySource(properties = {
        "jwt.secret=local-test-secret-for-cors-which-is-long-enough",
        "jwt.access-expiration=900000"
})
class CorsSecurityTest {
    private static final String FRONTEND = "http://localhost:5173";

    @Configuration
    @EnableWebMvc
    static class Mvc {}

    @Autowired WebApplicationContext context;
    @Autowired @Qualifier("springSecurityFilterChain") Filter security;
    @Autowired JwtService jwt;
    @MockitoBean CustomUserDetailService users;
    @MockitoBean StreakService streaks;
    private MockMvc mvc;

    @BeforeEach
    void setup() {
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(security).build();
    }

    @Test
    void allowsAdminPreflightBeforeAuthentication() throws Exception {
        mvc.perform(options("/api/admin/reading/exams/SINGLE/42")
                        .header(HttpHeaders.ORIGIN,FRONTEND)
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD,"DELETE")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS,"authorization, content-type"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN,FRONTEND))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS,containsString("DELETE")))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS,containsString("authorization")))
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS));
    }

    @Test
    void rejectsUnlistedOrigins() throws Exception {
        mvc.perform(options("/api/streak")
                        .header(HttpHeaders.ORIGIN,"https://unlisted.example")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD,"GET"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    @Test
    void allowsCredentialedSessionRequestsFromTheConfiguredFrontend() throws Exception {
        mvc.perform(options("/api/auth/refresh")
                        .header(HttpHeaders.ORIGIN,FRONTEND)
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD,"POST")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS,"content-type"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN,FRONTEND))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS,"true"));
    }

    @Test
    void appliesCorsToAuthenticatedResponsesAndKeepsJwtRequired() throws Exception {
        mvc.perform(get("/api/streak").header(HttpHeaders.ORIGIN,FRONTEND))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN,FRONTEND));

        when(streaks.get(42L)).thenReturn(new StreakService.Summary(0,0,null,false));
        mvc.perform(get("/api/streak").header(HttpHeaders.ORIGIN,FRONTEND)
                        .header(HttpHeaders.AUTHORIZATION,"Bearer " + jwt.generateToken(42L,"test@example.invalid","USER")))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN,FRONTEND))
                .andExpect(jsonPath("$.currentStreak").value(0));
    }
}

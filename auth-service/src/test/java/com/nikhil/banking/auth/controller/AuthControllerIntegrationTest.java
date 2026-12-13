package com.nikhil.banking.auth.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nikhil.banking.auth.entity.User;
import com.nikhil.banking.auth.repository.UserRepository;
import com.nikhil.banking.auth.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Boots the whole service (security, validation, JPA, Flyway on H2)
 * and drives it through HTTP like a real client would.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AuthControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtService jwtService;

    @BeforeEach
    void cleanDatabase() {
        userRepository.deleteAll();
    }

    @Test
    void registerCreatesUserWithHashedPasswordAndReturnsValidToken() throws Exception {
        String body = register("nikhil", "nikhil@example.com", "Secret123")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.username").value("nikhil"))
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andReturn().getResponse().getContentAsString();

        String token = objectMapper.readTree(body).get("accessToken").asText();
        assertThat(jwtService.parseToken(token).getSubject()).isEqualTo("nikhil");

        User saved = userRepository.findByUsername("nikhil").orElseThrow();
        assertThat(saved.getPasswordHash()).isNotEqualTo("Secret123");
        assertThat(passwordEncoder.matches("Secret123", saved.getPasswordHash())).isTrue();
    }

    @Test
    void registerWithTakenUsernameReturns409() throws Exception {
        register("nikhil", "nikhil@example.com", "Secret123").andExpect(status().isCreated());

        register("nikhil", "other@example.com", "Secret123")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("User already exists"));
    }

    @Test
    void registerWithInvalidInputReturns400WithFieldErrors() throws Exception {
        register("x", "not-an-email", "short")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.username").exists())
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.password").exists());
    }

    @Test
    void loginWithCorrectPasswordReturnsToken() throws Exception {
        register("nikhil", "nikhil@example.com", "Secret123");

        login("nikhil", "Secret123")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
    }

    @Test
    void wrongPasswordAndUnknownUserGiveTheSame401() throws Exception {
        register("nikhil", "nikhil@example.com", "Secret123");

        String wrongPassword = login("nikhil", "WrongPass1")
                .andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();
        String unknownUser = login("nobody", "Secret123")
                .andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();

        JsonNode a = objectMapper.readTree(wrongPassword);
        JsonNode b = objectMapper.readTree(unknownUser);
        assertThat(a.get("detail")).isEqualTo(b.get("detail"));
    }

    @Test
    void otherEndpointsRequireAuthentication() throws Exception {
        mockMvc.perform(get("/api/auth/anything")).andExpect(status().isUnauthorized());
    }

    private ResultActions register(String username, String email, String password) throws Exception {
        String json = objectMapper.writeValueAsString(Map.of(
                "username", username, "email", email, "password", password));
        return mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private ResultActions login(String username, String password) throws Exception {
        String json = objectMapper.writeValueAsString(Map.of(
                "username", username, "password", password));
        return mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }
}

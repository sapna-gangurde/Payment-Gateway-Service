package com.paymentgateway.idempotentpaymentgateway;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuthController.class)
@Import({
        SecurityConfig.class,
        CorsConfig.class,
        JwtConfiguration.class,
        TestJwtPropertiesConfiguration.class
})
class AuthControllerTest extends JwtTestProperties {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserRegistrationService userRegistrationService;

    @MockitoBean
    private LoginService loginService;

    @Test
    void registersUserPubliclyWithoutReturningPasswordOrHash() throws Exception {
        when(userRegistrationService.register(any(UserRegistrationRequest.class)))
                .thenReturn(new UserRegistrationResponse(
                        1L,
                        "student@example.com",
                        Instant.parse("2026-12-23T00:00:00Z")
                ));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"student@example.com","password":"StrongPassword123"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.email").value("student@example.com"))
                .andExpect(jsonPath("$.createdAt").exists())
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void logsInPubliclyAndReturnsBearerTokenResponse() throws Exception {
        when(loginService.login(any(LoginRequest.class)))
                .thenReturn(new LoginResponse("signed-token", "Bearer", 900));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"student@example.com","password":"StrongPassword123"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("signed-token"))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900));
    }

    @Test
    void returnsConflictForDuplicateEmail() throws Exception {
        when(userRegistrationService.register(any(UserRegistrationRequest.class)))
                .thenThrow(new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Email is already registered"
                ));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"student@example.com","password":"StrongPassword123"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void rejectsInvalidEmail() throws Exception {
        assertInvalidRegistration(
                "{\"email\":\"not-an-email\",\"password\":\"StrongPassword123\"}"
        );
    }

    @Test
    void rejectsBlankPassword() throws Exception {
        assertInvalidRegistration(
                "{\"email\":\"student@example.com\",\"password\":\" \"}"
        );
    }

    @Test
    void rejectsPasswordShorterThanEightCharacters() throws Exception {
        assertInvalidRegistration(
                "{\"email\":\"student@example.com\",\"password\":\"short7\"}"
        );
    }

    @Test
    void rejectsLoginWithMissingEmailOrPassword() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"student@example.com"}
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"password":"StrongPassword123"}
                                """))
                .andExpect(status().isBadRequest());

        verify(loginService, never()).login(any(LoginRequest.class));
    }

    private void assertInvalidRegistration(String body) throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());

        verify(userRegistrationService, never())
                .register(any(UserRegistrationRequest.class));
    }
}

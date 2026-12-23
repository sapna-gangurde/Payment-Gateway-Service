package com.paymentgateway.idempotentpaymentgateway;

import java.time.Duration;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LoginServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private JwtTokenService jwtTokenService;

    private final BCryptPasswordEncoder passwordEncoder =
            new BCryptPasswordEncoder();

    @Test
    void authenticatesWithPasswordEncoderAndReturnsConfiguredLifetime() {
        User user = user("student@example.com", "StrongPassword123");
        when(userRepository.findByEmail("student@example.com"))
                .thenReturn(Optional.of(user));
        when(jwtTokenService.generateToken("student@example.com"))
                .thenReturn("signed-token");

        LoginService service = service(Duration.ofMinutes(15));
        LoginResponse response = service.login(new LoginRequest(
                " Student@Example.com ",
                "StrongPassword123"
        ));

        assertEquals("signed-token", response.accessToken());
        assertEquals("Bearer", response.tokenType());
        assertEquals(900, response.expiresIn());
        verify(jwtTokenService).generateToken("student@example.com");
    }

    @Test
    void rejectsIncorrectPasswordWithGenericUnauthorizedResponse() {
        when(userRepository.findByEmail("student@example.com"))
                .thenReturn(Optional.of(user(
                        "student@example.com",
                        "StrongPassword123"
                )));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service(Duration.ofMinutes(15)).login(
                        new LoginRequest(
                                "student@example.com",
                                "IncorrectPassword"
                        )
                )
        );

        assertEquals(HttpStatus.UNAUTHORIZED, exception.getStatusCode());
        assertEquals("Invalid email or password", exception.getReason());
        verify(jwtTokenService, never()).generateToken("student@example.com");
    }

    @Test
    void rejectsUnknownEmailWithSameGenericUnauthorizedResponse() {
        when(userRepository.findByEmail("unknown@example.com"))
                .thenReturn(Optional.empty());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service(Duration.ofMinutes(15)).login(
                        new LoginRequest(
                                "unknown@example.com",
                                "StrongPassword123"
                        )
                )
        );

        assertEquals(HttpStatus.UNAUTHORIZED, exception.getStatusCode());
        assertEquals("Invalid email or password", exception.getReason());
        verify(jwtTokenService, never()).generateToken("unknown@example.com");
    }

    private LoginService service(Duration tokenLifetime) {
        JwtProperties properties = new JwtProperties();
        properties.setAccessTokenTtl(tokenLifetime);
        properties.setIssuer("https://payflow.test");
        return new LoginService(
                userRepository,
                passwordEncoder,
                jwtTokenService,
                properties
        );
    }

    private User user(String email, String rawPassword) {
        User user = new User();
        user.setEmail(email);
        user.setPassword(passwordEncoder.encode(rawPassword));
        return user;
    }
}

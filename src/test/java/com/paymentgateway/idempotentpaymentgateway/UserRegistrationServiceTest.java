package com.paymentgateway.idempotentpaymentgateway;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserRegistrationServiceTest {

    @Mock
    private UserRepository userRepository;

    private final BCryptPasswordEncoder passwordEncoder =
            new BCryptPasswordEncoder();

    @Test
    void storesBcryptHashAndReturnsPublicRegistrationFields() {
        when(userRepository.existsByEmail("student@example.com"))
                .thenReturn(false);
        when(userRepository.save(org.mockito.ArgumentMatchers.any(User.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        UserRegistrationService service =
                new UserRegistrationService(userRepository, passwordEncoder);
        UserRegistrationResponse response = service.register(
                new UserRegistrationRequest(
                        " Student@Example.com ",
                        "StrongPassword123"
                )
        );

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(userCaptor.capture());
        User savedUser = userCaptor.getValue();

        assertEquals("student@example.com", savedUser.getEmail());
        assertNotEquals("StrongPassword123", savedUser.getPassword());
        assertTrue(savedUser.getPassword().startsWith("$2"));
        assertTrue(passwordEncoder.matches(
                "StrongPassword123",
                savedUser.getPassword()
        ));
        assertNotNull(savedUser.getCreatedAt());
        assertEquals(savedUser.getEmail(), response.email());
        assertEquals(savedUser.getCreatedAt(), response.createdAt());
    }

    @Test
    void rejectsDuplicateEmailWithConflict() {
        when(userRepository.existsByEmail("student@example.com"))
                .thenReturn(true);

        UserRegistrationService service =
                new UserRegistrationService(userRepository, passwordEncoder);
        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.register(new UserRegistrationRequest(
                        "student@example.com",
                        "StrongPassword123"
                ))
        );

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        verify(userRepository, never())
                .save(org.mockito.ArgumentMatchers.any(User.class));
    }
}

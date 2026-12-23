package com.paymentgateway.idempotentpaymentgateway;

import java.time.Duration;
import java.util.Base64;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtPropertiesTest {

    @Test
    void acceptsBase64SecretWithAtLeast256Bits() {
        JwtProperties properties = validProperties();
        properties.setSecretBase64(Base64.getEncoder()
                .encodeToString(new byte[32]));

        assertTrue(isValid(properties));
    }

    @Test
    void rejectsMalformedOrUndersizedBase64Secrets() {
        JwtProperties malformed = validProperties();
        malformed.setSecretBase64("not-base64");
        JwtProperties undersized = validProperties();
        undersized.setSecretBase64(Base64.getEncoder()
                .encodeToString(new byte[31]));

        assertFalse(isValid(malformed));
        assertFalse(isValid(undersized));
    }

    @Test
    void rejectsNonPositiveTokenLifetime() {
        JwtProperties properties = validProperties();
        properties.setAccessTokenTtl(Duration.ZERO);

        assertFalse(isValid(properties));
    }

    private JwtProperties validProperties() {
        JwtProperties properties = new JwtProperties();
        properties.setSecretBase64(Base64.getEncoder()
                .encodeToString(new byte[32]));
        properties.setIssuer("test-issuer");
        return properties;
    }

    private boolean isValid(JwtProperties properties) {
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            Validator validator = factory.getValidator();
            return validator.validate(properties).isEmpty();
        }
    }
}

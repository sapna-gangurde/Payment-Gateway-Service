package com.paymentgateway.idempotentpaymentgateway;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;

import javax.crypto.SecretKey;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;

import static org.junit.jupiter.api.Assertions.assertEquals;

class JwtTokenServiceTest {

    @Test
    void signsTokenWithConfiguredSubjectIssuerAndLifetime() {
        byte[] secret = new byte[32];
        new SecureRandom().nextBytes(secret);

        JwtProperties properties = new JwtProperties();
        properties.setSecretBase64(Base64.getEncoder().encodeToString(secret));
        properties.setIssuer("https://payflow.test");
        properties.setAccessTokenTtl(Duration.ofMinutes(15));

        JwtConfiguration configuration = new JwtConfiguration();
        SecretKey signingKey = configuration.jwtSigningKey(properties);
        JwtEncoder encoder = configuration.jwtEncoder(signingKey);
        JwtDecoder decoder = configuration.jwtDecoder(signingKey, properties);

        Instant issuedAt = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        Clock fixedClock = Clock.fixed(issuedAt, ZoneOffset.UTC);
        JwtTokenService tokenService =
                new JwtTokenService(encoder, properties, fixedClock);

        Jwt decoded = decoder.decode(
                tokenService.generateToken("student@example.com")
        );

        assertEquals("student@example.com", decoded.getSubject());
        assertEquals("https://payflow.test", decoded.getIssuer().toString());
        assertEquals(issuedAt, decoded.getIssuedAt());
        assertEquals(issuedAt.plus(Duration.ofMinutes(15)), decoded.getExpiresAt());
    }
}

package com.paymentgateway.idempotentpaymentgateway;

import java.security.SecureRandom;
import java.util.Base64;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

abstract class JwtTestProperties {

    @DynamicPropertySource
    static void registerJwtProperties(DynamicPropertyRegistry registry) {
        byte[] secret = new byte[32];
        new SecureRandom().nextBytes(secret);
        String encodedSecret = Base64.getEncoder().encodeToString(secret);

        registry.add("app.jwt.secret-base64", () -> encodedSecret);
        registry.add("app.jwt.issuer", () -> "https://payflow.test");
    }
}

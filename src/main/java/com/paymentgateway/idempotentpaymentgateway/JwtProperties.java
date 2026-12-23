package com.paymentgateway.idempotentpaymentgateway;

import java.time.Duration;
import java.util.Base64;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

@Component
@Validated
@ConfigurationProperties(prefix = "app.jwt")
public class JwtProperties {

    @NotBlank
    private String secretBase64;

    @NotNull
    private Duration accessTokenTtl = Duration.ofMinutes(15);

    @NotBlank
    private String issuer;

    @AssertTrue(message = "JWT secret must be valid Base64 containing at least 32 bytes")
    public boolean isSecretBase64Valid() {
        if (secretBase64 == null || secretBase64.isBlank()) {
            return true;
        }

        try {
            return Base64.getDecoder().decode(secretBase64).length >= 32;
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    @AssertTrue(message = "JWT access token lifetime must be positive")
    public boolean isAccessTokenTtlPositive() {
        return accessTokenTtl != null
                && !accessTokenTtl.isNegative()
                && !accessTokenTtl.isZero();
    }

    public String getSecretBase64() {
        return secretBase64;
    }

    public void setSecretBase64(String secretBase64) {
        this.secretBase64 = secretBase64;
    }

    public Duration getAccessTokenTtl() {
        return accessTokenTtl;
    }

    public void setAccessTokenTtl(Duration accessTokenTtl) {
        this.accessTokenTtl = accessTokenTtl;
    }

    public String getIssuer() {
        return issuer;
    }

    public void setIssuer(String issuer) {
        this.issuer = issuer;
    }
}

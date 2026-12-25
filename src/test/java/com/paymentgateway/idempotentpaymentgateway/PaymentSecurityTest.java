package com.paymentgateway.idempotentpaymentgateway;

import java.time.Instant;
import java.util.List;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.OctetSequenceKey;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PaymentController.class)
@Import({
        SecurityConfig.class,
        CorsConfig.class,
        JwtConfiguration.class,
        TestJwtPropertiesConfiguration.class
})
class PaymentSecurityTest extends JwtTestProperties {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtEncoder jwtEncoder;

    @MockitoBean
    private PaymentService paymentService;

    @Test
    void helloEndpointRemainsPublic() throws Exception {
        mockMvc.perform(get("/api/hello"))
                .andExpect(status().isOk());
    }

    @Test
    void everyPaymentEndpointRejectsRequestsWithoutJwt() throws Exception {
        List<MockHttpServletRequestBuilder> requests = List.of(
                get("/api/payments"),
                post("/api/payments"),
                get("/api/payments/1"),
                put("/api/payments/1/status"),
                post("/api/payments/1/attempts"),
                get("/api/payments/1/attempts"),
                post("/api/payments/1/process"),
                post("/api/payments/1/retry")
        );

        for (MockHttpServletRequestBuilder request : requests) {
            mockMvc.perform(request)
                    .andExpect(status().isUnauthorized());
        }
    }

    @Test
    void validJwtGrantsAccessToPaymentApi() throws Exception {
        when(paymentService.getAllPayments("student@example.com"))
                .thenReturn(List.of());

        mockMvc.perform(get("/api/payments")
                        .header("Origin", "http://localhost:5173")
                        .header("Authorization", "Bearer " + token(
                                jwtEncoder,
                                "https://payflow.test",
                                Instant.now(),
                                Instant.now().plusSeconds(60)
                        )))
                .andExpect(status().isOk())
                .andExpect(header().string(
                        "Access-Control-Allow-Origin",
                        "http://localhost:5173"
                ));
    }

    @Test
    void allowsPaymentPreflightFromFrontendOrigin() throws Exception {
        mockMvc.perform(options("/api/payments")
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "POST")
                        .header(
                                "Access-Control-Request-Headers",
                                "content-type,authorization,idempotency-key"
                        ))
                .andExpect(status().isOk())
                .andExpect(header().string(
                        "Access-Control-Allow-Origin",
                        "http://localhost:5173"
                ))
                .andExpect(header().string(
                        "Access-Control-Allow-Methods",
                        org.hamcrest.Matchers.containsString("POST")
                ))
                .andExpect(header().string(
                        "Access-Control-Allow-Headers",
                        org.hamcrest.Matchers.allOf(
                                org.hamcrest.Matchers.containsString("content-type"),
                                org.hamcrest.Matchers.containsString("authorization"),
                                org.hamcrest.Matchers.containsString("idempotency-key")
                        )
                ));
    }

    @Test
    void rejectsMalformedJwt() throws Exception {
        assertUnauthorized("not.a.valid.jwt");
    }

    @Test
    void rejectsExpiredJwt() throws Exception {
        Instant now = Instant.now();
        assertUnauthorized(token(
                jwtEncoder,
                "https://payflow.test",
                now.minusSeconds(120),
                now.minusSeconds(60)
        ));
    }

    @Test
    void rejectsJwtSignedWithAnotherSecret() throws Exception {
        byte[] otherSecret = new byte[32];
        java.security.SecureRandom.getInstanceStrong().nextBytes(otherSecret);
        SecretKey otherKey = new SecretKeySpec(otherSecret, "HmacSHA256");
        OctetSequenceKey otherJwk = new OctetSequenceKey.Builder(otherKey)
                .keyID("other-key")
                .keyUse(KeyUse.SIGNATURE)
                .algorithm(JWSAlgorithm.HS256)
                .build();
        JWKSource<SecurityContext> otherJwkSource =
                new ImmutableJWKSet<>(new JWKSet(otherJwk));
        JwtEncoder otherEncoder = new NimbusJwtEncoder(otherJwkSource);
        Instant now = Instant.now();

        assertUnauthorized(token(
                otherEncoder,
                "https://payflow.test",
                now,
                now.plusSeconds(60)
        ));
    }

    @Test
    void rejectsJwtWithIncorrectIssuer() throws Exception {
        Instant now = Instant.now();
        assertUnauthorized(token(
                jwtEncoder,
                "https://different-issuer.test",
                now,
                now.plusSeconds(60)
        ));
    }

    private void assertUnauthorized(String token) throws Exception {
        mockMvc.perform(get("/api/payments")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    private String token(
            JwtEncoder encoder,
            String issuer,
            Instant issuedAt,
            Instant expiresAt) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject("student@example.com")
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims))
                .getTokenValue();
    }
}

package com.paymentgateway.idempotentpaymentgateway;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.context.annotation.Import;
import org.springframework.web.server.ResponseStatusException;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PaymentController.class)
@Import({
        SecurityConfig.class,
        CorsConfig.class,
        JwtConfiguration.class,
        TestJwtPropertiesConfiguration.class
})
class PaymentControllerValidationTest extends JwtTestProperties {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PaymentService paymentService;

    @Test
    void keepsHelloPublicAndRequiresJwtForPaymentApis() throws Exception {
        mockMvc.perform(get("/api/hello"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/payments"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void keepsAuthorizationHeaderAvailableToFrontendCorsRequests()
            throws Exception {
        mockMvc.perform(options("/api/payments")
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "POST")
                        .header(
                                "Access-Control-Request-Headers",
                                "Authorization,Content-Type"
                        ))
                .andExpect(status().isOk())
                .andExpect(header().string(
                        "Access-Control-Allow-Origin",
                        "http://localhost:5173"
                ))
                .andExpect(header().string(
                        "Access-Control-Allow-Headers",
                        org.hamcrest.Matchers.containsString("Authorization")
                ));
    }

    @Test
    void createsValidPayment() throws Exception {
        Payment payment = payment("12.50", "USD");
        when(paymentService.createPayment(
                any(PaymentRequest.class),
                eq("key-1"),
                eq("student@example.com")
        ))
                .thenReturn(payment);

        performAuthenticated(post("/api/payments")
                        .header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amount":12.50,"currency":"USD"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value(12.5))
                .andExpect(jsonPath("$.currency").value("USD"))
                .andExpect(jsonPath("$.owner").doesNotExist())
                .andExpect(jsonPath("$.password").doesNotExist());
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "0"})
    void rejectsNonPositiveAmounts(String amount) throws Exception {
        performCreate("{\"amount\":" + amount + ",\"currency\":\"USD\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.amount").exists());
    }

    @Test
    void rejectsMissingAmount() throws Exception {
        performCreate("{\"currency\":\"USD\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.amount")
                        .value("Amount is required"));
    }

    @Test
    void rejectsAmountWithMoreThanTwoDecimalPlaces() throws Exception {
        performCreate("{\"amount\":1.234,\"currency\":\"USD\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.amount")
                        .value("Amount must have at most 2 decimal places"));
    }

    @Test
    void rejectsMissingCurrency() throws Exception {
        performCreate("{\"amount\":10}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.currency")
                        .value("Currency is required"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "usd", "US", "USDD"})
    void rejectsInvalidCurrencyFormats(String currency) throws Exception {
        String body = "{\"amount\":10,\"currency\":\"" + currency + "\"}";
        performCreate(body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.currency").exists());
    }

    @Test
    void rejectsMissingIdempotencyKey() throws Exception {
        performAuthenticated(post("/api/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":10,\"currency\":\"USD\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Required header 'Idempotency-Key' is missing."));
    }

    @Test
    void rejectsBlankIdempotencyKeyWithStructuredFieldError() throws Exception {
        performAuthenticated(post("/api/payments")
                        .header("Idempotency-Key", " ")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":10,\"currency\":\"USD\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.idempotencyKey")
                        .value("Idempotency-Key must not be blank"));
    }

    @Test
    void rejectsIdempotencyKeyLongerThan255Characters() throws Exception {
        String key = "x".repeat(256);
        performAuthenticated(post("/api/payments")
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":10,\"currency\":\"USD\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.idempotencyKey")
                        .value("Idempotency-Key must not exceed 255 characters"));
    }

    @Test
    void returnsConsistentErrorJsonForBodyValidation() throws Exception {
        performCreate("{\"amount\":0,\"currency\":\"USD\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.path").value("/api/payments"))
                .andExpect(jsonPath("$.fieldErrors.amount")
                        .value("Amount must be greater than zero"));
    }

    @Test
    void returnsAnExistingPaymentById() throws Exception {
        when(paymentService.getPaymentById(42L, "student@example.com"))
                .thenReturn(payment("10.00", "USD"));

        performAuthenticated(get("/api/payments/42"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value(10.0))
                .andExpect(jsonPath("$.currency").value("USD"));
    }

    @Test
    void returnsAllPayments() throws Exception {
        when(paymentService.getAllPayments("student@example.com"))
                .thenReturn(List.of(payment("10.00", "USD")));

        performAuthenticated(get("/api/payments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].amount").value(10.0))
                .andExpect(jsonPath("$[0].currency").value("USD"))
                .andExpect(jsonPath("$[0].status").value("PENDING"));
    }

    @Test
    void returnsEmptyArrayWhenThereAreNoPayments() throws Exception {
        when(paymentService.getAllPayments("student@example.com"))
                .thenReturn(List.of());

        performAuthenticated(get("/api/payments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void preservesNotFoundStatusAndMessage() throws Exception {
        when(paymentService.getPaymentById(404L, "student@example.com")).thenThrow(
                new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Payment not found with ID: 404"
                ));

        performAuthenticated(get("/api/payments/404"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message")
                        .value("Payment not found with ID: 404"))
                .andExpect(jsonPath("$.path").value("/api/payments/404"));
    }

    @Test
    void preservesConflictStatusForIdempotencyMismatch() throws Exception {
        when(paymentService.createPayment(
                any(PaymentRequest.class),
                eq("reused-key"),
                eq("student@example.com")
        ))
                .thenThrow(new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Idempotency key already used with different payment details"
                ));

        performAuthenticated(post("/api/payments")
                        .header("Idempotency-Key", "reused-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":10,\"currency\":\"USD\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"));
    }

    @Test
    void rejectsInvalidPaymentStatusAsBadRequest() throws Exception {
        performAuthenticated(MockMvcRequestBuilders.put("/api/payments/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"INVALID\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }

    @Test
    void returnsBadRequestForMalformedJson() throws Exception {
        performCreate("{\"amount\":")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message")
                        .value("Request body is missing, malformed, or contains an invalid value."));
    }

    @Test
    void returnsConflictForDatabaseConstraintViolationsWithoutDetails() throws Exception {
        when(paymentService.createPayment(
                any(PaymentRequest.class),
                eq("db-key"),
                eq("student@example.com")
        ))
                .thenThrow(new DataIntegrityViolationException(
                        "sensitive SQL and database details"
                ));

        performAuthenticated(post("/api/payments")
                        .header("Idempotency-Key", "db-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":10,\"currency\":\"USD\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message")
                        .value("The request conflicts with existing data."));
    }

    @Test
    void returnsSafeMessageForUnexpectedFailures() throws Exception {
        when(paymentService.getPaymentById(500L, "student@example.com"))
                .thenThrow(new IllegalStateException("internal failure details"));

        performAuthenticated(get("/api/payments/500"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.message")
                        .value("An unexpected server error occurred."));
    }

    private ResultActions performCreate(String body) throws Exception {
        return performAuthenticated(post("/api/payments")
                .header("Idempotency-Key", "test-key")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ResultActions performAuthenticated(
            MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.with(
                jwt().jwt(token -> token.subject("student@example.com"))
        ));
    }

    private Payment payment(String amount, String currency) {
        Payment payment = new Payment();
        payment.setAmount(new BigDecimal(amount));
        payment.setCurrency(currency);
        payment.setStatus(PaymentStatus.PENDING);
        User owner = new User();
        owner.setEmail("student@example.com");
        owner.setPassword("a-hash-that-must-not-be-serialized");
        payment.setOwner(owner);
        return payment;
    }
}

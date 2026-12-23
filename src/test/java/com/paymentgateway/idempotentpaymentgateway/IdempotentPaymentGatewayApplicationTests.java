package com.paymentgateway.idempotentpaymentgateway;

import java.security.SecureRandom;
import java.util.Base64;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(properties = "spring.jpa.hibernate.ddl-auto=none")
class IdempotentPaymentGatewayApplicationTests {

	@DynamicPropertySource
	static void jwtProperties(DynamicPropertyRegistry registry) {
		byte[] secret = new byte[32];
		new SecureRandom().nextBytes(secret);
		registry.add(
				"app.jwt.secret-base64",
				() -> Base64.getEncoder().encodeToString(secret)
		);
	}

	@Test
	void contextLoads() {
	}

}

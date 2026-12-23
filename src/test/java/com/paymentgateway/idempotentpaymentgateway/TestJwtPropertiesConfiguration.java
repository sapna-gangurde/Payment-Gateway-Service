package com.paymentgateway.idempotentpaymentgateway;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.TestConfiguration;

@TestConfiguration(proxyBeanMethods = false)
@EnableConfigurationProperties(JwtProperties.class)
class TestJwtPropertiesConfiguration {
}

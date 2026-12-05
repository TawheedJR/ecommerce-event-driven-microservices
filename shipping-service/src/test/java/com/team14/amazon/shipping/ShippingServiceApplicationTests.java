package com.team14.amazon.shipping;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.SpringBootTest;

// Starts the whole service, so it needs the databases and brokers from docker-compose.
// Run with INTEGRATION_TESTS=true after `docker compose up -d`.
@EnabledIfEnvironmentVariable(named = "INTEGRATION_TESTS", matches = "true")
@SpringBootTest
class ShippingServiceApplicationTests {

    @Test
    void contextLoads() {
    }

}

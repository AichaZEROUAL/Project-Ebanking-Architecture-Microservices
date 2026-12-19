package org.aichazeroual.creditservice;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:credit-test;DB_CLOSE_DELAY=-1",
        "eureka.client.enabled=false"
})
@org.springframework.test.context.ActiveProfiles("test")
class CreditServiceApplicationTests {

    @Test
    void contextLoads() {
    }

}

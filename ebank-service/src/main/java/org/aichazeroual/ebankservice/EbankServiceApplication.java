package org.aichazeroual.ebankservice;

import org.aichazeroual.ebankservice.entities.AccountType;
import org.aichazeroual.ebankservice.entities.BankAccount;
import org.aichazeroual.ebankservice.service.BankAccountService;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.Bean;

import java.math.BigDecimal;
import java.util.List;

@SpringBootApplication
@EnableFeignClients
public class EbankServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(EbankServiceApplication.class, args);
    }

    @Bean
    CommandLineRunner commandLineRunner(BankAccountService bankAccountService) {
        return args -> {
            // customer ids 1..3 match the customers seeded by customer-service
            List<Long> customerIds = List.of(1L, 2L, 3L);
            customerIds.forEach(customerId -> {
                bankAccountService.saveAccount(BankAccount.builder()
                        .type(AccountType.CURRENT_ACCOUNT)
                        .balance(BigDecimal.valueOf(1000 + Math.random() * 9000).setScale(2, java.math.RoundingMode.HALF_UP))
                        .currency("MAD")
                        .customerId(customerId)
                        .build());
                bankAccountService.saveAccount(BankAccount.builder()
                        .type(AccountType.SAVINGS_ACCOUNT)
                        .balance(BigDecimal.valueOf(5000 + Math.random() * 20000).setScale(2, java.math.RoundingMode.HALF_UP))
                        .currency("MAD")
                        .customerId(customerId)
                        .build());
            });
        };
    }
}

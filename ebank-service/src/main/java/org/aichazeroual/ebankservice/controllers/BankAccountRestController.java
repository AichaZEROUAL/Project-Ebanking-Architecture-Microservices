package org.aichazeroual.ebankservice.controllers;

import org.aichazeroual.ebankservice.entities.BankAccount;
import org.aichazeroual.ebankservice.service.BankAccountService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class BankAccountRestController {
    private final BankAccountService bankAccountService;

    public BankAccountRestController(BankAccountService bankAccountService) {
        this.bankAccountService = bankAccountService;
    }

    @GetMapping("/accounts")
    public List<BankAccount> getAllAccounts() {
        return bankAccountService.getAllAccounts();
    }

    @GetMapping("/accounts/{id}")
    public BankAccount findAccountById(@PathVariable String id) {
        return bankAccountService.findAccountById(id);
    }

    @GetMapping("/customers/{customerId}/accounts")
    public List<BankAccount> findAccountsByCustomerId(@PathVariable Long customerId) {
        return bankAccountService.findAccountsByCustomerId(customerId);
    }

    @PostMapping("/accounts")
    public BankAccount saveAccount(@RequestBody BankAccount bankAccount) {
        return bankAccountService.saveAccount(bankAccount);
    }
}

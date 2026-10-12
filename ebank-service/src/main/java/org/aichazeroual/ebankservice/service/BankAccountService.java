package org.aichazeroual.ebankservice.service;

import org.aichazeroual.ebankservice.entities.BankAccount;
import org.aichazeroual.ebankservice.exceptions.BankAccountNotFoundException;
import org.aichazeroual.ebankservice.repository.BankAccountRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;

@Service
public class BankAccountService {
    private final BankAccountRepository bankAccountRepository;

    public BankAccountService(BankAccountRepository bankAccountRepository) {
        this.bankAccountRepository = bankAccountRepository;
    }

    public List<BankAccount> getAllAccounts() {
        return bankAccountRepository.findAll();
    }

    public BankAccount findAccountById(String accountId) {
        return bankAccountRepository.findById(accountId)
                .orElseThrow(() -> new BankAccountNotFoundException(accountId));
    }

    public List<BankAccount> findAccountsByCustomerId(Long customerId) {
        return bankAccountRepository.findByCustomerId(customerId);
    }

    public BankAccount saveAccount(BankAccount bankAccount) {
        bankAccount.setAccountId(null); // always let the database generate the id
        if (bankAccount.getCreatedAt() == null) {
            bankAccount.setCreatedAt(LocalDate.now());
        }
        return bankAccountRepository.save(bankAccount);
    }
}

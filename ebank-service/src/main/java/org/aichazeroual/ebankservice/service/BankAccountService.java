package org.aichazeroual.ebankservice.service;

import feign.FeignException;
import org.aichazeroual.ebankservice.clients.CustomerRestClient;
import org.aichazeroual.ebankservice.entities.BankAccount;
import org.aichazeroual.ebankservice.exceptions.BankAccountNotFoundException;
import org.aichazeroual.ebankservice.model.Customer;
import org.aichazeroual.ebankservice.repository.BankAccountRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class BankAccountService {
    private final BankAccountRepository bankAccountRepository;
    private final CustomerRestClient customerRestClient;

    public BankAccountService(BankAccountRepository bankAccountRepository,
                              CustomerRestClient customerRestClient) {
        this.bankAccountRepository = bankAccountRepository;
        this.customerRestClient = customerRestClient;
    }

    public List<BankAccount> getAllAccounts() {
        List<BankAccount> accounts = bankAccountRepository.findAll();
        // one call per distinct customer, so that each one gets its own fallback if needed
        Map<Long, Customer> customers = new HashMap<>();
        accounts.forEach(account -> account.setCustomer(
                customers.computeIfAbsent(account.getCustomerId(), this::findCustomer)));
        return accounts;
    }

    public BankAccount findAccountById(String accountId) {
        BankAccount account = bankAccountRepository.findById(accountId)
                .orElseThrow(() -> new BankAccountNotFoundException(accountId));
        account.setCustomer(findCustomer(account.getCustomerId()));
        return account;
    }

    public List<BankAccount> findAccountsByCustomerId(Long customerId) {
        List<BankAccount> accounts = bankAccountRepository.findByCustomerId(customerId);
        if (!accounts.isEmpty()) {
            Customer customer = findCustomer(customerId);
            accounts.forEach(account -> account.setCustomer(customer));
        }
        return accounts;
    }

    public BankAccount saveAccount(BankAccount bankAccount) {
        bankAccount.setAccountId(null); // always let the database generate the id
        if (bankAccount.getCreatedAt() == null) {
            bankAccount.setCreatedAt(LocalDate.now());
        }
        return bankAccountRepository.save(bankAccount);
    }

    /** Returns the customer, or null when customer-service answers 404. */
    private Customer findCustomer(Long customerId) {
        try {
            return customerRestClient.findCustomerById(customerId);
        } catch (FeignException.NotFound e) {
            return null;
        }
    }
}

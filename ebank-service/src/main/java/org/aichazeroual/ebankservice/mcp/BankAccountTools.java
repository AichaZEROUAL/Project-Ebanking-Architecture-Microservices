package org.aichazeroual.ebankservice.mcp;

import org.aichazeroual.ebankservice.entities.AccountType;
import org.aichazeroual.ebankservice.entities.BankAccount;
import org.aichazeroual.ebankservice.service.BankAccountService;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;

/** Bank account features exposed to AI agents through MCP. */
@Component
public class BankAccountTools {
    private final BankAccountService bankAccountService;

    public BankAccountTools(BankAccountService bankAccountService) {
        this.bankAccountService = bankAccountService;
    }

    @Tool(description = "List all the bank accounts, each one with its owner (customer)")
    public List<BankAccount> getAllAccounts() {
        return bankAccountService.getAllAccounts();
    }

    @Tool(description = "Find a bank account by its id (a UUID), with its owner")
    public BankAccount getAccountById(@ToolParam(description = "The account id (UUID)") String accountId) {
        return bankAccountService.findAccountById(accountId);
    }

    @Tool(description = "List the bank accounts of a given customer")
    public List<BankAccount> getAccountsByCustomerId(@ToolParam(description = "The customer id") Long customerId) {
        return bankAccountService.findAccountsByCustomerId(customerId);
    }

    @Tool(description = "Open a new bank account for an existing customer")
    public BankAccount createAccount(
            @ToolParam(description = "Initial balance") BigDecimal balance,
            @ToolParam(description = "Currency code, for example MAD or EUR") String currency,
            @ToolParam(description = "Account type: CURRENT_ACCOUNT or SAVINGS_ACCOUNT") AccountType type,
            @ToolParam(description = "Id of the customer who owns the account") Long customerId) {
        BankAccount saved = bankAccountService.saveAccount(BankAccount.builder()
                .balance(balance)
                .currency(currency)
                .type(type)
                .customerId(customerId)
                .build());
        // read it back so that the answer also contains the owner
        return bankAccountService.findAccountById(saved.getAccountId());
    }
}

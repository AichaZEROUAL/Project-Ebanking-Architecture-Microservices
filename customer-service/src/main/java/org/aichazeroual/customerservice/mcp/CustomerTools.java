package org.aichazeroual.customerservice.mcp;

import org.aichazeroual.customerservice.entities.Customer;
import org.aichazeroual.customerservice.service.CustomerService;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.List;

/** Customer features exposed to AI agents through MCP. */
@Component
public class CustomerTools {
    private final CustomerService customerService;

    public CustomerTools(CustomerService customerService) {
        this.customerService = customerService;
    }

    @Tool(description = "List all the bank customers")
    public List<Customer> getAllCustomers() {
        return customerService.getAllCustomers();
    }

    @Tool(description = "Find a bank customer by its id")
    public Customer getCustomerById(@ToolParam(description = "The customer id") Long id) {
        return customerService.findCustomerById(id);
    }

    @Tool(description = "Create a new bank customer")
    public Customer createCustomer(@ToolParam(description = "Full name of the customer") String name,
                                   @ToolParam(description = "Email address of the customer") String email) {
        return customerService.saveCustomer(Customer.builder().name(name).email(email).build());
    }
}

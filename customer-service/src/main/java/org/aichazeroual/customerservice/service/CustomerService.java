package org.aichazeroual.customerservice.service;

import org.aichazeroual.customerservice.entities.Customer;
import org.aichazeroual.customerservice.exceptions.CustomerNotFoundException;
import org.aichazeroual.customerservice.repository.CustomerRepository;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class CustomerService {
    private CustomerRepository customerRepository;
    public CustomerService(CustomerRepository customerRepository) {
        this.customerRepository = customerRepository;
    }

    public List<Customer> getAllCustomers() {
        return customerRepository.findAll();
    }

    public Customer findCustomerById(Long id) {
        return customerRepository.findById(id).orElseThrow(() -> new CustomerNotFoundException(id));
    }

    public Customer saveCustomer(Customer customer) {
        return customerRepository.save(customer);
    }

}

package org.aichazeroual.ebankservice.clients;

import org.aichazeroual.ebankservice.model.Customer;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.List;

// The url property is temporary: it will be replaced by service discovery (Eureka).
@FeignClient(name = "customer-service", url = "${customer-service.url}",
        fallbackFactory = CustomerRestClientFallbackFactory.class)
public interface CustomerRestClient {

    @GetMapping("/customers/{id}")
    Customer findCustomerById(@PathVariable("id") Long id);

    @GetMapping("/customers")
    List<Customer> allCustomers();
}

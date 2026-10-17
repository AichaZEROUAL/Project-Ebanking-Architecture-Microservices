package org.aichazeroual.ebankservice.clients;

import feign.FeignException;
import org.aichazeroual.ebankservice.model.Customer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Called when customer-service is unreachable or the circuit is open.
 * A 404 is a business answer, not a failure: it is passed on unchanged.
 */
@Component
public class CustomerRestClientFallbackFactory implements FallbackFactory<CustomerRestClient> {
    private static final Logger log = LoggerFactory.getLogger(CustomerRestClientFallbackFactory.class);

    @Override
    public CustomerRestClient create(Throwable cause) {
        return new CustomerRestClient() {
            @Override
            public Customer findCustomerById(Long id) {
                if (cause instanceof FeignException.NotFound notFound) {
                    throw notFound;
                }
                log.warn("customer-service unavailable, fallback for customer {}: {}", id, cause.toString());
                return new Customer(id, "Not available", "Not available");
            }

            @Override
            public List<Customer> allCustomers() {
                if (cause instanceof FeignException.NotFound notFound) {
                    throw notFound;
                }
                log.warn("customer-service unavailable, fallback for customer list: {}", cause.toString());
                return List.of();
            }
        };
    }
}

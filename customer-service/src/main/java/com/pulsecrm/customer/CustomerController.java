package com.pulsecrm.customer;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api")
public class CustomerController {
    private final CustomerRepository customers;
    private final CustomerPredictionPublisher predictions;

    public CustomerController(CustomerRepository customers, CustomerPredictionPublisher predictions) {
        this.customers = customers;
        this.predictions = predictions;
    }

    @GetMapping("/customers")
    public List<Customer> list() { return customers.findAll(); }

    @PostMapping("/customers")
    @ResponseStatus(HttpStatus.CREATED)
    public Customer create(@Valid @RequestBody Customer c) {
        Customer saved = customers.save(c);
        predictions.customerCreated(saved);
        return saved;
    }

    @PostMapping("/customers/{id}/refresh")
    public Customer refresh(@PathVariable Long id) {
        Customer customer = customers.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        predictions.requestPrediction(customer, 0, "");
        return customer;
    }

}

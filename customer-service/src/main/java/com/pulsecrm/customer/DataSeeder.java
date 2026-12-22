package com.pulsecrm.customer;

import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;

/** Données de démonstration insérées au premier démarrage. */
@Component
@ConditionalOnProperty(name = "pulsecrm.seeder.enabled", havingValue = "true", matchIfMissing = true)
public class DataSeeder implements CommandLineRunner {
    private final CustomerRepository customers;
    private final CustomerPredictionPublisher predictions;

    public DataSeeder(CustomerRepository customers, CustomerPredictionPublisher predictions) {
        this.customers = customers;
        this.predictions = predictions;
    }

    @Override
    public void run(String... args) {
        if (customers.count() == 0) {
            List<Customer> seededCustomers = List.of(
                    new Customer("Client A — Amine Ben Salah", "amine@example.com", "Premium", 20, 1, 2),
                    new Customer("Client B — Sarra Trabelsi", "sarra@example.com", "Standard", 40, 0, 0),
                    new Customer("Client C — Karim Mejri", "karim@example.com", "Premium", 0, 0, 0)
            );
            List<DemoProfile> profiles = List.of(
                    new DemoProfile(4, 110, "Month-to-month"),
                    new DemoProfile(18, 75, "Month-to-month"),
                    new DemoProfile(36, 75, "Two year")
            );
            for (int i = 0; i < seededCustomers.size(); i++) {
                Customer customer = seededCustomers.get(i);
                DemoProfile profile = profiles.get(i);
                customer.setTenureMonths(profile.tenureMonths());
                customer.setMonthlyCharges(java.math.BigDecimal.valueOf(profile.monthlyCharges()));
                customer.setContractType(profile.contractType());
                customer.setAgentName("Agent PulseCRM");
                customer.setAgentEmail("agent@pulsecrm.local");
                customers.save(customer);
            }
        }
        for (Customer customer : customers.findAll()) {
            predictions.customerCreated(customer);
        }
    }

    private record DemoProfile(int tenureMonths, int monthlyCharges, String contractType) {}
}

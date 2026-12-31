package com.cloudkitchen.order_engine.config;

import com.cloudkitchen.order_engine.dto.RegisterKitchenRequest;
import com.cloudkitchen.order_engine.service.KitchenService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Gives the public demo "kitchen" login a kitchen to run, so visitors land on
 * its orders instead of the setup form. Only with DEMO_ACCOUNTS_ENABLED=true.
 */
@Component
@ConditionalOnProperty(name = "demo.accounts.enabled", havingValue = "true")
public class DemoKitchen implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoKitchen.class);

    static final String OWNER = "kitchen";

    private final KitchenService kitchenService;

    public DemoKitchen(KitchenService kitchenService) {
        this.kitchenService = kitchenService;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            if (kitchenService.findOwnedBy(OWNER).isPresent()) {
                return;
            }
            RegisterKitchenRequest request = new RegisterKitchenRequest();
            request.setName("Demo Kitchen");
            request.setVegetarianOnly(false);
            request.setLatitude(22.7196);
            request.setLongitude(75.8577);
            kitchenService.register(OWNER, request);
        } catch (RuntimeException e) {
            // Demo data must never stop the service from starting.
            log.warn("Could not create the demo kitchen", e);
        }
    }
}

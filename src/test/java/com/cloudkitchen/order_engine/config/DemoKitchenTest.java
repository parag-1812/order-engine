package com.cloudkitchen.order_engine.config;

import com.cloudkitchen.order_engine.kitchen.KitchenEntity;
import com.cloudkitchen.order_engine.service.KitchenService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DemoKitchenTest {

    private final KitchenService kitchens = mock(KitchenService.class);

    @Test
    void isOffUnlessEnabled() {
        ApplicationContextRunner runner = new ApplicationContextRunner()
                .withBean(KitchenService.class, () -> kitchens)
                .withUserConfiguration(DemoKitchen.class);
        runner.withPropertyValues("demo.accounts.enabled=false")
                .run(context -> assertThat(context).doesNotHaveBean(DemoKitchen.class));
        runner.withPropertyValues("demo.accounts.enabled=true")
                .run(context -> assertThat(context).hasSingleBean(DemoKitchen.class));
    }

    @Test
    void createsTheKitchenOnce() {
        when(kitchens.findOwnedBy("kitchen")).thenReturn(Optional.empty());
        new DemoKitchen(kitchens).run(null);
        verify(kitchens).register(eq("kitchen"), argThat(request -> "Demo Kitchen".equals(request.getName())));
    }

    @Test
    void keepsAnExistingKitchen() {
        when(kitchens.findOwnedBy("kitchen"))
                .thenReturn(Optional.of(new KitchenEntity("Mine", true, 0, 0, "kitchen")));
        new DemoKitchen(kitchens).run(null);
        verify(kitchens, never()).register(any(), any());
    }

    @Test
    void aFailureDoesNotStopTheService() {
        when(kitchens.findOwnedBy("kitchen")).thenThrow(new IllegalStateException("database is down"));
        assertThatCode(() -> new DemoKitchen(kitchens).run(null)).doesNotThrowAnyException();
    }
}

package com.cloudkitchen.order_engine;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end through the real Spring context: security rules, controllers,
 * service, JPA and the Flyway-built H2 schema with its seed data.
 */
@SpringBootTest
@AutoConfigureMockMvc
class OrderApiIntegrationTest {

    @Autowired
    private MockMvc mvc;

    private static final String ONE_PANEER = """
            {"items":[{"ingredientId":1,"quantity":1}]}
            """;

    private static RequestPostProcessor newCustomer() {
        return user("customer-" + UUID.randomUUID()).roles("USER");
    }

    // ---------- Actuator ----------

    @Test
    void healthAndReadinessArePublic() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
        mvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isOk());
    }

    @Test
    void otherActuatorEndpointsAreNotExposed() throws Exception {
        mvc.perform(get("/actuator/env").with(user("admin").roles("ADMIN")))
                .andExpect(status().isNotFound());
    }

    // ---------- Pagination ----------

    @Test
    void customerOrderHistoryIsPaginatedNewestFirst() throws Exception {
        RequestPostProcessor customer = newCustomer();
        for (int i = 0; i < 3; i++) {
            mvc.perform(post("/orders").with(customer)
                            .contentType(MediaType.APPLICATION_JSON).content(ONE_PANEER))
                    .andExpect(status().isOk());
        }

        String firstPage = mvc.perform(get("/orders/customer/page").param("size", "2").with(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.last").value(false))
                .andReturn().getResponse().getContentAsString();

        // Default sort is id DESC: newest order first.
        int newest = JsonPath.read(firstPage, "$.content[0].orderId");
        int next = JsonPath.read(firstPage, "$.content[1].orderId");
        assertThat(newest).isGreaterThan(next);

        mvc.perform(get("/orders/customer/page").param("size", "2").param("page", "1").with(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.last").value(true));
    }

    @Test
    void pageSizeIsCappedAt100() throws Exception {
        mvc.perform(get("/admin/orders/page").param("size", "100000").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(100));
    }

    @Test
    void sortingByAnUnknownFieldIsABadRequest() throws Exception {
        mvc.perform(get("/admin/orders/page").param("sort", "password,desc").with(user("admin").roles("ADMIN")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Cannot sort by 'password'"));
    }

    // ---------- Security on the new endpoints ----------

    @Test
    void adminOrderPageRequiresAdminRole() throws Exception {
        mvc.perform(get("/admin/orders/page"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/admin/orders/page").with(newCustomer()))
                .andExpect(status().isForbidden());
    }

    @Test
    void kitchenOrderPageIsOnlyForTheKitchenOwner() throws Exception {
        // Seeded kitchen 1 has no owner, so no kitchen account may read its queue.
        mvc.perform(get("/orders/kitchen/1/page").with(user("someone-else").roles("KITCHEN")))
                .andExpect(status().isForbidden());
    }
}

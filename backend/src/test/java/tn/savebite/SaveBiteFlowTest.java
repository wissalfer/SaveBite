package tn.savebite;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:savebite;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.jwt.secret=savebite-test-secret-with-at-least-thirty-two-bytes"
})
@AutoConfigureMockMvc
class SaveBiteFlowTest {
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper mapper;

    // Le contexte Spring est testé avec H2 : aucune donnée de la base Docker n'est modifiée.
    @Test
    void customerCanReserveOnceAndMerchantCanConfirmPickup() throws Exception {
        // Crée les trois rôles nécessaires au scénario : commerçant et deux clients.
        String merchantToken = register("merchant@savebite.test", "MERCHANT", "Boulangerie Test").token();
        String firstCustomerToken = register("client1@savebite.test", "CUSTOMER", null).token();
        String secondCustomerToken = register("client2@savebite.test", "CUSTOMER", null).token();
        LocalDateTime pickupStart = LocalDateTime.now().plusHours(1).withSecond(0).withNano(0);
        LocalDateTime pickupEnd = pickupStart.plusHours(1);

        MvcResult published = mvc.perform(post("/api/baskets")
                        .header("Authorization", bearer(merchantToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "title", "Panier du soir",
                                "description", "Viennoiseries du jour",
                                "category", "Boulangerie",
                                "quantity", 1,
                                "originalPrice", 10,
                                "price", 6,
                                "pickupStart", pickupStart,
                                "pickupEnd", pickupEnd))))
                .andExpect(status().isCreated())
                .andReturn();
        long basketId = mapper.readTree(published.getResponse().getContentAsString()).get("id").asLong();

        // Le premier client réserve le seul panier; le second doit être refusé.
        MvcResult reserved = mvc.perform(post("/api/baskets/{id}/reservations", basketId)
                        .header("Authorization", bearer(firstCustomerToken)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode firstReservation = mapper.readTree(reserved.getResponse().getContentAsString());
        long reservationId = firstReservation.get("id").asLong();

        mvc.perform(post("/api/baskets/{id}/reservations", basketId)
                        .header("Authorization", bearer(secondCustomerToken)))
                .andExpect(status().isConflict());
        mvc.perform(get("/api/merchant/baskets").header("Authorization", bearer(firstCustomerToken)))
                .andExpect(status().isForbidden());

        // Une annulation avant le retrait restitue le stock disponible.
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(
                        "/api/reservations/{id}", reservationId)
                        .header("Authorization", bearer(firstCustomerToken)))
                .andExpect(status().isNoContent());
        MvcResult available = mvc.perform(get("/api/baskets"))
                .andExpect(status().isOk())
                .andReturn();
        assertEquals(1, mapper.readTree(available.getResponse().getContentAsString())
                .get(0).get("availableQuantity").asInt());

        // Le client réserve de nouveau; le commerçant confirme avec le code de retrait.
        MvcResult renewed = mvc.perform(post("/api/baskets/{id}/reservations", basketId)
                        .header("Authorization", bearer(firstCustomerToken)))
                .andExpect(status().isCreated())
                .andReturn();
        String code = mapper.readTree(renewed.getResponse().getContentAsString()).get("pickupCode").asText();

        mvc.perform(post("/api/merchant/reservations/pickup")
                        .header("Authorization", bearer(merchantToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("code", code))))
                .andExpect(status().isOk());

        MvcResult mine = mvc.perform(get("/api/reservations/mine")
                        .header("Authorization", bearer(firstCustomerToken)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode reservation = mapper.readTree(mine.getResponse().getContentAsString()).get(0);
        assertEquals("PICKED_UP", reservation.get("status").asText());
        assertEquals(code, reservation.get("pickupCode").asText());
    }

    private AuthResult register(String email, String role, String businessName) throws Exception {
        Map<String, Object> request = Map.of(
                "name", role.equals("MERCHANT") ? "Commerce Test" : "Client Test",
                "email", email,
                "password", "savebite-password",
                "role", role,
                "businessName", businessName == null ? "" : businessName,
                "city", role.equals("MERCHANT") ? "Tunis" : "");
        mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(request)))
                .andExpect(status().isCreated());
        MvcResult result = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("email", email, "password", "savebite-password"))))
                .andExpect(status().isOk())
                .andReturn();
        return new AuthResult(mapper.readTree(result.getResponse().getContentAsString()).get("token").asText());
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private record AuthResult(String token) {}
}

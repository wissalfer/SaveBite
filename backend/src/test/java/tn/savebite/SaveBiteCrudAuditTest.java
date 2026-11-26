package tn.savebite;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tn.savebite.user.Role;
import tn.savebite.user.UserAccount;
import tn.savebite.user.UserRepository;
import tn.savebite.basket.Basket;
import tn.savebite.basket.BasketRepository;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:savebite-qa;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.jwt.secret=savebite-qa-secret-with-at-least-thirty-two-bytes"
})
@AutoConfigureMockMvc
class SaveBiteCrudAuditTest {
    private static final String PASSWORD = "savebite-password";

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper mapper;
    @Autowired private UserRepository users;
    @Autowired private BasketRepository baskets;
    @Autowired private PasswordEncoder passwordEncoder;

    // Couvre les fiches commerce, le CRUD des paniers, les droits, la pagination et l'audit.
    @Test
    void storeAndBasketCrudIsPagedAndAudited() throws Exception {
        String merchantEmail = email("merchant");
        String merchantToken = register(merchantEmail, "MERCHANT", "Commerce QA").token();

        mvc.perform(get("/api/merchant/store").header("Authorization", bearer(merchantToken)))
                .andExpect(status().isOk());
        mvc.perform(put("/api/merchant/store")
                        .header("Authorization", bearer(merchantToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("businessName", "Commerce modifié", "city", "Tunis", "address", "Rue QA"))))
                .andExpect(status().isOk());
        mvc.perform(post("/api/merchant/store")
                        .header("Authorization", bearer(merchantToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("businessName", "Doublon", "city", "Tunis"))))
                .andExpect(status().isConflict());

        long[] basketIds = new long[3];
        for (int index = 0; index < basketIds.length; index++) {
            basketIds[index] = publishBasket(merchantToken, "QA panier " + index).get("id").asLong();
        }

        // Prépare 1 000 offres pour vérifier le filtrage et les métadonnées de pagination.
        UserAccount merchant = users.findByEmailIgnoreCase(merchantEmail).orElseThrow();
        List<Basket> highVolumeFixtures = new ArrayList<>(1000);
        LocalDateTime pickupStart = LocalDateTime.now().plusHours(4).withSecond(0).withNano(0);
        for (int index = 0; index < 1000; index++) {
            Basket basket = new Basket();
            basket.setMerchant(merchant);
            basket.setTitle("Recherche volumique " + index);
            basket.setDescription("Fixture de pagination");
            basket.setCategory("QA-volume");
            basket.setQuantity(1);
            basket.setReservedQuantity(0);
            basket.setOriginalPrice(new BigDecimal("10.00"));
            basket.setPrice(new BigDecimal("6.00"));
            basket.setPickupStart(pickupStart);
            basket.setPickupEnd(pickupStart.plusHours(1));
            highVolumeFixtures.add(basket);
        }
        baskets.saveAll(highVolumeFixtures);
        MvcResult highVolumePage = mvc.perform(get("/api/baskets")
                        .param("city", "Tunis")
                        .param("category", "qa-volume")
                        .param("page", "0")
                        .param("size", "50"))
                .andExpect(status().isOk())
                .andReturn();
        assertEquals("1000", highVolumePage.getResponse().getHeader("X-Total-Count"));
        assertEquals("20", highVolumePage.getResponse().getHeader("X-Total-Pages"));
        assertEquals(50, mapper.readTree(highVolumePage.getResponse().getContentAsString()).size());

        // Vérifie qu'une recherche ordinaire renvoie les pages et le nombre total attendus.
        MvcResult firstPage = mvc.perform(get("/api/baskets")
                        .param("city", "Tunis")
                        .param("category", "Boulangerie")
                        .param("page", "0")
                        .param("size", "2"))
                .andExpect(status().isOk())
                .andReturn();
        assertEquals("3", firstPage.getResponse().getHeader("X-Total-Count"));
        assertEquals("2", firstPage.getResponse().getHeader("X-Total-Pages"));
        assertEquals(2, mapper.readTree(firstPage.getResponse().getContentAsString()).size());

        MvcResult secondPage = mvc.perform(get("/api/baskets")
                        .param("city", "Tunis")
                        .param("category", "Boulangerie")
                        .param("page", "1")
                        .param("size", "2"))
                .andExpect(status().isOk())
                .andReturn();
        assertEquals(1, mapper.readTree(secondPage.getResponse().getContentAsString()).size());

        Map<String, Object> updatedBasket = basketRequest("QA panier modifié");
        mvc.perform(put("/api/baskets/{id}", basketIds[0])
                        .header("Authorization", bearer(merchantToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(updatedBasket)))
                .andExpect(status().isOk());

        // Un compte qui possède encore des paniers ne peut pas être supprimé.
        String adminToken = adminToken();
        mvc.perform(delete("/api/admin/users/{id}", userId(merchantEmail))
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isConflict());
        for (long basketId : basketIds) {
            mvc.perform(delete("/api/baskets/{id}", basketId)
                            .header("Authorization", bearer(merchantToken)))
                    .andExpect(status().isNoContent());
        }
        baskets.deleteAllInBatch(highVolumeFixtures);

        mvc.perform(delete("/api/merchant/store").header("Authorization", bearer(merchantToken)))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/merchant/store").header("Authorization", bearer(merchantToken)))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/merchant/store")
                        .header("Authorization", bearer(merchantToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("businessName", "Commerce recréé", "city", "Sousse"))))
                .andExpect(status().isCreated());

        MvcResult audit = mvc.perform(get("/api/admin/audit")
                        .param("action", "BASKET_DELETED")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andReturn();
        assertEquals(3, mapper.readTree(audit.getResponse().getContentAsString()).size());
        mvc.perform(get("/api/admin/audit").header("Authorization", bearer(merchantToken)))
                .andExpect(status().isForbidden());
    }

    // Couvre le cycle de vie d'un compte admin, la validation des dates et la conservation de l'audit.
    @Test
    void adminCanManageAccountsAndRejectsInvalidDateRanges() throws Exception {
        String adminToken = adminToken();
        String accountEmail = email("managed");
        Map<String, Object> createRequest = new HashMap<>();
        createRequest.put("name", "Compte QA");
        createRequest.put("email", accountEmail);
        createRequest.put("password", PASSWORD);
        createRequest.put("role", "CUSTOMER");

        MvcResult created = mvc.perform(post("/api/admin/users")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(createRequest)))
                .andExpect(status().isCreated())
                .andReturn();
        long accountId = mapper.readTree(created.getResponse().getContentAsString()).get("id").asLong();

        mvc.perform(put("/api/admin/users/{id}", accountId)
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", "Compte renommé"))))
                .andExpect(status().isOk());
        // La suspension bloque la connexion; la réactivation la rend de nouveau possible.
        mvc.perform(put("/api/admin/users/{id}/suspension", accountId)
                        .param("suspended", "true")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk());
        mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", accountEmail, "password", PASSWORD))))
                .andExpect(status().isUnauthorized());
        mvc.perform(put("/api/admin/users/{id}/suspension", accountId)
                        .param("suspended", "false")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk());
        mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", accountEmail, "password", PASSWORD))))
                .andExpect(status().isOk());
        mvc.perform(delete("/api/admin/users/{id}", accountId)
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isNoContent());

        // Une période inversée doit être rejetée; les événements d'audit restent consultables.
        LocalDate today = LocalDate.now();
        mvc.perform(get("/api/admin/dashboard")
                        .param("from", today.plusDays(1).toString())
                        .param("to", today.toString())
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isBadRequest());
        MvcResult retainedAudit = mvc.perform(get("/api/admin/audit")
                        .param("action", "USER_LOGIN")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andReturn();
        assertTrue(StreamSupport.stream(
                        mapper.readTree(retainedAudit.getResponse().getContentAsString()).spliterator(), false)
                .anyMatch(entry -> accountEmail.equals(entry.path("actorEmail").asText())));
        mvc.perform(get("/api/admin/audit")
                        .param("action", "USER_CREATED")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(result -> assertTrue(mapper.readTree(result.getResponse().getContentAsString()).size() >= 1));
    }

    private JsonNode publishBasket(String token, String title) throws Exception {
        MvcResult result = mvc.perform(post("/api/baskets")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(basketRequest(title))))
                .andExpect(status().isCreated())
                .andReturn();
        return mapper.readTree(result.getResponse().getContentAsString());
    }

    private Map<String, Object> basketRequest(String title) {
        LocalDateTime start = LocalDateTime.now().plusHours(2).withSecond(0).withNano(0);
        Map<String, Object> request = new HashMap<>();
        request.put("title", title);
        request.put("description", "Panier de test QA");
        request.put("category", "Boulangerie");
        request.put("quantity", 2);
        request.put("originalPrice", 10);
        request.put("price", 6);
        request.put("pickupStart", start);
        request.put("pickupEnd", start.plusHours(1));
        return request;
    }

    private AuthResult register(String email, String role, String businessName) throws Exception {
        Map<String, Object> request = new HashMap<>();
        request.put("name", "Test SaveBite");
        request.put("email", email);
        request.put("password", PASSWORD);
        request.put("role", role);
        request.put("businessName", businessName == null ? "" : businessName);
        request.put("city", role.equals("MERCHANT") ? "Tunis" : "");
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(json(request)))
                .andExpect(status().isCreated());
        MvcResult login = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn();
        return new AuthResult(mapper.readTree(login.getResponse().getContentAsString()).get("token").asText());
    }

    private String adminToken() throws Exception {
        UserAccount admin = new UserAccount();
        admin.setName("Administrateur QA");
        admin.setEmail(email("admin"));
        admin.setPasswordHash(passwordEncoder.encode(PASSWORD));
        admin.setRole(Role.ADMIN);
        users.save(admin);
        MvcResult login = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", admin.getEmail(), "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn();
        return mapper.readTree(login.getResponse().getContentAsString()).get("token").asText();
    }

    private long userId(String email) {
        return users.findByEmailIgnoreCase(email).orElseThrow().getId();
    }

    private String json(Object value) throws Exception {
        return mapper.writeValueAsString(value);
    }

    private static String email(String prefix) {
        return prefix + "-" + UUID.randomUUID() + "@savebite.test";
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private record AuthResult(String token) {}
}

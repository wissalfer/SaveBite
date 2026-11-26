package tn.savebite.basket;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class BasketSuggestionTest {
    // Test unitaire de la logique de suggestion de remise.
    // Vérifie qu'une offre proche de la fin du retrait reçoit une remise plus importante.
    @Test
    void suggestsStrongerDiscountNearPickupEndAndLeavesDecisionToMerchant() {
        PriceSuggestionService service = new PriceSuggestionService();
        LocalDateTime soon = LocalDateTime.now().plusMinutes(30);

        BasketController.PriceSuggestion suggestion = service.suggest("Boulangerie", new BigDecimal("10.00"), 8, soon);

        assertEquals(50, suggestion.minDiscountPercent());
        assertEquals(60, suggestion.maxDiscountPercent());
        assertEquals(new BigDecimal("4.00"), suggestion.suggestedPrice());
    }

    // Vérifie qu'un retrait plus éloigné et un petit stock produisent une remise plus modérée.
    @Test
    void usesSmallerDiscountForEarlierPickupAndSmallRemainingStock() {
        PriceSuggestionService service = new PriceSuggestionService();
        LocalDateTime later = LocalDateTime.now().plusHours(5);

        BasketController.PriceSuggestion suggestion = service.suggest("Café", new BigDecimal("12.00"), 2, later);

        assertEquals(20, suggestion.minDiscountPercent());
        assertEquals(40, suggestion.maxDiscountPercent());
        assertEquals(new BigDecimal("8.40"), suggestion.suggestedPrice());
    }
}

package tn.savebite.basket;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;

@Service
public class PriceSuggestionService {
    public BasketController.PriceSuggestion suggest(String category, BigDecimal originalPrice,
                                                   int remainingQuantity, LocalDateTime closingTime) {
        long minutes = Math.max(0, Duration.between(LocalDateTime.now(), closingTime).toMinutes());
        int discount = minutes <= 60 ? 50 : minutes <= 180 ? 40 : 30;
        if (remainingQuantity >= 8) discount = Math.min(60, discount + 5);
        String normalizedCategory = category.toLowerCase(Locale.ROOT);
        if (List.of("boulangerie", "pâtisserie", "patisserie", "fruits", "légumes", "legumes", "produits laitiers")
                .stream().anyMatch(normalizedCategory::contains)) {
            discount = Math.min(60, discount + 5);
        }
        int minDiscount = Math.max(20, discount - 10);
        int maxDiscount = Math.min(60, discount + 10);
        BigDecimal suggested = originalPrice.multiply(BigDecimal.valueOf(100 - discount))
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        return new BasketController.PriceSuggestion(minDiscount, maxDiscount, suggested);
    }
}

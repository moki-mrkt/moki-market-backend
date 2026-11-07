package ua.moki.modules.marketplaces.services;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ua.moki.modules.marketplaces.dtos.ExternalOrderItemDTO;
import ua.moki.modules.products.domains.Product;
import ua.moki.modules.products.repositories.ProductRepository;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Зіставляє товар із маркетплейсу з товаром Moki.
 * <p>
 * У YML-експорті (AbstractYmlExporter) offer id формується як {@code productId} або
 * {@code productId-weight} (для вагових товарів), а артикул як {@code offerId-ART}.
 * Тому з external_id / sku можна однозначно відновити productId та вагу.
 * Якщо за ID/SKU товар не знайдено, виконується пошук за назвою товару (UA/RU).
 */
@Component
@RequiredArgsConstructor
public class MarketplaceProductMatcher {

    private static final Pattern OFFER_ID_PATTERN = Pattern.compile("^(\\d+)(?:-(\\d+))?(?:-ART)?$", Pattern.CASE_INSENSITIVE);

    private final ProductRepository productRepository;

    public record MatchResult(Product product, Integer weight) {
    }

    public Optional<MatchResult> match(ExternalOrderItemDTO item) {
        for (String candidate : new String[]{item.externalId(), item.sku()}) {
            Optional<MatchResult> result = tryParse(candidate);
            if (result.isPresent()) {
                return result;
            }
        }
        if (item.name() != null && !item.name().isBlank()) {
            String trimmedName = item.name().trim();
            Optional<Product> byName = productRepository
                    .findFirstByNameIgnoreCaseOrNameRuIgnoreCase(trimmedName, trimmedName);
            if (byName.isPresent()) {
                return Optional.of(new MatchResult(byName.get(), null));
            }
        }
        return Optional.empty();
    }

    private Optional<MatchResult> tryParse(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        Matcher m = OFFER_ID_PATTERN.matcher(raw.trim());
        if (!m.matches()) {
            return Optional.empty();
        }
        long productId;
        try {
            productId = Long.parseLong(m.group(1));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
        Integer weight = m.group(2) != null ? Integer.valueOf(m.group(2)) : null;
        return productRepository.findById(productId).map(p -> new MatchResult(p, weight));
    }
}

package ua.moki.modules.analytics.services;

import org.springframework.stereotype.Component;
import ua.moki.modules.orders.domains.Order;
import ua.moki.modules.orders.utils.enums.MarketplaceType;

import java.math.BigDecimal;
import java.math.RoundingMode;

@Component
public class MarketplaceFeeCalculator {

    private static final BigDecimal PROM_RATE = new BigDecimal("0.072");
    private static final BigDecimal PROM_FIXED_HIGH = new BigDecimal("30.00");
    private static final BigDecimal PROM_FIXED_LOW = new BigDecimal("10.00");
    private static final BigDecimal PROM_THRESHOLD = new BigDecimal("700.00");

    private static final BigDecimal ROZETKA_RATE = new BigDecimal("0.16");
    private static final BigDecimal ROZETKA_FIXED = new BigDecimal("12.00");

    private static final BigDecimal KASTA_RATE = new BigDecimal("0.16");
    private static final BigDecimal KASTA_FIXED = new BigDecimal("19.00");

    public BigDecimal calculateCommission(Order order) {
        if (order == null || order.getMarketplaceType() == null) {
            return BigDecimal.ZERO;
        }
        return calculateCommission(order.getMarketplaceType(), order.getTotalAmount());
    }

    public BigDecimal calculateCommission(MarketplaceType type, BigDecimal totalAmount) {
        if (type == null || totalAmount == null || totalAmount.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }

        return switch (type) {
            case PROM -> {
                BigDecimal percentFee = totalAmount.multiply(PROM_RATE).setScale(2, RoundingMode.HALF_UP);
                BigDecimal fixedFee = totalAmount.compareTo(PROM_THRESHOLD) >= 0 ? PROM_FIXED_HIGH : PROM_FIXED_LOW;
                yield percentFee.add(fixedFee);
            }
            case ROZETKA -> {
                BigDecimal percentFee = totalAmount.multiply(ROZETKA_RATE).setScale(2, RoundingMode.HALF_UP);
                yield percentFee.add(ROZETKA_FIXED);
            }
            case KASTA -> {
                BigDecimal percentFee = totalAmount.multiply(KASTA_RATE).setScale(2, RoundingMode.HALF_UP);
                yield percentFee.add(KASTA_FIXED);
            }
            case SITE -> BigDecimal.ZERO;
        };
    }
}

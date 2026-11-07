package ua.moki.modules.analytics.dtos;

import ua.moki.modules.orders.utils.enums.MarketplaceType;

import java.math.BigDecimal;
import java.util.Map;

public record ProductSalesStatDTO(
        Long productId,
        String productName,
        String externalSku,
        Long totalQuantitySold,
        BigDecimal totalRevenue,
        BigDecimal totalProfit,
        Map<MarketplaceType, Long> quantityByMarketplace,
        Map<MarketplaceType, BigDecimal> revenueByMarketplace
) {
}

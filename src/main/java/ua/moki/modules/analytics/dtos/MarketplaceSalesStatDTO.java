package ua.moki.modules.analytics.dtos;

import ua.moki.modules.orders.utils.enums.MarketplaceType;

import java.math.BigDecimal;

public record MarketplaceSalesStatDTO(
        MarketplaceType marketplaceType,
        String marketplaceName,
        long totalOrders,
        long completedOrders,
        long totalItemsSold,
        BigDecimal totalRevenue,
        BigDecimal totalPurchaseCost,
        BigDecimal totalCommission,
        BigDecimal netProfit,
        double revenueSharePercent
) {
}

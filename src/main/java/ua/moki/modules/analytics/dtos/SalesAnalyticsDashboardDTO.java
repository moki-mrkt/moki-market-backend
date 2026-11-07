package ua.moki.modules.analytics.dtos;

import java.math.BigDecimal;
import java.util.List;

public record SalesAnalyticsDashboardDTO(
        long totalOrders,
        long completedOrders,
        long totalItemsSold,
        BigDecimal totalRevenue,
        BigDecimal totalPurchaseCost,
        BigDecimal totalCommissions,
        BigDecimal totalNetProfit,
        BigDecimal averageOrderValue,
        List<MarketplaceSalesStatDTO> marketplaceStats,
        List<ProductSalesStatDTO> topProducts,
        List<DailySalesStatDTO> dailyStats
) {
}

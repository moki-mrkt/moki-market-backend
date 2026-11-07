package ua.moki.modules.analytics.dtos;

import java.math.BigDecimal;
import java.util.List;

public record MonthlyFinancialReportDTO(
        int year,
        int month,
        String periodName,
        long totalOrders,
        long completedOrders,
        long canceledOrders,
        long totalItemsSold,
        BigDecimal totalRevenue,
        BigDecimal totalPurchaseCost,
        BigDecimal totalCommissions,
        BigDecimal netProfit,
        BigDecimal averageOrderValue,
        List<MarketplaceSalesStatDTO> marketplaceBreakdown,
        List<ProductSalesStatDTO> productSales
) {
}

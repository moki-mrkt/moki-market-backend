package ua.moki.modules.analytics.dtos;

import java.math.BigDecimal;
import java.time.LocalDate;

public record DailySalesStatDTO(
        LocalDate date,
        long ordersCount,
        BigDecimal totalRevenue,
        BigDecimal netProfit
) {
}

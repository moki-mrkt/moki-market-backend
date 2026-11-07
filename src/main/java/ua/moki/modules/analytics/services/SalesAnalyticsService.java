package ua.moki.modules.analytics.services;

import ua.moki.modules.analytics.dtos.MonthlyFinancialReportDTO;
import ua.moki.modules.analytics.dtos.SalesAnalyticsDashboardDTO;
import ua.moki.modules.orders.utils.enums.MarketplaceType;

public interface SalesAnalyticsService {

    SalesAnalyticsDashboardDTO getDashboard(int days, MarketplaceType marketplaceType);

    MonthlyFinancialReportDTO getMonthlyReport(int year, int month);

    byte[] exportMonthlyReportToExcel(int year, int month);
}

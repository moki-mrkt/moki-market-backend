package ua.moki.modules.analytics.controllers;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import ua.moki.modules.analytics.dtos.MonthlyFinancialReportDTO;
import ua.moki.modules.analytics.dtos.SalesAnalyticsDashboardDTO;
import ua.moki.modules.analytics.services.SalesAnalyticsService;
import ua.moki.modules.orders.utils.enums.MarketplaceType;

import java.time.LocalDate;

@RestController
@RequestMapping("/analytics/sales")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
public class SalesAnalyticsController {

    private final SalesAnalyticsService salesAnalyticsService;

    @GetMapping
    public ResponseEntity<SalesAnalyticsDashboardDTO> getDashboard(
            @RequestParam(defaultValue = "30") int days,
            @RequestParam(required = false) MarketplaceType marketplaceType) {
        return ResponseEntity.ok(salesAnalyticsService.getDashboard(days, marketplaceType));
    }

    @GetMapping("/monthly")
    public ResponseEntity<MonthlyFinancialReportDTO> getMonthlyReport(
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Integer month) {
        LocalDate now = LocalDate.now();
        int targetYear = (year != null && year > 2000) ? year : now.getYear();
        int targetMonth = (month != null && month >= 1 && month <= 12) ? month : now.getMonthValue();
        return ResponseEntity.ok(salesAnalyticsService.getMonthlyReport(targetYear, targetMonth));
    }

    @GetMapping("/monthly/export")
    public ResponseEntity<byte[]> exportMonthlyReportToExcel(
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Integer month) {
        LocalDate now = LocalDate.now();
        int targetYear = (year != null && year > 2000) ? year : now.getYear();
        int targetMonth = (month != null && month >= 1 && month <= 12) ? month : now.getMonthValue();

        byte[] excelBytes = salesAnalyticsService.exportMonthlyReportToExcel(targetYear, targetMonth);

        String filename = String.format("moki_sales_report_%04d_%02d.xlsx", targetYear, targetMonth);

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(excelBytes);
    }
}

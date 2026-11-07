package ua.moki.modules.analytics.services;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;
import ua.moki.modules.analytics.dtos.MarketplaceSalesStatDTO;
import ua.moki.modules.analytics.dtos.MonthlyFinancialReportDTO;
import ua.moki.modules.analytics.dtos.ProductSalesStatDTO;
import ua.moki.modules.orders.domains.Order;
import ua.moki.modules.orders.domains.OrderItem;
import ua.moki.modules.orders.utils.enums.MarketplaceType;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Component
public class MonthlyReportExcelExporter {

    public byte[] exportToExcel(MonthlyFinancialReportDTO report, List<Order> completedOrders, MarketplaceFeeCalculator feeCalculator) throws IOException {
        try (Workbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream baos = new ByteArrayOutputStream()) {

            // Styles
            CellStyle headerStyle = createHeaderStyle(workbook);
            CellStyle titleStyle = createTitleStyle(workbook);
            CellStyle currencyStyle = createCurrencyStyle(workbook);
            CellStyle integerStyle = createIntegerStyle(workbook);
            CellStyle boldCurrencyStyle = createBoldCurrencyStyle(workbook);
            CellStyle percentStyle = createPercentStyle(workbook);

            // Sheet 1: Зведений звіт
            createSummarySheet(workbook, report, titleStyle, headerStyle, currencyStyle, boldCurrencyStyle, integerStyle, percentStyle);

            // Sheet 2: Маркетплейси
            createMarketplacesSheet(workbook, report.marketplaceBreakdown(), headerStyle, currencyStyle, boldCurrencyStyle, integerStyle, percentStyle);

            // Sheet 3: Аналітика товарів
            createProductsSheet(workbook, report.productSales(), headerStyle, currencyStyle, boldCurrencyStyle, integerStyle);

            // Sheet 4: Реєстр замовлень
            createOrdersRegistrySheet(workbook, completedOrders, feeCalculator, headerStyle, currencyStyle, boldCurrencyStyle);

            workbook.write(baos);
            return baos.toByteArray();
        }
    }

    private void createSummarySheet(Workbook workbook, MonthlyFinancialReportDTO report,
                                    CellStyle titleStyle, CellStyle headerStyle,
                                    CellStyle currencyStyle, CellStyle boldCurrencyStyle,
                                    CellStyle integerStyle, CellStyle percentStyle) {
        Sheet sheet = workbook.createSheet("Зведений звіт");
        sheet.setDisplayGridlines(true);

        // Title
        Row titleRow = sheet.createRow(1);
        Cell titleCell = titleRow.createCell(1);
        titleCell.setCellValue("ФІНАНСОВИЙ ЗВІТ ПРОДАЖІВ ТА ЧИСТОГО ДОХОДУ — " + report.periodName());
        titleCell.setCellStyle(titleStyle);
        sheet.addMergedRegion(new CellRangeAddress(1, 1, 1, 4));

        int r = 3;
        createStatRow(sheet, r++, "Загальна кількість замовлень", report.totalOrders(), integerStyle);
        createStatRow(sheet, r++, "Виконано замовлень", report.completedOrders(), integerStyle);
        createStatRow(sheet, r++, "Скасовано замовлень", report.canceledOrders(), integerStyle);
        createStatRow(sheet, r++, "Продано одиниць товару (шт)", report.totalItemsSold(), integerStyle);

        r++;
        createStatRow(sheet, r++, "Загальний обіг (виручка)", report.totalRevenue(), currencyStyle);
        createStatRow(sheet, r++, "Собівартість товарів (закупка)", report.totalPurchaseCost(), currencyStyle);
        createStatRow(sheet, r++, "Комісії маркетплейсів (Prom, Rozetka, Kasta)", report.totalCommissions(), currencyStyle);

        r++;
        Row profitRow = sheet.createRow(r++);
        Cell profitLabel = profitRow.createCell(1);
        profitLabel.setCellValue("ЧИСТИЙ ДОХІД (ПРИБУТОК)");
        profitLabel.setCellStyle(boldCurrencyStyle);

        Cell profitVal = profitRow.createCell(2);
        profitVal.setCellValue(report.netProfit() != null ? report.netProfit().doubleValue() : 0.0);
        profitVal.setCellStyle(boldCurrencyStyle);

        createStatRow(sheet, r++, "Середній чек виконаного замовлення", report.averageOrderValue(), currencyStyle);

        sheet.setColumnWidth(1, 35 * 256);
        sheet.setColumnWidth(2, 22 * 256);
    }

    private void createMarketplacesSheet(Workbook workbook, List<MarketplaceSalesStatDTO> stats,
                                         CellStyle headerStyle, CellStyle currencyStyle,
                                         CellStyle boldCurrencyStyle, CellStyle integerStyle, CellStyle percentStyle) {
        Sheet sheet = workbook.createSheet("Маркетплейси");
        sheet.setDisplayGridlines(true);

        Row headerRow = sheet.createRow(0);
        String[] headers = {
                "Маркетплейс", "Всього замовлень", "Виконано", "Продано од. (шт)",
                "Виручка (грн)", "Собівартість (грн)", "Комісія (грн)", "Чистий дохід (грн)", "Частка виручки"
        };
        for (int i = 0; i < headers.length; i++) {
            Cell cell = headerRow.createCell(i);
            cell.setCellValue(headers[i]);
            cell.setCellStyle(headerStyle);
        }

        int rowNum = 1;
        for (MarketplaceSalesStatDTO s : stats) {
            Row row = sheet.createRow(rowNum++);
            row.createCell(0).setCellValue(s.marketplaceName());

            Cell c1 = row.createCell(1);
            c1.setCellValue(s.totalOrders());
            c1.setCellStyle(integerStyle);

            Cell c2 = row.createCell(2);
            c2.setCellValue(s.completedOrders());
            c2.setCellStyle(integerStyle);

            Cell c3 = row.createCell(3);
            c3.setCellValue(s.totalItemsSold());
            c3.setCellStyle(integerStyle);

            Cell c4 = row.createCell(4);
            c4.setCellValue(s.totalRevenue() != null ? s.totalRevenue().doubleValue() : 0.0);
            c4.setCellStyle(currencyStyle);

            Cell c5 = row.createCell(5);
            c5.setCellValue(s.totalPurchaseCost() != null ? s.totalPurchaseCost().doubleValue() : 0.0);
            c5.setCellStyle(currencyStyle);

            Cell c6 = row.createCell(6);
            c6.setCellValue(s.totalCommission() != null ? s.totalCommission().doubleValue() : 0.0);
            c6.setCellStyle(currencyStyle);

            Cell c7 = row.createCell(7);
            c7.setCellValue(s.netProfit() != null ? s.netProfit().doubleValue() : 0.0);
            c7.setCellStyle(boldCurrencyStyle);

            Cell c8 = row.createCell(8);
            c8.setCellValue(s.revenueSharePercent() / 100.0);
            c8.setCellStyle(percentStyle);
        }

        for (int i = 0; i < headers.length; i++) {
            sheet.autoSizeColumn(i);
            sheet.setColumnWidth(i, Math.max(sheet.getColumnWidth(i) + 512, 14 * 256));
        }
    }

    private void createProductsSheet(Workbook workbook, List<ProductSalesStatDTO> products,
                                     CellStyle headerStyle, CellStyle currencyStyle,
                                     CellStyle boldCurrencyStyle, CellStyle integerStyle) {
        Sheet sheet = workbook.createSheet("Продажі за товарами");
        sheet.setDisplayGridlines(true);

        Row headerRow = sheet.createRow(0);
        String[] headers = {
                "ID", "Назва товару", "Артикул / SKU",
                "Продано SITE (шт)", "Продано PROM (шт)", "Продано ROZETKA (шт)", "Продано KASTA (шт)",
                "Всього продано (шт)", "Загальна виручка (грн)", "Чистий дохід (грн)"
        };
        for (int i = 0; i < headers.length; i++) {
            Cell cell = headerRow.createCell(i);
            cell.setCellValue(headers[i]);
            cell.setCellStyle(headerStyle);
        }

        int rowNum = 1;
        for (ProductSalesStatDTO p : products) {
            Row row = sheet.createRow(rowNum++);
            row.createCell(0).setCellValue(p.productId() != null ? String.valueOf(p.productId()) : "—");
            row.createCell(1).setCellValue(p.productName());
            row.createCell(2).setCellValue(p.externalSku() != null ? p.externalSku() : "—");

            Cell cSite = row.createCell(3);
            cSite.setCellValue(p.quantityByMarketplace().getOrDefault(MarketplaceType.SITE, 0L));
            cSite.setCellStyle(integerStyle);

            Cell cProm = row.createCell(4);
            cProm.setCellValue(p.quantityByMarketplace().getOrDefault(MarketplaceType.PROM, 0L));
            cProm.setCellStyle(integerStyle);

            Cell cRozetka = row.createCell(5);
            cRozetka.setCellValue(p.quantityByMarketplace().getOrDefault(MarketplaceType.ROZETKA, 0L));
            cRozetka.setCellStyle(integerStyle);

            Cell cKasta = row.createCell(6);
            cKasta.setCellValue(p.quantityByMarketplace().getOrDefault(MarketplaceType.KASTA, 0L));
            cKasta.setCellStyle(integerStyle);

            Cell cTotal = row.createCell(7);
            cTotal.setCellValue(p.totalQuantitySold() != null ? p.totalQuantitySold() : 0L);
            cTotal.setCellStyle(integerStyle);

            Cell cRev = row.createCell(8);
            cRev.setCellValue(p.totalRevenue() != null ? p.totalRevenue().doubleValue() : 0.0);
            cRev.setCellStyle(currencyStyle);

            Cell cProf = row.createCell(9);
            cProf.setCellValue(p.totalProfit() != null ? p.totalProfit().doubleValue() : 0.0);
            cProf.setCellStyle(boldCurrencyStyle);
        }

        for (int i = 0; i < headers.length; i++) {
            sheet.autoSizeColumn(i);
            sheet.setColumnWidth(i, Math.max(sheet.getColumnWidth(i) + 512, 14 * 256));
        }
    }

    private void createOrdersRegistrySheet(Workbook workbook, List<Order> orders, MarketplaceFeeCalculator feeCalculator,
                                           CellStyle headerStyle, CellStyle currencyStyle, CellStyle boldCurrencyStyle) {
        Sheet sheet = workbook.createSheet("Реєстр замовлень");
        sheet.setDisplayGridlines(true);

        Row headerRow = sheet.createRow(0);
        String[] headers = {
                "№ Замовлення", "Маркетплейс", "ID на маркетплейсі", "Дата створення",
                "Клієнт", "Телефон", "Сума замовлення (грн)", "Собівартість (грн)",
                "Комісія маркетплейсу (грн)", "Чистий дохід (грн)"
        };
        for (int i = 0; i < headers.length; i++) {
            Cell cell = headerRow.createCell(i);
            cell.setCellValue(headers[i]);
            cell.setCellStyle(headerStyle);
        }

        DateTimeFormatter dtf = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
        int rowNum = 1;

        for (Order o : orders) {
            Row row = sheet.createRow(rowNum++);
            row.createCell(0).setCellValue(o.getOrderNumber() != null ? o.getOrderNumber() : "");
            row.createCell(1).setCellValue(o.getMarketplaceType() != null ? o.getMarketplaceType().name() : "SITE");
            row.createCell(2).setCellValue(o.getExternalOrderId() != null ? o.getExternalOrderId() : "—");
            row.createCell(3).setCellValue(o.getCreateAt() != null ? o.getCreateAt().format(dtf) : "—");

            String client = ((o.getFirstName() != null ? o.getFirstName() : "") + " " +
                    (o.getSecondName() != null ? o.getSecondName() : "")).trim();
            row.createCell(4).setCellValue(client.isEmpty() ? "—" : client);
            row.createCell(5).setCellValue(o.getPhoneNumber() != null ? o.getPhoneNumber() : "—");

            BigDecimal revenue = o.getTotalAmount() != null ? o.getTotalAmount() : BigDecimal.ZERO;
            Cell cRev = row.createCell(6);
            cRev.setCellValue(revenue.doubleValue());
            cRev.setCellStyle(currencyStyle);

            BigDecimal purchaseCost = BigDecimal.ZERO;
            if (o.getItems() != null) {
                for (OrderItem item : o.getItems()) {
                    if (item.getPurchasePriceAtPurchase() != null) {
                        purchaseCost = purchaseCost.add(item.getPurchasePriceAtPurchase().multiply(BigDecimal.valueOf(item.getQuantity())));
                    }
                }
            }
            Cell cCost = row.createCell(7);
            cCost.setCellValue(purchaseCost.doubleValue());
            cCost.setCellStyle(currencyStyle);

            BigDecimal commission = feeCalculator.calculateCommission(o);
            Cell cComm = row.createCell(8);
            cComm.setCellValue(commission.doubleValue());
            cComm.setCellStyle(currencyStyle);

            BigDecimal net = revenue.subtract(purchaseCost).subtract(commission);
            Cell cNet = row.createCell(9);
            cNet.setCellValue(net.doubleValue());
            cNet.setCellStyle(boldCurrencyStyle);
        }

        for (int i = 0; i < headers.length; i++) {
            sheet.autoSizeColumn(i);
            sheet.setColumnWidth(i, Math.max(sheet.getColumnWidth(i) + 512, 14 * 256));
        }
    }

    private void createStatRow(Sheet sheet, int r, String label, Object val, CellStyle valueStyle) {
        Row row = sheet.createRow(r);
        Cell lCell = row.createCell(1);
        lCell.setCellValue(label);

        Cell vCell = row.createCell(2);
        if (val instanceof Number n) {
            vCell.setCellValue(n.doubleValue());
        } else if (val != null) {
            vCell.setCellValue(val.toString());
        }
        if (valueStyle != null) {
            vCell.setCellStyle(valueStyle);
        }
    }

    private CellStyle createHeaderStyle(Workbook workbook) {
        CellStyle style = workbook.createCellStyle();
        Font font = workbook.createFont();
        font.setBold(true);
        font.setColor(IndexedColors.WHITE.getIndex());
        style.setFont(font);
        style.setFillForegroundColor(IndexedColors.GREY_80_PERCENT.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        style.setAlignment(HorizontalAlignment.CENTER);
        return style;
    }

    private CellStyle createTitleStyle(Workbook workbook) {
        CellStyle style = workbook.createCellStyle();
        Font font = workbook.createFont();
        font.setBold(true);
        font.setFontHeightInPoints((short) 14);
        style.setFont(font);
        return style;
    }

    private CellStyle createCurrencyStyle(Workbook workbook) {
        CellStyle style = workbook.createCellStyle();
        DataFormat format = workbook.createDataFormat();
        style.setDataFormat(format.getFormat("#,##0.00 ₴"));
        return style;
    }

    private CellStyle createBoldCurrencyStyle(Workbook workbook) {
        CellStyle style = workbook.createCellStyle();
        DataFormat format = workbook.createDataFormat();
        style.setDataFormat(format.getFormat("#,##0.00 ₴"));
        Font font = workbook.createFont();
        font.setBold(true);
        style.setFont(font);
        return style;
    }

    private CellStyle createIntegerStyle(Workbook workbook) {
        CellStyle style = workbook.createCellStyle();
        DataFormat format = workbook.createDataFormat();
        style.setDataFormat(format.getFormat("#,##0"));
        return style;
    }

    private CellStyle createPercentStyle(Workbook workbook) {
        CellStyle style = workbook.createCellStyle();
        DataFormat format = workbook.createDataFormat();
        style.setDataFormat(format.getFormat("0.0%"));
        return style;
    }
}

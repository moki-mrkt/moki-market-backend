package ua.moki.modules.analytics.services.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.moki.modules.analytics.dtos.*;
import ua.moki.modules.analytics.services.MarketplaceFeeCalculator;
import ua.moki.modules.analytics.services.MonthlyReportExcelExporter;
import ua.moki.modules.analytics.services.SalesAnalyticsService;
import ua.moki.modules.orders.domains.Order;
import ua.moki.modules.orders.domains.OrderItem;
import ua.moki.modules.orders.repositories.OrderRepository;
import ua.moki.modules.orders.utils.enums.MarketplaceType;
import ua.moki.modules.orders.utils.enums.OrderStatus;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class SalesAnalyticsServiceImpl implements SalesAnalyticsService {

    private final OrderRepository orderRepository;
    private final MarketplaceFeeCalculator feeCalculator;
    private final MonthlyReportExcelExporter excelExporter;
    private final Clock clock;

    private static final List<MarketplaceType> ALL_MARKETPLACES = List.of(
            MarketplaceType.SITE,
            MarketplaceType.PROM,
            MarketplaceType.ROZETKA,
            MarketplaceType.KASTA
    );

    @Override
    @Transactional(readOnly = true)
    public SalesAnalyticsDashboardDTO getDashboard(int days, MarketplaceType filterMarketplace) {
        int effectiveDays = days > 0 ? days : 30;
        OffsetDateTime fromDate = OffsetDateTime.now(clock).minusDays(effectiveDays);

        Specification<Order> spec = (root, query, cb) -> {
            List<jakarta.persistence.criteria.Predicate> preds = new ArrayList<>();
            preds.add(cb.greaterThanOrEqualTo(root.get("createAt"), fromDate));
            if (filterMarketplace != null) {
                preds.add(cb.equal(root.get("marketplaceType"), filterMarketplace));
            }
            return cb.and(preds.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };

        List<Order> orders = orderRepository.findAll(spec);
        List<Order> completedOrders = orders.stream()
                .filter(o -> o.getOrderStatus() == OrderStatus.DONE)
                .toList();

        long totalOrders = orders.size();
        long completedOrdersCount = completedOrders.size();

        BigDecimal totalRevenue = BigDecimal.ZERO;
        BigDecimal totalPurchaseCost = BigDecimal.ZERO;
        BigDecimal totalCommissions = BigDecimal.ZERO;
        long totalItemsSold = 0;

        for (Order o : completedOrders) {
            BigDecimal orderRev = o.getTotalAmount() != null ? o.getTotalAmount() : BigDecimal.ZERO;
            totalRevenue = totalRevenue.add(orderRev);

            BigDecimal orderCommission = feeCalculator.calculateCommission(o);
            totalCommissions = totalCommissions.add(orderCommission);

            if (o.getItems() != null) {
                for (OrderItem item : o.getItems()) {
                    totalItemsSold += item.getQuantity();
                    if (item.getPurchasePriceAtPurchase() != null) {
                        BigDecimal itemCost = item.getPurchasePriceAtPurchase().multiply(BigDecimal.valueOf(item.getQuantity()));
                        totalPurchaseCost = totalPurchaseCost.add(itemCost);
                    }
                }
            }
        }

        BigDecimal totalNetProfit = totalRevenue.subtract(totalPurchaseCost).subtract(totalCommissions);
        BigDecimal averageOrderValue = completedOrdersCount > 0
                ? totalRevenue.divide(BigDecimal.valueOf(completedOrdersCount), 2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;

        List<MarketplaceSalesStatDTO> marketplaceStats = calculateMarketplaceStats(orders, totalRevenue);
        List<ProductSalesStatDTO> topProducts = calculateProductSales(completedOrders);
        List<DailySalesStatDTO> dailyStats = calculateDailyStats(completedOrders, fromDate.toLocalDate(), LocalDate.now(clock));

        return new SalesAnalyticsDashboardDTO(
                totalOrders,
                completedOrdersCount,
                totalItemsSold,
                totalRevenue,
                totalPurchaseCost,
                totalCommissions,
                totalNetProfit,
                averageOrderValue,
                marketplaceStats,
                topProducts,
                dailyStats
        );
    }

    @Override
    @Transactional(readOnly = true)
    public MonthlyFinancialReportDTO getMonthlyReport(int year, int month) {
        YearMonth yearMonth = YearMonth.of(year, month);
        ZoneId zone = ZoneId.of("Europe/Kyiv");
        OffsetDateTime startOfMonth = yearMonth.atDay(1).atStartOfDay(zone).toOffsetDateTime();
        OffsetDateTime endOfMonth = yearMonth.atEndOfMonth().atTime(23, 59, 59, 999_999_999).atZone(zone).toOffsetDateTime();

        Specification<Order> spec = (root, query, cb) -> cb.between(root.get("createAt"), startOfMonth, endOfMonth);
        List<Order> orders = orderRepository.findAll(spec);

        List<Order> completedOrders = orders.stream()
                .filter(o -> o.getOrderStatus() == OrderStatus.DONE)
                .toList();

        long canceledOrders = orders.stream()
                .filter(o -> o.getOrderStatus() == OrderStatus.CANCELED)
                .count();

        BigDecimal totalRevenue = BigDecimal.ZERO;
        BigDecimal totalPurchaseCost = BigDecimal.ZERO;
        BigDecimal totalCommissions = BigDecimal.ZERO;
        long totalItemsSold = 0;

        for (Order o : completedOrders) {
            BigDecimal orderRev = o.getTotalAmount() != null ? o.getTotalAmount() : BigDecimal.ZERO;
            totalRevenue = totalRevenue.add(orderRev);

            BigDecimal comm = feeCalculator.calculateCommission(o);
            totalCommissions = totalCommissions.add(comm);

            if (o.getItems() != null) {
                for (OrderItem item : o.getItems()) {
                    totalItemsSold += item.getQuantity();
                    if (item.getPurchasePriceAtPurchase() != null) {
                        totalPurchaseCost = totalPurchaseCost.add(
                                item.getPurchasePriceAtPurchase().multiply(BigDecimal.valueOf(item.getQuantity()))
                        );
                    }
                }
            }
        }

        BigDecimal netProfit = totalRevenue.subtract(totalPurchaseCost).subtract(totalCommissions);
        BigDecimal averageOrderValue = !completedOrders.isEmpty()
                ? totalRevenue.divide(BigDecimal.valueOf(completedOrders.size()), 2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;

        String periodName = yearMonth.format(DateTimeFormatter.ofPattern("LLLL yyyy", Locale.forLanguageTag("uk-UA")));
        periodName = Character.toUpperCase(periodName.charAt(0)) + periodName.substring(1);

        List<MarketplaceSalesStatDTO> marketplaceBreakdown = calculateMarketplaceStats(orders, totalRevenue);
        List<ProductSalesStatDTO> productSales = calculateProductSales(completedOrders);

        return new MonthlyFinancialReportDTO(
                year,
                month,
                periodName,
                orders.size(),
                completedOrders.size(),
                canceledOrders,
                totalItemsSold,
                totalRevenue,
                totalPurchaseCost,
                totalCommissions,
                netProfit,
                averageOrderValue,
                marketplaceBreakdown,
                productSales
        );
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] exportMonthlyReportToExcel(int year, int month) {
        MonthlyFinancialReportDTO report = getMonthlyReport(year, month);

        YearMonth yearMonth = YearMonth.of(year, month);
        ZoneId zone = ZoneId.of("Europe/Kyiv");
        OffsetDateTime startOfMonth = yearMonth.atDay(1).atStartOfDay(zone).toOffsetDateTime();
        OffsetDateTime endOfMonth = yearMonth.atEndOfMonth().atTime(23, 59, 59, 999_999_999).atZone(zone).toOffsetDateTime();

        Specification<Order> spec = (root, query, cb) -> cb.and(
                cb.equal(root.get("orderStatus"), OrderStatus.DONE),
                cb.between(root.get("createAt"), startOfMonth, endOfMonth)
        );
        List<Order> completedOrders = orderRepository.findAll(spec);

        try {
            return excelExporter.exportToExcel(report, completedOrders, feeCalculator);
        } catch (IOException e) {
            log.error("Помилка генерації Excel-звіту", e);
            throw new RuntimeException("Не вдалося сформувати Excel-файл звіту", e);
        }
    }

    private List<MarketplaceSalesStatDTO> calculateMarketplaceStats(List<Order> orders, BigDecimal totalOverallRevenue) {
        Map<MarketplaceType, List<Order>> byType = orders.stream()
                .collect(Collectors.groupingBy(o -> o.getMarketplaceType() != null ? o.getMarketplaceType() : MarketplaceType.SITE));

        List<MarketplaceSalesStatDTO> result = new ArrayList<>();

        for (MarketplaceType type : ALL_MARKETPLACES) {
            List<Order> mpOrders = byType.getOrDefault(type, List.of());
            List<Order> completed = mpOrders.stream().filter(o -> o.getOrderStatus() == OrderStatus.DONE).toList();

            long totalOrders = mpOrders.size();
            long completedOrders = completed.size();
            long totalItemsSold = 0;
            BigDecimal revenue = BigDecimal.ZERO;
            BigDecimal purchaseCost = BigDecimal.ZERO;
            BigDecimal commission = BigDecimal.ZERO;

            for (Order o : completed) {
                BigDecimal orderRev = o.getTotalAmount() != null ? o.getTotalAmount() : BigDecimal.ZERO;
                revenue = revenue.add(orderRev);
                commission = commission.add(feeCalculator.calculateCommission(o));

                if (o.getItems() != null) {
                    for (OrderItem item : o.getItems()) {
                        totalItemsSold += item.getQuantity();
                        if (item.getPurchasePriceAtPurchase() != null) {
                            purchaseCost = purchaseCost.add(
                                    item.getPurchasePriceAtPurchase().multiply(BigDecimal.valueOf(item.getQuantity()))
                            );
                        }
                    }
                }
            }

            BigDecimal netProfit = revenue.subtract(purchaseCost).subtract(commission);
            double share = (totalOverallRevenue.compareTo(BigDecimal.ZERO) > 0)
                    ? revenue.multiply(BigDecimal.valueOf(100)).divide(totalOverallRevenue, 2, RoundingMode.HALF_UP).doubleValue()
                    : 0.0;

            result.add(new MarketplaceSalesStatDTO(
                    type,
                    formatMarketplaceName(type),
                    totalOrders,
                    completedOrders,
                    totalItemsSold,
                    revenue,
                    purchaseCost,
                    commission,
                    netProfit,
                    share
            ));
        }

        return result;
    }

    private List<ProductSalesStatDTO> calculateProductSales(List<Order> completedOrders) {
        // Group by product key: productId або externalItemName
        Map<String, ProductSalesAccumulator> productMap = new LinkedHashMap<>();

        for (Order o : completedOrders) {
            MarketplaceType mp = o.getMarketplaceType() != null ? o.getMarketplaceType() : MarketplaceType.SITE;
            if (o.getItems() == null) continue;

            for (OrderItem item : o.getItems()) {
                String key = item.getProduct() != null ? "ID_" + item.getProduct().getId() : "NAME_" + item.getExternalItemName();

                ProductSalesAccumulator acc = productMap.computeIfAbsent(key, k -> new ProductSalesAccumulator(
                        item.getProduct() != null ? item.getProduct().getId() : null,
                        item.getProduct() != null ? item.getProduct().getName() : item.getExternalItemName(),
                        item.getExternalSku()
                ));

                BigDecimal itemPrice = item.getFinalPricePerUnit() != null ? item.getFinalPricePerUnit() : BigDecimal.ZERO;
                BigDecimal lineRevenue = itemPrice.multiply(BigDecimal.valueOf(item.getQuantity()));

                BigDecimal linePurchase = BigDecimal.ZERO;
                if (item.getPurchasePriceAtPurchase() != null) {
                    linePurchase = item.getPurchasePriceAtPurchase().multiply(BigDecimal.valueOf(item.getQuantity()));
                }

                acc.add(mp, item.getQuantity(), lineRevenue, lineRevenue.subtract(linePurchase));
            }
        }

        return productMap.values().stream()
                .map(ProductSalesAccumulator::toDTO)
                .sorted((a, b) -> b.totalQuantitySold().compareTo(a.totalQuantitySold()))
                .toList();
    }

    private List<DailySalesStatDTO> calculateDailyStats(List<Order> completedOrders, LocalDate start, LocalDate end) {
        Map<LocalDate, List<Order>> byDate = completedOrders.stream()
                .filter(o -> o.getCreateAt() != null)
                .collect(Collectors.groupingBy(o -> o.getCreateAt().toLocalDate()));

        List<DailySalesStatDTO> result = new ArrayList<>();
        LocalDate curr = start;

        while (!curr.isAfter(end)) {
            List<Order> dayOrders = byDate.getOrDefault(curr, List.of());
            long count = dayOrders.size();
            BigDecimal rev = BigDecimal.ZERO;
            BigDecimal cost = BigDecimal.ZERO;
            BigDecimal comm = BigDecimal.ZERO;

            for (Order o : dayOrders) {
                BigDecimal r = o.getTotalAmount() != null ? o.getTotalAmount() : BigDecimal.ZERO;
                rev = rev.add(r);
                comm = comm.add(feeCalculator.calculateCommission(o));
                if (o.getItems() != null) {
                    for (OrderItem item : o.getItems()) {
                        if (item.getPurchasePriceAtPurchase() != null) {
                            cost = cost.add(item.getPurchasePriceAtPurchase().multiply(BigDecimal.valueOf(item.getQuantity())));
                        }
                    }
                }
            }

            result.add(new DailySalesStatDTO(curr, count, rev, rev.subtract(cost).subtract(comm)));
            curr = curr.plusDays(1);
        }

        return result;
    }

    private String formatMarketplaceName(MarketplaceType type) {
        return switch (type) {
            case SITE -> "Сайт Moki";
            case PROM -> "Prom.ua";
            case ROZETKA -> "Rozetka";
            case KASTA -> "Kasta";
        };
    }

    private static class ProductSalesAccumulator {
        final Long productId;
        final String name;
        final String sku;
        long totalQuantity = 0;
        BigDecimal totalRevenue = BigDecimal.ZERO;
        BigDecimal totalProfit = BigDecimal.ZERO;
        final Map<MarketplaceType, Long> qtyByMp = new EnumMap<>(MarketplaceType.class);
        final Map<MarketplaceType, BigDecimal> revByMp = new EnumMap<>(MarketplaceType.class);

        ProductSalesAccumulator(Long productId, String name, String sku) {
            this.productId = productId;
            this.name = name != null ? name : "Товар без назви";
            this.sku = sku;
        }

        void add(MarketplaceType mp, int qty, BigDecimal rev, BigDecimal profit) {
            totalQuantity += qty;
            totalRevenue = totalRevenue.add(rev);
            totalProfit = totalProfit.add(profit);

            qtyByMp.put(mp, qtyByMp.getOrDefault(mp, 0L) + qty);
            revByMp.put(mp, revByMp.getOrDefault(mp, BigDecimal.ZERO).add(rev));
        }

        ProductSalesStatDTO toDTO() {
            return new ProductSalesStatDTO(productId, name, sku, totalQuantity, totalRevenue, totalProfit, qtyByMp, revByMp);
        }
    }
}

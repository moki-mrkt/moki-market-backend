package ua.moki.modules.marketplaces.clients;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;
import ua.moki.modules.marketplaces.dtos.ExternalOrderDTO;
import ua.moki.modules.marketplaces.dtos.ExternalOrderItemDTO;
import ua.moki.modules.orders.utils.enums.DeliveryType;
import ua.moki.modules.orders.utils.enums.MarketplaceType;
import ua.moki.modules.orders.utils.enums.OrderStatus;
import ua.moki.modules.orders.utils.enums.PaymentStatus;
import ua.moki.modules.orders.utils.enums.PaymentType;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class PromMarketplaceClient implements MarketplaceClient {

    private static final DateTimeFormatter PROM_DATE_PARAM_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");
    static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final RestTemplate restTemplate;

    @Value("${marketplaces.prom.api-url:https://my.prom.ua/api/v1}")
    private String apiUrl;

    @Value("${marketplaces.prom.token:}")
    private String apiToken;

    @Override
    public MarketplaceType getMarketplaceType() {
        return MarketplaceType.PROM;
    }

    @Override
    public boolean isConfigured() {
        return apiToken != null && !apiToken.isBlank();
    }

    @Override
    public FetchOrdersResult fetchOrders(OffsetDateTime fromDate, String cursor) {
        if (!isConfigured()) {
            log.debug("Prom API token is not configured, skipping fetch.");
            return new FetchOrdersResult(List.of(), cursor);
        }

        List<ExternalOrderDTO> allOrders = new ArrayList<>();
        Long lastId = null;
        int pageSize = 50;
        int maxPages = 10;

        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(apiToken.trim());
        headers.setAccept(List.of(MediaType.APPLICATION_JSON));
        HttpEntity<Void> requestEntity = new HttpEntity<>(headers);

        for (int page = 0; page < maxPages; page++) {
            UriComponentsBuilder builder = UriComponentsBuilder
                    .fromUriString(apiUrl + "/orders/list")
                    .queryParam("limit", pageSize);

            if (fromDate != null) {
                String dateFromStr = fromDate
                        .withOffsetSameInstant(ZoneOffset.UTC)
                        .truncatedTo(ChronoUnit.SECONDS)
                        .toLocalDateTime()
                        .format(PROM_DATE_PARAM_FORMATTER);
                builder.queryParam("date_from", dateFromStr);
            }
            if (lastId != null) {
                builder.queryParam("last_id", lastId);
            }

            ResponseEntity<String> response;
            try {
                response = restTemplate.exchange(
                        builder.toUriString(),
                        HttpMethod.GET,
                        requestEntity,
                        String.class
                );
            } catch (Exception e) {
                log.error("Failed to fetch orders from Prom API (page={}, lastId={}): {}", page, lastId, e.getMessage());
                break;
            }

            JsonNode body = parseJson(response.getBody());
            if (body == null || !body.has("orders") || !body.get("orders").isArray()) {
                break;
            }

            JsonNode ordersNode = body.get("orders");
            if (ordersNode.isEmpty()) {
                break;
            }

            Long minIdInBatch = null;
            for (JsonNode orderNode : ordersNode) {
                ExternalOrderDTO dto = mapPromOrder(orderNode);
                if (dto != null) {
                    allOrders.add(dto);
                    try {
                        long idVal = Long.parseLong(dto.externalOrderId());
                        if (minIdInBatch == null || idVal < minIdInBatch) {
                            minIdInBatch = idVal;
                        }
                    } catch (NumberFormatException ignored) {
                    }
                }
            }

            if (ordersNode.size() < pageSize || minIdInBatch == null) {
                break;
            }
            lastId = minIdInBatch;
        }

        return new FetchOrdersResult(allOrders, cursor);
    }

    ExternalOrderDTO mapPromOrder(JsonNode node) {
        String id = getText(node, "id");
        if (id == null || id.isBlank()) {
            return null;
        }

        JsonNode deliveryProviderData = node.get("delivery_provider_data");
        JsonNode recipientAddress = (deliveryProviderData != null && !deliveryProviderData.isNull())
                ? deliveryProviderData.get("recipient_address")
                : null;

        String statusRaw = getText(node, "status");
        String unifiedDeliveryStatus = getText(deliveryProviderData, "unified_status");
        boolean hasCancellation = node.hasNonNull("cancellation");
        OrderStatus orderStatus = mapStatus(statusRaw, unifiedDeliveryStatus, hasCancellation);

        String dateCreatedStr = getText(node, "date_created");
        OffsetDateTime createdAt = parseDateTime(dateCreatedStr);

        String firstName = firstNonBlank(
                getText(node, "client_first_name"),
                getNestedText(node, "client", "first_name"),
                getNestedText(node, "delivery_recipient", "first_name"),
                "Клієнт Prom"
        );
        String secondName = firstNonBlank(
                getText(node, "client_last_name"),
                getNestedText(node, "client", "last_name"),
                getNestedText(node, "delivery_recipient", "last_name"),
                ""
        );
        String phone = firstNonBlank(
                getText(node, "phone"),
                getNestedText(node, "client", "phone"),
                getNestedText(node, "delivery_recipient", "phone"),
                "—"
        );
        String email = firstNonBlank(
                getText(node, "email"),
                getNestedText(node, "client", "email"),
                getNestedText(node, "delivery_recipient", "email"),
                null
        );

        String deliveryOptionName = firstNonBlank(
                getNestedText(node, "delivery_option", "name"),
                getText(deliveryProviderData, "provider"),
                ""
        );
        String deliveryProviderType = getText(deliveryProviderData, "type");
        DeliveryType deliveryType = mapDeliveryType(deliveryOptionName, getText(deliveryProviderData, "provider"), deliveryProviderType);

        String rawDeliveryAddress = getText(node, "delivery_address");
        String city = firstNonBlank(
                getText(recipientAddress, "city_name"),
                getText(deliveryProviderData, "city_name"),
                extractCityFromDeliveryAddress(rawDeliveryAddress)
        );
        String declarationNumber = getText(deliveryProviderData, "declaration_number");
        String department = buildDepartment(
                rawDeliveryAddress,
                city,
                declarationNumber,
                firstNonBlank(getText(recipientAddress, "warehouse_id"), getText(deliveryProviderData, "recipient_warehouse_id"))
        );

        String street = getText(recipientAddress, "street_name");
        String houseNumber = getText(recipientAddress, "building_number");
        String apartment = getText(recipientAddress, "apartment_number");

        JsonNode paymentData = node.get("payment_data");
        String paymentOptionName = firstNonBlank(
                getNestedText(node, "payment_option", "name"),
                getText(paymentData, "type"),
                ""
        );
        PaymentType paymentType = mapPaymentType(paymentOptionName, getText(paymentData, "type"));
        PaymentStatus paymentStatus = mapPaymentStatus(paymentData, orderStatus);

        List<ExternalOrderItemDTO> items = new ArrayList<>();
        JsonNode productsNode = node.get("products");
        if (productsNode != null && productsNode.isArray()) {
            for (JsonNode prodNode : productsNode) {
                String externalId = getText(prodNode, "external_id");
                String sku = getText(prodNode, "sku");
                String name = firstNonBlank(
                        getNestedText(prodNode, "name_multilang", "uk"),
                        getText(prodNode, "name"),
                        getNestedText(prodNode, "name_multilang", "ru"),
                        "Товар Prom"
                );
                int quantity = parseQuantity(prodNode.get("quantity"));
                BigDecimal price = parsePrice(prodNode.get("price"));
                BigDecimal basePrice = parsePrice(prodNode.get("base_price"));
                if (basePrice.compareTo(BigDecimal.ZERO) <= 0) {
                    basePrice = price;
                }

                items.add(new ExternalOrderItemDTO(externalId, sku, name, quantity, price, basePrice));
            }
        }

        BigDecimal totalAmount = parsePrice(firstNonBlank(
                getText(node, "price_with_special_offer"),
                getText(node, "full_price"),
                getText(node, "price")
        ));
        if (totalAmount.compareTo(BigDecimal.ZERO) == 0 && !items.isEmpty()) {
            totalAmount = items.stream()
                    .map(i -> i.pricePerUnit().multiply(BigDecimal.valueOf(i.quantity())))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        return new ExternalOrderDTO(
                MarketplaceType.PROM,
                id,
                "PROM-" + id,
                createdAt,
                orderStatus,
                paymentType,
                paymentStatus,
                deliveryType,
                firstName,
                secondName,
                phone,
                email,
                city,
                null,
                department,
                street,
                houseNumber,
                apartment,
                totalAmount,
                items
        );
    }

    static OrderStatus mapStatus(String status, String unifiedDeliveryStatus, boolean hasCancellation) {
        if (hasCancellation) {
            return OrderStatus.CANCELED;
        }
        if (status != null) {
            switch (status.toLowerCase()) {
                case "delivered", "completed", "done" -> {
                    return OrderStatus.DONE;
                }
                case "canceled", "cancelled", "declined", "returned" -> {
                    return OrderStatus.CANCELED;
                }
                default -> {
                }
            }
        }
        if (unifiedDeliveryStatus != null && !unifiedDeliveryStatus.isBlank()) {
            switch (unifiedDeliveryStatus.toLowerCase()) {
                case "delivered" -> {
                    return OrderStatus.DONE;
                }
                case "returned", "returning", "refused", "canceled", "cancelled" -> {
                    return OrderStatus.CANCELED;
                }
                case "on_the_way", "shipped", "in_warehouse", "arrived", "at_warehouse", "in_city" -> {
                    return OrderStatus.SHIPPED;
                }
                default -> {
                }
            }
        }
        if (status == null) {
            return OrderStatus.NEW;
        }
        return switch (status.toLowerCase()) {
            case "pending", "new", "draft" -> OrderStatus.NEW;
            case "received", "accepted", "paid", "in_progress", "custom" -> OrderStatus.CONFIRMED;
            case "sent", "shipped", "delivery" -> OrderStatus.SHIPPED;
            default -> OrderStatus.CONFIRMED;
        };
    }

    static DeliveryType mapDeliveryType(String optionName, String provider, String providerType) {
        String combined = ((optionName != null ? optionName : "") + " " + (provider != null ? provider : "")).toLowerCase();
        if (combined.contains("укрпошта") || combined.contains("укрпочта") || combined.contains("ukrposhta") || combined.contains("ukr_poshta")) {
            return DeliveryType.UKR_POSHTA;
        }
        if (combined.contains("rozetka") || combined.contains("розетка")) {
            return DeliveryType.ROZETKA_DELIVERY;
        }
        if (combined.contains("meest") || combined.contains("міст")) {
            return DeliveryType.MEEST;
        }
        if (combined.contains("самовивіз") || combined.contains("самовывоз") || combined.contains("pickup")) {
            return DeliveryType.SELF_PICKUP;
        }
        if (combined.contains("кур'єр") || combined.contains("курьер") || combined.contains("courier")
                || "w2d".equalsIgnoreCase(providerType) || "d2d".equalsIgnoreCase(providerType)) {
            return DeliveryType.COURIER;
        }
        return DeliveryType.NOVA_POSHTA;
    }

    static PaymentType mapPaymentType(String optionName, String paymentDataType) {
        String combined = ((optionName != null ? optionName : "") + " " + (paymentDataType != null ? paymentDataType : "")).toLowerCase();
        if (combined.contains("карт") || combined.contains("пром-оплата") || combined.contains("оплата на сайті")
                || combined.contains("рахунок") || combined.contains("онлайн") || combined.contains("card")
                || combined.contains("evopay") || combined.contains("liqpay") || combined.contains("wayforpay")) {
            return PaymentType.CARD;
        }
        return PaymentType.CASH;
    }

    static PaymentStatus mapPaymentStatus(JsonNode paymentData, OrderStatus orderStatus) {
        if (paymentData != null && !paymentData.isNull()) {
            String status = getText(paymentData, "status");
            if (status != null) {
                return switch (status.toLowerCase()) {
                    case "paid", "completed", "success" -> PaymentStatus.SUCCESS;
                    case "refunded", "canceled", "cancelled" -> PaymentStatus.REFUNDED;
                    case "failed", "error" -> PaymentStatus.FAILED;
                    default -> PaymentStatus.PENDING;
                };
            }
        }
        if (orderStatus == OrderStatus.DONE) {
            return PaymentStatus.SUCCESS;
        }
        if (orderStatus == OrderStatus.CANCELED) {
            return PaymentStatus.FAILED;
        }
        return PaymentStatus.PENDING;
    }

    static String extractCityFromDeliveryAddress(String rawDeliveryAddress) {
        if (rawDeliveryAddress == null || rawDeliveryAddress.isBlank()) {
            return null;
        }
        int commaIdx = rawDeliveryAddress.indexOf(',');
        if (commaIdx > 0) {
            return rawDeliveryAddress.substring(0, commaIdx).trim();
        }
        return rawDeliveryAddress.trim();
    }

    static String buildDepartment(String rawDeliveryAddress, String city, String declarationNumber, String fallbackWarehouseId) {
        String branchPart = null;
        if (rawDeliveryAddress != null && !rawDeliveryAddress.isBlank()) {
            String trimmed = rawDeliveryAddress.trim();
            if (city != null && !city.isBlank()) {
                String cityTrimmed = city.trim();
                if (trimmed.equalsIgnoreCase(cityTrimmed)) {
                    branchPart = null;
                } else if (trimmed.regionMatches(true, 0, cityTrimmed, 0, cityTrimmed.length())) {
                    String rest = trimmed.substring(cityTrimmed.length()).replaceFirst("^[\\s,:-]+", "").trim();
                    branchPart = rest.isEmpty() ? null : rest;
                } else {
                    branchPart = trimmed;
                }
            } else {
                branchPart = trimmed;
            }
        }

        if (branchPart != null && declarationNumber != null && !declarationNumber.isBlank()) {
            if (!branchPart.contains(declarationNumber)) {
                return branchPart + " (ТТН: " + declarationNumber + ")";
            }
            return branchPart;
        }
        if (branchPart != null) {
            return branchPart;
        }
        if (declarationNumber != null && !declarationNumber.isBlank()) {
            return "ТТН: " + declarationNumber;
        }
        return fallbackWarehouseId != null ? fallbackWarehouseId : "";
    }

    static BigDecimal parsePrice(JsonNode node) {
        if (node == null || node.isNull()) {
            return BigDecimal.ZERO;
        }
        if (node.isNumber()) {
            return node.decimalValue();
        }
        return parsePrice(node.asText());
    }

    static BigDecimal parsePrice(String raw) {
        if (raw == null || raw.isBlank()) {
            return BigDecimal.ZERO;
        }
        String cleaned = raw.replaceAll("[^0-9.,-]", "")
                .replace(",", ".")
                .trim();
        if (cleaned.isEmpty()) {
            return BigDecimal.ZERO;
        }
        int lastDot = cleaned.lastIndexOf('.');
        if (lastDot != -1 && cleaned.indexOf('.') != lastDot) {
            cleaned = cleaned.substring(0, lastDot).replace(".", "") + cleaned.substring(lastDot);
        }
        try {
            return new BigDecimal(cleaned);
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }

    static int parseQuantity(JsonNode node) {
        if (node == null || node.isNull()) return 1;
        if (node.isNumber()) {
            return Math.max(1, (int) Math.round(node.asDouble()));
        }
        try {
            return Math.max(1, (int) Math.round(Double.parseDouble(node.asText().replace(",", "."))));
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    static OffsetDateTime parseDateTime(String raw) {
        if (raw == null || raw.isBlank()) {
            return OffsetDateTime.now();
        }
        try {
            return OffsetDateTime.parse(raw);
        } catch (Exception ignored) {
        }
        try {
            String normalized = raw.replace(" ", "T");
            LocalDateTime ldt = LocalDateTime.parse(normalized);
            return ldt.atZone(ZoneId.of("Europe/Kyiv")).toOffsetDateTime();
        } catch (Exception ignored) {
        }
        return OffsetDateTime.now();
    }

    static String getText(JsonNode node, String field) {
        if (node == null || node.isNull() || !node.has(field) || node.get(field).isNull()) {
            return null;
        }
        String text = node.get(field).asText();
        return (text == null || text.isBlank()) ? null : text.trim();
    }

    static String getNestedText(JsonNode node, String parent, String child) {
        if (node == null || node.isNull() || !node.has(parent) || node.get(parent).isNull()) {
            return null;
        }
        return getText(node.get(parent), child);
    }

    static JsonNode parseJson(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return OBJECT_MAPPER.readTree(raw);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to parse marketplace JSON response: " + e.getMessage(), e);
        }
    }

    static String firstNonBlank(String... values) {
        if (values == null) return null;
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        return null;
    }
}

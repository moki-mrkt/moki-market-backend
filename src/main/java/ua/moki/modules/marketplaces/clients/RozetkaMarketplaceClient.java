package ua.moki.modules.marketplaces.clients;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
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
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static ua.moki.modules.marketplaces.clients.PromMarketplaceClient.*;

@Slf4j
@Component
@RequiredArgsConstructor
public class RozetkaMarketplaceClient implements MarketplaceClient {

    private final RestTemplate restTemplate;

    @Value("${marketplaces.rozetka.api-url:https://api-seller.rozetka.com.ua}")
    private String apiUrl;

    @Value("${marketplaces.rozetka.token:}")
    private String staticToken;

    @Value("${marketplaces.rozetka.username:}")
    private String username;

    @Value("${marketplaces.rozetka.password:}")
    private String password;

    private volatile String cachedAccessToken;
    private volatile Instant tokenExpiresAt = Instant.MIN;

    @Override
    public MarketplaceType getMarketplaceType() {
        return MarketplaceType.ROZETKA;
    }

    @Override
    public boolean isConfigured() {
        boolean hasStatic = staticToken != null && !staticToken.isBlank();
        boolean hasCredentials = username != null && !username.isBlank() && password != null && !password.isBlank();
        return hasStatic || hasCredentials;
    }

    @Override
    public FetchOrdersResult fetchOrders(OffsetDateTime fromDate, String cursor) {
        if (!isConfigured()) {
            log.debug("Rozetka API credentials are not configured, skipping fetch.");
            return new FetchOrdersResult(List.of(), cursor);
        }

        String token = resolveAccessToken(false);
        if (token == null || token.isBlank()) {
            throw new IllegalStateException("Не вдалося отримати токен авторизації Rozetka API");
        }

        List<ExternalOrderDTO> allOrders = new ArrayList<>();
        int page = 1;
        int maxPages = 10;

        while (page <= maxPages) {
            JsonNode body;
            try {
                body = executeSearchOrdersRequest(token, fromDate, page);
            } catch (HttpClientErrorException.Unauthorized e) {
                token = resolveAccessToken(true);
                body = executeSearchOrdersRequest(token, fromDate, page);
            }

            if (body == null) {
                break;
            }

            JsonNode contentNode = extractOrdersArray(body);
            if (contentNode == null || !contentNode.isArray() || contentNode.isEmpty()) {
                break;
            }

            for (JsonNode orderNode : contentNode) {
                ExternalOrderDTO dto = mapRozetkaOrder(orderNode);
                if (dto != null) {
                    allOrders.add(dto);
                }
            }

            int pageCount = extractTotalPages(body);
            if (page >= pageCount) {
                break;
            }
            page++;
        }

        return new FetchOrdersResult(allOrders, cursor);
    }

    private JsonNode executeSearchOrdersRequest(String token, OffsetDateTime fromDate, int page) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token.trim());
        headers.setAccept(List.of(MediaType.APPLICATION_JSON));
        headers.set("Content-Language", "uk");

        UriComponentsBuilder builder = UriComponentsBuilder
                .fromUriString(apiUrl + "/orders/search")
                .queryParam("page", page)
                .queryParam("expand", "purchases,user,delivery");

        if (fromDate != null) {
            builder.queryParam("created_from", fromDate.format(DateTimeFormatter.ofPattern("yyyy-MM-dd")));
        }

        ResponseEntity<String> response = restTemplate.exchange(
                builder.toUriString(),
                HttpMethod.GET,
                new HttpEntity<>(headers),
                String.class
        );
        return parseJson(response.getBody());
    }

    private synchronized String resolveAccessToken(boolean forceRefresh) {
        if (staticToken != null && !staticToken.isBlank() && !forceRefresh) {
            return staticToken.trim();
        }
        if (!forceRefresh && cachedAccessToken != null && Instant.now().isBefore(tokenExpiresAt)) {
            return cachedAccessToken;
        }
        if (username == null || username.isBlank() || password == null || password.isBlank()) {
            return staticToken != null ? staticToken.trim() : null;
        }

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setAccept(List.of(MediaType.APPLICATION_JSON));

        String encodedPassword = Base64.getEncoder().encodeToString(password.getBytes(StandardCharsets.UTF_8));
        Map<String, String> payload = Map.of(
                "username", username.trim(),
                "password", encodedPassword
        );

        ResponseEntity<String> response = restTemplate.postForEntity(
                apiUrl + "/sites",
                new HttpEntity<>(payload, headers),
                String.class
        );

        JsonNode body = parseJson(response.getBody());
        if (body != null && body.has("content") && body.get("content").has("access_token")) {
            cachedAccessToken = body.get("content").get("access_token").asText();
            tokenExpiresAt = Instant.now().plusSeconds(3600 * 12);
            return cachedAccessToken;
        }
        if (body != null && body.has("data") && body.get("data").has("access_token")) {
            cachedAccessToken = body.get("data").get("access_token").asText();
            tokenExpiresAt = Instant.now().plusSeconds(3600 * 12);
            return cachedAccessToken;
        }
        return staticToken != null ? staticToken.trim() : null;
    }

    private JsonNode extractOrdersArray(JsonNode root) {
        JsonNode content = root.has("content") ? root.get("content") : root.get("data");
        if (content == null) {
            return null;
        }
        if (content.isArray()) {
            return content;
        }
        if (content.has("orders") && content.get("orders").isArray()) {
            return content.get("orders");
        }
        if (content.has("content") && content.get("content").isArray()) {
            return content.get("content");
        }
        if (content.has("items") && content.get("items").isArray()) {
            return content.get("items");
        }
        return null;
    }

    private int extractTotalPages(JsonNode root) {
        JsonNode content = root.has("content") ? root.get("content") : root.get("data");
        if (content != null && content.has("_meta") && content.get("_meta").has("pageCount")) {
            return content.get("_meta").get("pageCount").asInt(1);
        }
        if (content != null && content.has("pageCount")) {
            return content.get("pageCount").asInt(1);
        }
        return 1;
    }

    private ExternalOrderDTO mapRozetkaOrder(JsonNode node) {
        String id = getText(node, "id");
        if (id == null || id.isBlank()) {
            return null;
        }

        int statusGroup = node.has("status_group") ? node.get("status_group").asInt(0)
                : (node.has("status_in_group") ? node.get("status_in_group").asInt(0) : 0);
        int statusCode = node.has("status") ? node.get("status").asInt(0) : 0;
        OrderStatus orderStatus = mapRozetkaStatus(statusCode, statusGroup);

        OffsetDateTime createdAt = parseDateTime(firstNonBlank(
                getText(node, "created"),
                getText(node, "created_at")
        ));

        JsonNode userNode = node.has("user") && !node.get("user").isNull() ? node.get("user") : node;
        String firstName = firstNonBlank(
                getNestedText(userNode, "contact_fio", "first_name"),
                getText(userNode, "first_name"),
                getText(node, "user_title"),
                "Клієнт Rozetka"
        );
        String secondName = firstNonBlank(
                getNestedText(userNode, "contact_fio", "last_name"),
                getText(userNode, "last_name"),
                getText(userNode, "second_name"),
                ""
        );
        String phone = firstNonBlank(
                getText(node, "user_phone"),
                getText(userNode, "phone"),
                "—"
        );
        String email = firstNonBlank(
                getText(userNode, "email"),
                getText(node, "email")
        );

        JsonNode deliveryNode = node.get("delivery");
        String deliveryServiceName = firstNonBlank(
                getText(deliveryNode, "delivery_service_name"),
                getText(deliveryNode, "method"),
                ""
        );
        DeliveryType deliveryType = mapRozetkaDelivery(deliveryServiceName);

        String city = firstNonBlank(
                getNestedText(deliveryNode, "city", "title"),
                getNestedText(deliveryNode, "city", "city_name"),
                getText(deliveryNode, "city")
        );
        String region = firstNonBlank(
                getNestedText(deliveryNode, "city", "region_title"),
                getText(deliveryNode, "region")
        );
        String department = firstNonBlank(
                getText(deliveryNode, "place_number"),
                getText(deliveryNode, "place_street"),
                getText(deliveryNode, "department")
        );
        String street = getText(deliveryNode, "place_street");
        String house = getText(deliveryNode, "place_house");
        String flat = getText(deliveryNode, "place_flat");

        String paymentTypeStr = firstNonBlank(
                getText(node, "payment_type"),
                getText(node, "payment_type_name"),
                ""
        );
        PaymentType paymentType = mapRozetkaPaymentType(paymentTypeStr);
        PaymentStatus paymentStatus = mapRozetkaPaymentStatus(getText(node, "payment_status"), orderStatus);

        List<ExternalOrderItemDTO> items = new ArrayList<>();
        JsonNode purchasesNode = node.has("purchases") ? node.get("purchases") : node.get("items");
        if (purchasesNode != null && purchasesNode.isArray()) {
            for (JsonNode pNode : purchasesNode) {
                JsonNode itemObj = pNode.has("item") && pNode.get("item").isObject() ? pNode.get("item") : pNode;

                String externalId = firstNonBlank(
                        getText(itemObj, "price_offer_id"),
                        getText(pNode, "price_offer_id"),
                        getText(pNode, "site_item_id"),
                        getText(itemObj, "id")
                );
                String sku = firstNonBlank(
                        getText(itemObj, "article"),
                        getText(pNode, "rz_item_id"),
                        getText(pNode, "article"),
                        externalId
                );
                String name = firstNonBlank(
                        getText(pNode, "item_name"),
                        getText(itemObj, "name_ua"),
                        getText(itemObj, "name"),
                        "Товар Rozetka"
                );
                int quantity = parseQuantity(pNode.get("quantity"));
                BigDecimal price = parsePrice(firstNonBlank(
                        getText(pNode, "price_with_discount"),
                        getText(pNode, "price"),
                        getText(itemObj, "price")
                ));

                items.add(new ExternalOrderItemDTO(externalId, sku, name, quantity, price));
            }
        }

        BigDecimal totalAmount = parsePrice(firstNonBlank(
                getText(node, "amount_with_discount"),
                getText(node, "amount"),
                getText(node, "total_price"),
                getText(node, "cost")
        ));
        if (totalAmount.compareTo(BigDecimal.ZERO) == 0 && !items.isEmpty()) {
            totalAmount = items.stream()
                    .map(i -> i.pricePerUnit().multiply(BigDecimal.valueOf(i.quantity())))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        return new ExternalOrderDTO(
                MarketplaceType.ROZETKA,
                id,
                "RZ-" + id,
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
                region,
                department,
                street,
                house,
                flat,
                totalAmount,
                items
        );
    }

    private OrderStatus mapRozetkaStatus(int statusCode, int statusGroup) {
        if (statusCode == 6 || statusCode == 11) {
            return OrderStatus.DONE;
        }
        if (statusGroup == 3 || statusCode >= 7) {
            return OrderStatus.CANCELED;
        }
        return switch (statusCode) {
            case 1 -> OrderStatus.NEW;
            case 2, 26 -> OrderStatus.CONFIRMED;
            case 3, 4, 5 -> OrderStatus.SHIPPED;
            default -> statusGroup == 2 ? OrderStatus.DONE : OrderStatus.CONFIRMED;
        };
    }

    private DeliveryType mapRozetkaDelivery(String serviceName) {
        if (serviceName == null) return DeliveryType.ROZETKA_DELIVERY;
        String lower = serviceName.toLowerCase();
        if (lower.contains("нова пошта") || lower.contains("новая почта") || lower.contains("novaposhta")) {
            return DeliveryType.NOVA_POSHTA;
        }
        if (lower.contains("укрпошта") || lower.contains("укрпочта") || lower.contains("ukrposhta")) {
            return DeliveryType.UKR_POSHTA;
        }
        if (lower.contains("meest") || lower.contains("міст")) {
            return DeliveryType.MEEST;
        }
        return DeliveryType.ROZETKA_DELIVERY;
    }

    private PaymentType mapRozetkaPaymentType(String paymentType) {
        if (paymentType == null) return PaymentType.CASH;
        String lower = paymentType.toLowerCase();
        if (lower.contains("card") || lower.contains("карт") || lower.contains("online")
                || lower.contains("безготівк") || lower.contains("apple") || lower.contains("google")) {
            return PaymentType.CARD;
        }
        return PaymentType.CASH;
    }

    private PaymentStatus mapRozetkaPaymentStatus(String paymentStatus, OrderStatus orderStatus) {
        if (paymentStatus != null) {
            String lower = paymentStatus.toLowerCase();
            if (lower.contains("paid") || lower.contains("оплачен") || "1".equals(lower)) {
                return PaymentStatus.SUCCESS;
            }
            if (lower.contains("refund") || lower.contains("поверн")) {
                return PaymentStatus.REFUNDED;
            }
            if (lower.contains("fail") || lower.contains("cancel")) {
                return PaymentStatus.FAILED;
            }
        }
        if (orderStatus == OrderStatus.DONE) return PaymentStatus.SUCCESS;
        if (orderStatus == OrderStatus.CANCELED) return PaymentStatus.FAILED;
        return PaymentStatus.PENDING;
    }
}

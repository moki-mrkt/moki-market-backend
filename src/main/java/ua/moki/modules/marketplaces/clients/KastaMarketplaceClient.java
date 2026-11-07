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
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import static ua.moki.modules.marketplaces.clients.PromMarketplaceClient.*;

@Slf4j
@Component
@RequiredArgsConstructor
public class KastaMarketplaceClient implements MarketplaceClient {

    private final RestTemplate restTemplate;

    @Value("${marketplaces.kasta.api-url:https://hub.kasta.ua/api}")
    private String apiUrl;

    @Value("${marketplaces.kasta.token:}")
    private String apiToken;

    @Override
    public MarketplaceType getMarketplaceType() {
        return MarketplaceType.KASTA;
    }

    @Override
    public boolean isConfigured() {
        return apiToken != null && !apiToken.isBlank();
    }

    @Override
    public FetchOrdersResult fetchOrders(OffsetDateTime fromDate, String cursor) {
        if (!isConfigured()) {
            log.debug("Kasta API token is not configured, skipping fetch.");
            return new FetchOrdersResult(List.of(), cursor);
        }

        List<ExternalOrderDTO> allOrders = new ArrayList<>();
        String currentCursor = cursor;
        int maxPages = 10;

        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", apiToken.trim());
        headers.setAccept(List.of(MediaType.APPLICATION_JSON));
        HttpEntity<Void> requestEntity = new HttpEntity<>(headers);

        for (int page = 0; page < maxPages; page++) {
            UriComponentsBuilder builder = UriComponentsBuilder
                    .fromUriString(apiUrl + "/orders/list");

            if (currentCursor != null && !currentCursor.isBlank()) {
                builder.queryParam("cursor", currentCursor);
            }

            ResponseEntity<String> response = restTemplate.exchange(
                    builder.toUriString(),
                    HttpMethod.GET,
                    requestEntity,
                    String.class
            );

            JsonNode body = parseJson(response.getBody());
            if (body == null) {
                break;
            }

            JsonNode itemsNode = body.has("items") ? body.get("items")
                    : (body.has("orders") ? body.get("orders") : body);

            if (itemsNode == null || !itemsNode.isArray() || itemsNode.isEmpty()) {
                break;
            }

            for (JsonNode itemNode : itemsNode) {
                ExternalOrderDTO dto = mapKastaOrder(itemNode);
                if (dto != null) {
                    if (fromDate == null || !dto.createdAt().isBefore(fromDate)) {
                        allOrders.add(dto);
                    }
                }
            }

            String nextCursor = getText(body, "cursor");
            int remains = body.has("remains") ? body.get("remains").asInt(0) : 0;

            if (nextCursor != null && !nextCursor.isBlank() && !nextCursor.equals(currentCursor)) {
                currentCursor = nextCursor;
            } else {
                break;
            }

            if (remains <= 0) {
                break;
            }
        }

        return new FetchOrdersResult(allOrders, currentCursor);
    }

    private ExternalOrderDTO mapKastaOrder(JsonNode node) {
        String id = firstNonBlank(
                getText(node, "order_id"),
                getText(node, "id"),
                getText(node, "number")
        );
        if (id == null || id.isBlank()) {
            return null;
        }

        String statusRaw = getText(node, "status");
        OrderStatus orderStatus = mapKastaStatus(statusRaw);

        OffsetDateTime createdAt = parseDateTime(firstNonBlank(
                getText(node, "created_at"),
                getText(node, "date_created")
        ));

        JsonNode buyerNode = node.has("buyer") ? node.get("buyer") : node.get("customer");
        String firstName = firstNonBlank(
                getText(buyerNode, "first_name"),
                getText(node, "client_first_name"),
                getNestedText(node, "delivery_properties", "recipient_name"),
                "Клієнт Kasta"
        );
        String secondName = firstNonBlank(
                getText(buyerNode, "last_name"),
                getText(node, "client_last_name"),
                ""
        );
        String phone = firstNonBlank(
                getText(buyerNode, "phone"),
                getText(node, "phone"),
                "—"
        );
        String email = firstNonBlank(
                getText(buyerNode, "email"),
                getText(node, "email")
        );

        JsonNode deliveryNode = node.has("delivery_properties") ? node.get("delivery_properties") : node.get("delivery");
        String deliveryCarrier = firstNonBlank(
                getText(deliveryNode, "carrier"),
                getText(deliveryNode, "service"),
                getText(deliveryNode, "type"),
                ""
        );
        DeliveryType deliveryType = mapKastaDelivery(deliveryCarrier);

        String city = getText(deliveryNode, "city");
        String region = getText(deliveryNode, "region");
        String department = firstNonBlank(
                getText(deliveryNode, "warehouse"),
                getText(deliveryNode, "department"),
                getText(deliveryNode, "address")
        );

        JsonNode paymentNode = node.get("payment");
        String paymentMethod = firstNonBlank(
                getText(paymentNode, "method"),
                getText(node, "payment_type"),
                ""
        );
        PaymentType paymentType = paymentMethod.toLowerCase().contains("card") || paymentMethod.toLowerCase().contains("online")
                ? PaymentType.CARD : PaymentType.CASH;

        boolean isPaid = paymentNode != null && paymentNode.has("is_paid") && paymentNode.get("is_paid").asBoolean(false);
        PaymentStatus paymentStatus = isPaid || orderStatus == OrderStatus.DONE
                ? PaymentStatus.SUCCESS
                : (orderStatus == OrderStatus.CANCELED ? PaymentStatus.FAILED : PaymentStatus.PENDING);

        List<ExternalOrderItemDTO> items = new ArrayList<>();
        JsonNode productsNode = node.has("products") ? node.get("products") : node.get("items");
        if (productsNode != null && productsNode.isArray()) {
            for (JsonNode pNode : productsNode) {
                String externalId = firstNonBlank(
                        getText(pNode, "offer_id"),
                        getText(pNode, "external_id"),
                        getText(pNode, "sku")
                );
                String sku = firstNonBlank(
                        getText(pNode, "article"),
                        getText(pNode, "sku"),
                        getText(pNode, "barcode"),
                        externalId
                );
                String name = firstNonBlank(
                        getText(pNode, "name"),
                        getText(pNode, "title"),
                        "Товар Kasta"
                );
                int quantity = parseQuantity(pNode.get("quantity"));
                BigDecimal price = parsePrice(firstNonBlank(
                        getText(pNode, "price"),
                        getText(pNode, "cost")
                ));

                items.add(new ExternalOrderItemDTO(externalId, sku, name, quantity, price));
            }
        }

        BigDecimal totalAmount = parsePrice(firstNonBlank(
                getText(node, "total_amount"),
                getText(node, "amount"),
                getText(node, "total_price")
        ));
        if (totalAmount.compareTo(BigDecimal.ZERO) == 0 && !items.isEmpty()) {
            totalAmount = items.stream()
                    .map(i -> i.pricePerUnit().multiply(BigDecimal.valueOf(i.quantity())))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        return new ExternalOrderDTO(
                MarketplaceType.KASTA,
                id,
                "KASTA-" + id,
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
                null,
                null,
                null,
                totalAmount,
                items
        );
    }

    private OrderStatus mapKastaStatus(String status) {
        if (status == null) return OrderStatus.NEW;
        return switch (status.toLowerCase()) {
            case "created", "new" -> OrderStatus.NEW;
            case "confirmedbysupplier", "packed", "processing" -> OrderStatus.CONFIRMED;
            case "announcedfordelivery", "shipped", "sent", "in_delivery" -> OrderStatus.SHIPPED;
            case "delivered", "completed", "sold", "done" -> OrderStatus.DONE;
            case "canceled", "cancelled", "rejected", "returned", "refused" -> OrderStatus.CANCELED;
            default -> OrderStatus.CONFIRMED;
        };
    }

    private DeliveryType mapKastaDelivery(String carrier) {
        if (carrier == null) return DeliveryType.NOVA_POSHTA;
        String lower = carrier.toLowerCase();
        if (lower.contains("ukr") || lower.contains("укр")) {
            return DeliveryType.UKR_POSHTA;
        }
        if (lower.contains("meest") || lower.contains("міст")) {
            return DeliveryType.MEEST;
        }
        if (lower.contains("kasta") || lower.contains("самовивіз")) {
            return DeliveryType.SELF_PICKUP;
        }
        return DeliveryType.NOVA_POSHTA;
    }
}

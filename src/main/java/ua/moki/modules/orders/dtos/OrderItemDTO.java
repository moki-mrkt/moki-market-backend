package ua.moki.modules.orders.dtos;

import java.math.BigDecimal;

public record OrderItemDTO (
        Long productId,
        String itemName,
        String externalSku,
        BigDecimal finalPricePerUnit,
        BigDecimal basePriceAtPurchase,
        int quantity,
        BigDecimal totalAmount,
        Integer weight
) {
    public OrderItemDTO(
            Long productId,
            String itemName,
            BigDecimal finalPricePerUnit,
            BigDecimal basePriceAtPurchase,
            int quantity,
            BigDecimal totalAmount,
            Integer weight
    ) {
        this(productId, itemName, null, finalPricePerUnit, basePriceAtPurchase, quantity, totalAmount, weight);
    }
}

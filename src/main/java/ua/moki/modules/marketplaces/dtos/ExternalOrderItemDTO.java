package ua.moki.modules.marketplaces.dtos;

import java.math.BigDecimal;

public record ExternalOrderItemDTO(
        String externalId,
        String sku,
        String name,
        int quantity,
        BigDecimal pricePerUnit,
        BigDecimal basePricePerUnit
) {
    public ExternalOrderItemDTO(
            String externalId,
            String sku,
            String name,
            int quantity,
            BigDecimal pricePerUnit
    ) {
        this(externalId, sku, name, quantity, pricePerUnit, pricePerUnit);
    }
}

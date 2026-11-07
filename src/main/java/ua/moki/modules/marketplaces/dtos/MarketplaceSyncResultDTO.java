package ua.moki.modules.marketplaces.dtos;

import ua.moki.modules.orders.utils.enums.MarketplaceType;

public record MarketplaceSyncResultDTO(
        MarketplaceType marketplaceType,
        int fetchedCount,
        int createdCount,
        int updatedCount,
        String status,
        String errorMessage
) {
}

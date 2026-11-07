package ua.moki.modules.marketplaces.dtos;

import ua.moki.modules.orders.utils.enums.MarketplaceType;

import java.time.OffsetDateTime;

public record MarketplaceSyncStatusDTO(
        MarketplaceType marketplaceType,
        boolean configured,
        OffsetDateTime lastSyncedAt,
        String lastSyncStatus,
        String lastErrorMessage,
        Long totalSyncedOrders
) {
}

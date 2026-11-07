package ua.moki.modules.marketplaces.services;

import ua.moki.modules.marketplaces.dtos.MarketplaceSyncResultDTO;
import ua.moki.modules.marketplaces.dtos.MarketplaceSyncStatusDTO;
import ua.moki.modules.orders.utils.enums.MarketplaceType;

import java.time.OffsetDateTime;
import java.util.List;

public interface MarketplaceSyncService {

    /** Синхронізує всі налаштовані маркетплейси. */
    List<MarketplaceSyncResultDTO> syncAll(OffsetDateTime fromDate);

    /** Синхронізує один маркетплейс. Якщо fromDate == null — від останньої синхронізації (з перекриттям). */
    MarketplaceSyncResultDTO sync(MarketplaceType marketplaceType, OffsetDateTime fromDate);

    List<MarketplaceSyncStatusDTO> getStatuses();
}

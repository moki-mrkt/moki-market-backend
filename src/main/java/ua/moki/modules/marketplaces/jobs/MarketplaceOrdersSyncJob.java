package ua.moki.modules.marketplaces.jobs;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import ua.moki.modules.marketplaces.services.MarketplaceSyncService;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "marketplaces.sync.enabled", havingValue = "true", matchIfMissing = true)
public class MarketplaceOrdersSyncJob {

    private final MarketplaceSyncService marketplaceSyncService;

    @Scheduled(
            initialDelayString = "${marketplaces.sync.initial-delay-ms:60000}",
            fixedDelayString = "${marketplaces.sync.interval-ms:900000}"
    )
    public void syncOrders() {
        try {
            marketplaceSyncService.syncAll(null);
        } catch (Exception e) {
            log.error("Помилка планової синхронізації маркетплейсів", e);
        }
    }
}

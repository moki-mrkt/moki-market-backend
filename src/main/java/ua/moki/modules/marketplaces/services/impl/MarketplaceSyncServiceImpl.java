package ua.moki.modules.marketplaces.services.impl;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import ua.moki.modules.marketplaces.clients.MarketplaceClient;
import ua.moki.modules.marketplaces.domains.MarketplaceSyncState;
import ua.moki.modules.marketplaces.dtos.ExternalOrderDTO;
import ua.moki.modules.marketplaces.dtos.MarketplaceSyncResultDTO;
import ua.moki.modules.marketplaces.dtos.MarketplaceSyncStatusDTO;
import ua.moki.modules.marketplaces.repositories.MarketplaceSyncStateRepository;
import ua.moki.modules.marketplaces.services.MarketplaceOrderImporter;
import ua.moki.modules.marketplaces.services.MarketplaceSyncService;
import ua.moki.modules.orders.utils.enums.MarketplaceType;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

@Slf4j
@Service
public class MarketplaceSyncServiceImpl implements MarketplaceSyncService {

    public static final String STATUS_SUCCESS = "SUCCESS";
    public static final String STATUS_FAILED = "FAILED";
    public static final String STATUS_SKIPPED = "SKIPPED";
    public static final String STATUS_IN_PROGRESS = "IN_PROGRESS";

    private final Map<MarketplaceType, MarketplaceClient> clients = new EnumMap<>(MarketplaceType.class);
    private final Map<MarketplaceType, ReentrantLock> locks = new ConcurrentHashMap<>();
    private final MarketplaceSyncStateRepository syncStateRepository;
    private final MarketplaceOrderImporter orderImporter;
    private final Clock clock;

    /** Скільки днів назад тягнути при першій синхронізації. */
    @Value("${marketplaces.sync.initial-days:30}")
    private int initialDays;

    /** Перекриття вікна (години), щоб підхопити зміни статусів уже завантажених замовлень. */
    @Value("${marketplaces.sync.overlap-hours:72}")
    private int overlapHours;

    public MarketplaceSyncServiceImpl(List<MarketplaceClient> clientList,
                                      MarketplaceSyncStateRepository syncStateRepository,
                                      MarketplaceOrderImporter orderImporter,
                                      Clock clock) {
        clientList.forEach(c -> clients.put(c.getMarketplaceType(), c));
        this.syncStateRepository = syncStateRepository;
        this.orderImporter = orderImporter;
        this.clock = clock;
    }

    @Override
    public List<MarketplaceSyncResultDTO> syncAll(OffsetDateTime fromDate) {
        List<MarketplaceSyncResultDTO> results = new ArrayList<>();
        for (MarketplaceType type : clients.keySet()) {
            results.add(sync(type, fromDate));
        }
        return results;
    }

    @Override
    public MarketplaceSyncResultDTO sync(MarketplaceType type, OffsetDateTime fromDate) {
        MarketplaceClient client = clients.get(type);
        if (client == null) {
            throw new IllegalArgumentException("Інтеграція для " + type + " не підтримується");
        }
        if (!client.isConfigured()) {
            return new MarketplaceSyncResultDTO(type, 0, 0, 0, STATUS_SKIPPED, "API-ключ не налаштовано");
        }

        ReentrantLock lock = locks.computeIfAbsent(type, t -> new ReentrantLock());
        if (!lock.tryLock()) {
            return new MarketplaceSyncResultDTO(type, 0, 0, 0, STATUS_IN_PROGRESS, "Синхронізація вже виконується");
        }

        try {
            MarketplaceSyncState state = syncStateRepository.findById(type)
                    .orElseGet(() -> new MarketplaceSyncState(type));

            OffsetDateTime effectiveFrom = resolveFromDate(state, fromDate);
            log.info("[{}] Початок синхронізації замовлень з {}", type, effectiveFrom);

            int created = 0, updated = 0, fetched = 0;
            try {
                MarketplaceClient.FetchOrdersResult result = client.fetchOrders(effectiveFrom, state.getLastCursor());
                fetched = result.orders().size();

                for (ExternalOrderDTO dto : result.orders()) {
                    try {
                        switch (orderImporter.importOrder(dto)) {
                            case CREATED -> created++;
                            case UPDATED -> updated++;
                            default -> { }
                        }
                    } catch (Exception e) {
                        log.error("[{}] Помилка імпорту замовлення {}: {}", type, dto.externalOrderId(), e.getMessage(), e);
                    }
                }

                state.setLastCursor(result.nextCursor());
                state.setLastSyncedAt(OffsetDateTime.now(clock));
                state.setLastSyncStatus(STATUS_SUCCESS);
                state.setLastErrorMessage(null);
                state.setTotalSyncedOrders(state.getTotalSyncedOrders() + created);
                syncStateRepository.save(state);

                log.info("[{}] Синхронізацію завершено: отримано={}, нових={}, оновлено={}", type, fetched, created, updated);
                return new MarketplaceSyncResultDTO(type, fetched, created, updated, STATUS_SUCCESS, null);

            } catch (Exception e) {
                log.error("[{}] Синхронізація не вдалася: {}", type, e.getMessage(), e);
                state.setLastSyncStatus(STATUS_FAILED);
                state.setLastErrorMessage(truncate(e.getMessage(), 2000));
                syncStateRepository.save(state);
                return new MarketplaceSyncResultDTO(type, fetched, created, updated, STATUS_FAILED, e.getMessage());
            }
        } finally {
            lock.unlock();
        }
    }

    @Override
    public List<MarketplaceSyncStatusDTO> getStatuses() {
        List<MarketplaceSyncStatusDTO> statuses = new ArrayList<>();
        for (Map.Entry<MarketplaceType, MarketplaceClient> entry : clients.entrySet()) {
            MarketplaceSyncState state = syncStateRepository.findById(entry.getKey()).orElse(null);
            statuses.add(new MarketplaceSyncStatusDTO(
                    entry.getKey(),
                    entry.getValue().isConfigured(),
                    state != null ? state.getLastSyncedAt() : null,
                    state != null ? state.getLastSyncStatus() : null,
                    state != null ? state.getLastErrorMessage() : null,
                    state != null ? state.getTotalSyncedOrders() : 0L
            ));
        }
        return statuses;
    }

    private OffsetDateTime resolveFromDate(MarketplaceSyncState state, OffsetDateTime requested) {
        if (requested != null) {
            return requested;
        }
        if (state.getLastSyncedAt() != null) {
            return state.getLastSyncedAt().minusHours(overlapHours);
        }
        return OffsetDateTime.now(clock).minusDays(initialDays);
    }

    private static String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }
}

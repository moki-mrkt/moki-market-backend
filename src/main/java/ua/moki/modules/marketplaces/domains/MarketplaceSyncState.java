package ua.moki.modules.marketplaces.domains;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.FieldDefaults;
import ua.moki.modules.orders.utils.enums.MarketplaceType;

import java.time.OffsetDateTime;

@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "marketplace_sync_state")
@FieldDefaults(level = AccessLevel.PRIVATE)
public class MarketplaceSyncState {

    @Id
    @Enumerated(EnumType.STRING)
    @Column(name = "marketplace_type", nullable = false, length = 32)
    MarketplaceType marketplaceType;

    @Column(name = "last_cursor")
    String lastCursor;

    @Column(name = "last_synced_at")
    OffsetDateTime lastSyncedAt;

    @Column(name = "last_sync_status", length = 32)
    String lastSyncStatus;

    @Column(name = "last_error_message", columnDefinition = "TEXT")
    String lastErrorMessage;

    @Column(name = "total_synced_orders", nullable = false)
    Long totalSyncedOrders = 0L;

    public MarketplaceSyncState(MarketplaceType marketplaceType) {
        this.marketplaceType = marketplaceType;
        this.totalSyncedOrders = 0L;
    }
}

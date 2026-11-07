package ua.moki.modules.marketplaces.repositories;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import ua.moki.modules.marketplaces.domains.MarketplaceSyncState;
import ua.moki.modules.orders.utils.enums.MarketplaceType;

@Repository
public interface MarketplaceSyncStateRepository extends JpaRepository<MarketplaceSyncState, MarketplaceType> {
}

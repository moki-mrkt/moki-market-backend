package ua.moki.modules.marketplaces.clients;

import ua.moki.modules.marketplaces.dtos.ExternalOrderDTO;
import ua.moki.modules.orders.utils.enums.MarketplaceType;

import java.time.OffsetDateTime;
import java.util.List;

public interface MarketplaceClient {

    MarketplaceType getMarketplaceType();

    boolean isConfigured();

    FetchOrdersResult fetchOrders(OffsetDateTime fromDate, String cursor);

    record FetchOrdersResult(
            List<ExternalOrderDTO> orders,
            String nextCursor
    ) {
    }
}

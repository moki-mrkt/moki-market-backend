package ua.moki.modules.orders.repositories;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import ua.moki.modules.orders.domains.Order;
import ua.moki.modules.orders.utils.enums.MarketplaceType;

import java.util.Optional;
import java.util.UUID;

public interface OrderRepository extends JpaRepository<Order, Long>, JpaSpecificationExecutor<Order> {

    @Query(value = "SELECT nextval('order_number_seq')", nativeQuery = true)
    Long getNextOrderNumber();

    Optional<Order> findOrderByPublicId(UUID publicId);

    Optional<Order> findByMarketplaceTypeAndExternalOrderId(MarketplaceType marketplaceType, String externalOrderId);

    Page<Order> findAll(Pageable pageable);
    Page<Order> findAllByUser_PublicId(UUID userId, Pageable pageable);
}

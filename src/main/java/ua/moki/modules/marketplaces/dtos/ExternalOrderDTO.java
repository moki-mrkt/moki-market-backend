package ua.moki.modules.marketplaces.dtos;

import ua.moki.modules.orders.utils.enums.DeliveryType;
import ua.moki.modules.orders.utils.enums.MarketplaceType;
import ua.moki.modules.orders.utils.enums.OrderStatus;
import ua.moki.modules.orders.utils.enums.PaymentStatus;
import ua.moki.modules.orders.utils.enums.PaymentType;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public record ExternalOrderDTO(
        MarketplaceType marketplaceType,
        String externalOrderId,
        String orderNumber,
        OffsetDateTime createdAt,
        OrderStatus orderStatus,
        PaymentType paymentType,
        PaymentStatus paymentStatus,
        DeliveryType deliveryType,
        String firstName,
        String secondName,
        String phoneNumber,
        String email,
        String city,
        String region,
        String department,
        String street,
        String houseNumber,
        String apartment,
        BigDecimal totalAmount,
        List<ExternalOrderItemDTO> items
) {
}

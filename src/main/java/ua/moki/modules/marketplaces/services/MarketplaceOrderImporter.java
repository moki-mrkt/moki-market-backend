package ua.moki.modules.marketplaces.services;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import ua.moki.modules.marketplaces.dtos.ExternalOrderDTO;
import ua.moki.modules.marketplaces.dtos.ExternalOrderItemDTO;
import ua.moki.modules.orders.domains.Address;
import ua.moki.modules.orders.domains.Order;
import ua.moki.modules.orders.domains.OrderItem;
import ua.moki.modules.orders.repositories.OrderRepository;
import ua.moki.modules.products.domains.Product;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Зберігає (upsert) одне замовлення з маркетплейсу в окремій транзакції,
 * щоб помилка в одному замовленні не відкочувала всю синхронізацію.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MarketplaceOrderImporter {

    public enum ImportOutcome { CREATED, UPDATED, UNCHANGED }

    private final OrderRepository orderRepository;
    private final MarketplaceProductMatcher productMatcher;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public ImportOutcome importOrder(ExternalOrderDTO dto) {
        Optional<Order> existingOpt = orderRepository
                .findByMarketplaceTypeAndExternalOrderId(dto.marketplaceType(), dto.externalOrderId());

        if (existingOpt.isPresent()) {
            return updateExistingOrder(existingOpt.get(), dto);
        }

        Order order = new Order();
        order.setMarketplaceType(dto.marketplaceType());
        order.setExternalOrderId(dto.externalOrderId());
        order.setOrderNumber(dto.orderNumber());
        order.setOrderStatus(dto.orderStatus());
        order.setPaymentStatus(dto.paymentStatus());
        order.setPaymentType(dto.paymentType());
        order.setDeliveryType(dto.deliveryType());
        order.setFirstName(truncate(dto.firstName(), 128));
        order.setSecondName(truncate(dto.secondName() == null ? "" : dto.secondName(), 128));
        order.setPhoneNumber(truncate(dto.phoneNumber(), 64));
        order.setEmail(dto.email());

        order.setAddress(buildAddress(dto));

        List<OrderItem> items = new ArrayList<>();
        for (ExternalOrderItemDTO itemDto : dto.items()) {
            items.add(buildItem(itemDto, order));
        }
        order.setItems(items);

        BigDecimal total = dto.totalAmount();
        if (total == null || total.compareTo(BigDecimal.ZERO) == 0) {
            total = items.stream()
                    .map(i -> i.getFinalPricePerUnit().multiply(BigDecimal.valueOf(i.getQuantity())))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }
        order.setTotalAmount(total);

        orderRepository.save(order);

        // Зберігаємо дату створення з маркетплейсу (а не дату синхронізації) —
        // важливо для коректної помісячної аналітики. @CreatedDate виставляється при persist,
        // тому перезаписуємо після нього.
        if (dto.createdAt() != null) {
            order.setCreateAt(dto.createdAt());
            orderRepository.save(order);
        }
        return ImportOutcome.CREATED;
    }

    private ImportOutcome updateExistingOrder(Order existing, ExternalOrderDTO dto) {
        boolean changed = false;

        if (dto.orderStatus() != null && existing.getOrderStatus() != dto.orderStatus()) {
            existing.setOrderStatus(dto.orderStatus());
            changed = true;
        }
        if (dto.paymentStatus() != null && existing.getPaymentStatus() != dto.paymentStatus()) {
            existing.setPaymentStatus(dto.paymentStatus());
            changed = true;
        }
        if (dto.paymentType() != null && existing.getPaymentType() != dto.paymentType()) {
            existing.setPaymentType(dto.paymentType());
            changed = true;
        }
        if (dto.deliveryType() != null && existing.getDeliveryType() != dto.deliveryType()) {
            existing.setDeliveryType(dto.deliveryType());
            changed = true;
        }
        if (dto.totalAmount() != null && dto.totalAmount().compareTo(BigDecimal.ZERO) > 0
                && (existing.getTotalAmount() == null || existing.getTotalAmount().compareTo(dto.totalAmount()) != 0)) {
            existing.setTotalAmount(dto.totalAmount());
            changed = true;
        }

        Address newAddr = buildAddress(dto);
        Address curAddr = existing.getAddress();
        if (curAddr == null) {
            existing.setAddress(newAddr);
            changed = true;
        } else {
            if (isNonPlaceholder(newAddr.getCity()) && !Objects.equals(curAddr.getCity(), newAddr.getCity())) {
                curAddr.setCity(newAddr.getCity());
                changed = true;
            }
            if (isNonPlaceholder(newAddr.getDepartment()) && !Objects.equals(curAddr.getDepartment(), newAddr.getDepartment())) {
                curAddr.setDepartment(newAddr.getDepartment());
                changed = true;
            }
            if (isNonPlaceholder(newAddr.getStreet()) && !Objects.equals(curAddr.getStreet(), newAddr.getStreet())) {
                curAddr.setStreet(newAddr.getStreet());
                changed = true;
            }
            if (isNonPlaceholder(newAddr.getHouseNumber()) && !Objects.equals(curAddr.getHouseNumber(), newAddr.getHouseNumber())) {
                curAddr.setHouseNumber(newAddr.getHouseNumber());
                changed = true;
            }
            if (isNonPlaceholder(newAddr.getApartment()) && !Objects.equals(curAddr.getApartment(), newAddr.getApartment())) {
                curAddr.setApartment(newAddr.getApartment());
                changed = true;
            }
        }

        if (!changed) {
            return ImportOutcome.UNCHANGED;
        }
        orderRepository.save(existing);
        return ImportOutcome.UPDATED;
    }

    private Address buildAddress(ExternalOrderDTO dto) {
        Address address = new Address();
        address.setCity(dto.city() != null && !dto.city().isBlank() ? truncate(dto.city(), 255) : "—");
        address.setRegion(truncate(dto.region(), 255));
        address.setDepartment(truncate(dto.department(), 255));
        address.setStreet(truncate(dto.street(), 255));
        address.setHouseNumber(truncate(dto.houseNumber(), 20));
        address.setApartment(truncate(dto.apartment(), 20));
        return address;
    }

    private OrderItem buildItem(ExternalOrderItemDTO dto, Order order) {
        OrderItem item = new OrderItem();
        item.setOrder(order);
        item.setQuantity(Math.max(1, dto.quantity()));
        item.setExternalItemName(truncate(dto.name(), 255));
        item.setExternalSku(truncate(dto.sku() != null ? dto.sku() : dto.externalId(), 128));

        BigDecimal finalPrice = dto.pricePerUnit() != null ? dto.pricePerUnit() : BigDecimal.ZERO;
        BigDecimal basePrice = (dto.basePricePerUnit() != null && dto.basePricePerUnit().compareTo(finalPrice) > 0)
                ? dto.basePricePerUnit()
                : finalPrice;
        BigDecimal discountAmount = basePrice.subtract(finalPrice).max(BigDecimal.ZERO);
        int discountPercent = 0;
        if (basePrice.compareTo(BigDecimal.ZERO) > 0 && discountAmount.compareTo(BigDecimal.ZERO) > 0) {
            discountPercent = discountAmount.multiply(BigDecimal.valueOf(100))
                    .divide(basePrice, 0, RoundingMode.HALF_UP)
                    .intValue();
        }

        item.setBasePriceAtPurchase(basePrice);
        item.setFinalPricePerUnit(finalPrice);
        item.setDiscountAmountPerUnit(discountAmount);
        item.setDiscountPercentageAtPurchase(discountPercent);

        productMatcher.match(dto).ifPresentOrElse(match -> {
            Product product = match.product();
            item.setProduct(product);
            item.setWeight(match.weight());
            item.setPurchasePriceAtPurchase(resolvePurchasePrice(product, match.weight()));
        }, () -> log.warn("[{}] Не вдалося зіставити товар '{}' (id={}, sku={}) замовлення {}",
                order.getMarketplaceType(), dto.name(), dto.externalId(), dto.sku(), order.getExternalOrderId()));

        return item;
    }

    private BigDecimal resolvePurchasePrice(Product product, Integer weight) {
        if (product.getPurchasePrice() == null) {
            return null;
        }
        if (weight != null && weight > 0) {
            BigDecimal ratio = BigDecimal.valueOf(weight).divide(BigDecimal.valueOf(1000), 4, RoundingMode.HALF_UP);
            return product.getPurchasePrice().multiply(ratio).setScale(2, RoundingMode.HALF_UP);
        }
        return product.getPurchasePrice();
    }

    private static boolean isNonPlaceholder(String val) {
        return val != null && !val.isBlank() && !"—".equals(val.trim());
    }

    private static String truncate(String value, int max) {
        if (value == null) return null;
        return value.length() <= max ? value : value.substring(0, max);
    }
}

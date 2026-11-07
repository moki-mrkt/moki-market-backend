package ua.moki.modules.orders.dtos;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import ua.moki.modules.orders.utils.enums.DeliveryType;
import ua.moki.modules.orders.utils.enums.OrderStatus;
import ua.moki.modules.orders.utils.enums.PaymentStatus;
import ua.moki.modules.orders.utils.enums.PaymentType;

public record OrderUpdateDTO(
        @Email(regexp = "^$|.+@.+\\..+",
                message = "Email is not correct")
        String email,
        @NotBlank(message = "Phone number should not be empty")
        @Size(max = 32)
        String phoneNumber,
        @NotBlank(message = "First name should not be empty")
        @Size(min = 1, max = 128, message = "First name is too short or too long")
        String firstName,
        @Size(max = 128, message = "Second name is too long")
        String secondName,
        @NotNull(message = "Delivery type is required")
        DeliveryType deliveryType,
        @NotNull(message = "Payment type is required")
        PaymentType paymentType,
        @NotNull(message = "Order status is required")
        OrderStatus orderStatus,
        @NotNull(message = "Payment status is required")
        PaymentStatus paymentStatus,
        @Valid
        @NotNull(message = "Delivery address is required")
        AddressDTO addressDTO
) {
}

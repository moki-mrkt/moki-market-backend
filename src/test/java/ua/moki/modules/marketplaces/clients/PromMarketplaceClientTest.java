package ua.moki.modules.marketplaces.clients;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestTemplate;
import ua.moki.modules.marketplaces.dtos.ExternalOrderDTO;
import ua.moki.modules.marketplaces.dtos.ExternalOrderItemDTO;
import ua.moki.modules.orders.utils.enums.DeliveryType;
import ua.moki.modules.orders.utils.enums.OrderStatus;
import ua.moki.modules.orders.utils.enums.PaymentStatus;
import ua.moki.modules.orders.utils.enums.PaymentType;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class PromMarketplaceClientTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final PromMarketplaceClient client = new PromMarketplaceClient(new RestTemplate());

    private static final String SAMPLE_PROM_RESPONSE = """
            {
              "orders": [
                {
                  "id": 438645266,
                  "date_created": "2026-11-07T18:02:40.271830+00:00",
                  "client_first_name": "олександр",
                  "client_last_name": "бондарь",
                  "phone": "+380957833058",
                  "delivery_option": {
                    "id": 19348317,
                    "name": "Нова Пошта"
                  },
                  "delivery_address": "Чоп, №1: проспект Залізничніків, 3",
                  "delivery_provider_data": {
                    "provider": "nova_poshta",
                    "type": "W2W",
                    "recipient_warehouse_id": "0d545ed9-e1c2-11e3-8c4a-0050568002cf",
                    "declaration_number": null,
                    "unified_status": null,
                    "recipient_address": {
                      "city_name": "Чоп",
                      "warehouse_id": "0d545ed9-e1c2-11e3-8c4a-0050568002cf",
                      "street_name": null,
                      "building_number": null,
                      "apartment_number": null
                    }
                  },
                  "payment_option": {
                    "id": 11257526,
                    "name": "Наложенный платеж"
                  },
                  "payment_data": null,
                  "price": "658 грн",
                  "full_price": "658 грн",
                  "products": [
                    {
                      "id": 3227444361,
                      "external_id": "202-1000",
                      "name": "Конфеты «Малиновая соблазнительная глазурь» Amanti, 1 кг",
                      "name_multilang": {
                        "ru": "Конфеты «Малиновая соблазнительная глазурь» Amanti, 1 кг",
                        "uk": "Цукерки Малинова спокуса в глазурі Amanti 1 кг 1 кг"
                      },
                      "sku": "202-1000-ART",
                      "price": "329 грн",
                      "base_price": "395 грн",
                      "quantity": 2
                    }
                  ],
                  "status": "received"
                },
                {
                  "id": 438605417,
                  "date_created": "2026-11-07T14:31:07.812641+00:00",
                  "client_first_name": "Алла",
                  "client_last_name": "Підмогильна",
                  "phone": "+380930902543",
                  "delivery_option": {
                    "id": 19348317,
                    "name": "Нова Пошта"
                  },
                  "delivery_address": "м. Сміла (Черкаська обл.), Поштомат №25830: вул. Ротондівська, 26а (маг. Фенікс)",
                  "delivery_provider_data": {
                    "provider": "nova_poshta",
                    "type": "W2P",
                    "declaration_number": null,
                    "unified_status": null,
                    "recipient_address": {
                      "city_name": "м. Сміла (Черкаська обл.)"
                    }
                  },
                  "payment_option": {
                    "id": 11257525,
                    "name": "Пром-оплата"
                  },
                  "payment_data": {
                    "type": "evopay",
                    "status": "paid"
                  },
                  "price": "1 299 грн",
                  "full_price": "1 299 грн",
                  "products": [
                    {
                      "id": 2917857564,
                      "external_id": null,
                      "name": "Дубайские конфеты Lux Choco Ассорти 1кг (≈26шт)",
                      "name_multilang": {
                        "ru": "Дубайские конфеты Lux Choco Ассорти 1кг (≈26шт)",
                        "uk": "Дубайські цукерки Lux Choco Асорті 1кг (≈26шт)"
                      },
                      "sku": "113",
                      "price": "1 299 грн",
                      "base_price": "1 299 грн",
                      "quantity": 1
                    }
                  ],
                  "status": "received"
                },
                {
                  "id": 438599515,
                  "date_created": "2026-11-07T14:00:38.931175+00:00",
                  "client_first_name": "Андрей",
                  "client_last_name": "Швачко",
                  "phone": "+380664797054",
                  "delivery_option": {
                    "id": 19348317,
                    "name": "Нова Пошта"
                  },
                  "delivery_address": "Суми",
                  "delivery_provider_data": {
                    "provider": "nova_poshta",
                    "type": "W2W",
                    "declaration_number": "20451581384448",
                    "unified_status": "on_the_way",
                    "recipient_address": {
                      "city_name": "Суми"
                    }
                  },
                  "payment_option": {
                    "id": 11257525,
                    "name": "Пром-оплата"
                  },
                  "payment_data": {
                    "type": "evopay",
                    "status": "paid"
                  },
                  "price": "299 грн",
                  "full_price": "299 грн",
                  "products": [
                    {
                      "id": 2904024345,
                      "external_id": null,
                      "name": "Конфеты Amanti Ассорти",
                      "name_multilang": {
                        "ru": "Конфеты Amanti Ассорти",
                        "uk": "Цукерки Amanti Асорті"
                      },
                      "sku": "101",
                      "price": "299 грн",
                      "base_price": "299 грн",
                      "quantity": 1
                    }
                  ],
                  "status": "received"
                }
              ]
            }
            """;

    @Test
    void mapPromOrder_shouldAccuratelyParseAllFieldsFromPromPayload() throws Exception {
        JsonNode root = objectMapper.readTree(SAMPLE_PROM_RESPONSE);
        JsonNode orders = root.get("orders");

        // 1. Перше замовлення: післяплата, знижка на товар, відділення Нової Пошти
        ExternalOrderDTO order1 = client.mapPromOrder(orders.get(0));
        assertThat(order1).isNotNull();
        assertThat(order1.externalOrderId()).isEqualTo("438645266");
        assertThat(order1.orderNumber()).isEqualTo("PROM-438645266");
        assertThat(order1.city()).isEqualTo("Чоп");
        assertThat(order1.department()).isEqualTo("№1: проспект Залізничніків, 3");
        assertThat(order1.deliveryType()).isEqualTo(DeliveryType.NOVA_POSHTA);
        assertThat(order1.paymentType()).isEqualTo(PaymentType.CASH);
        assertThat(order1.paymentStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(order1.orderStatus()).isEqualTo(OrderStatus.CONFIRMED);
        assertThat(order1.totalAmount()).isEqualByComparingTo("658");
        assertThat(order1.items()).hasSize(1);

        ExternalOrderItemDTO item1 = order1.items().get(0);
        assertThat(item1.externalId()).isEqualTo("202-1000");
        assertThat(item1.sku()).isEqualTo("202-1000-ART");
        assertThat(item1.name()).isEqualTo("Цукерки Малинова спокуса в глазурі Amanti 1 кг 1 кг");
        assertThat(item1.pricePerUnit()).isEqualByComparingTo("329");
        assertThat(item1.basePricePerUnit()).isEqualByComparingTo("395");
        assertThat(item1.quantity()).isEqualTo(2);

        // 2. Друге замовлення: Пром-оплата (paid), ціна з пробілом "1 299 грн", поштомат
        ExternalOrderDTO order2 = client.mapPromOrder(orders.get(1));
        assertThat(order2).isNotNull();
        assertThat(order2.city()).isEqualTo("м. Сміла (Черкаська обл.)");
        assertThat(order2.department()).isEqualTo("Поштомат №25830: вул. Ротондівська, 26а (маг. Фенікс)");
        assertThat(order2.paymentType()).isEqualTo(PaymentType.CARD);
        assertThat(order2.paymentStatus()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(order2.totalAmount()).isEqualByComparingTo("1299");
        assertThat(order2.items().get(0).name()).isEqualTo("Дубайські цукерки Lux Choco Асорті 1кг (≈26шт)");
        assertThat(order2.items().get(0).sku()).isEqualTo("113");

        // 3. Третє замовлення: unified_status = "on_the_way" + declaration_number -> SHIPPED + ТТН
        ExternalOrderDTO order3 = client.mapPromOrder(orders.get(2));
        assertThat(order3).isNotNull();
        assertThat(order3.city()).isEqualTo("Суми");
        assertThat(order3.department()).isEqualTo("ТТН: 20451581384448");
        assertThat(order3.orderStatus()).isEqualTo(OrderStatus.SHIPPED);
        assertThat(order3.paymentStatus()).isEqualTo(PaymentStatus.SUCCESS);
    }
}

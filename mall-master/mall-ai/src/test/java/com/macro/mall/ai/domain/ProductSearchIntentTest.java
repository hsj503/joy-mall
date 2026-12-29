package com.macro.mall.ai.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProductSearchIntentTest {
    @Test
    void modelAndCategoryMustBothMatch() {
        ProductSearchIntent accessory = ProductSearchIntent.parse("iPhone 17 手机壳");
        ProductSearchIntent phone = ProductSearchIntent.parse("想买 iPhone 17 手机");
        RecallItem device = item("Apple iPhone 17 256GB 智能手机", 5999);
        RecallItem phoneCase = item("iPhone 17 手机壳", 99);
        assertTrue(accessory.matches(phoneCase));
        assertFalse(accessory.matches(device));
        assertFalse(accessory.matches(item("iPhone 17e 手机壳", 99)));
        assertTrue(phone.matches(device));
        assertFalse(phone.matches(phoneCase));
        assertFalse(ProductSearchIntent.parse("手机").matches(phoneCase));
    }

    @Test
    void englishModelStillIdentifiesAPhoneUnlessTheProductIsAnAccessory() {
        ProductSearchIntent intent = ProductSearchIntent.parse("iPhone 17e，这款手机怎样？");
        RecallItem product = item("Apple iPhone 17e", 4499);
        assertTrue(intent.matches(product));
        assertFalse(intent.matches(item("iPhone 17e Case", 100)));
        product.setCategoryName("手机壳");
        assertFalse(intent.matches(product));
        assertTrue(ProductSearchIntent.parse("iPhone 17e 手机壳").matches(product));
    }

    @Test
    void explicitLowerBoundNeverBecomesAnUpperBound() {
        for (String query : List.of("预算2000元以上", "2000 元起", "至少2000元", "不低于 2000")) {
            ProductSearchIntent intent = ProductSearchIntent.parse(query);
            assertTrue(intent.hasModelOrBudget(), query);
            assertEquals(BigDecimal.valueOf(2000), intent.minPrice(), query);
            assertNull(intent.maxPrice(), query);
            assertFalse(intent.matches(item("手机", 1999)), query);
            assertTrue(intent.matches(item("手机", 2000)), query);
            assertTrue(intent.matches(item("手机", 2999)), query);
        }
    }

    @Test
    void priceRangeIncludesBothEndpointsAndPreservesTheModel() {
        for (String query : List.of("预算3000到5000元", "3000 元至 5000 元", "预算 3000-5000", "3000元以上，5000元以内")) {
            ProductSearchIntent intent = ProductSearchIntent.parse("iPhone 17e " + query);
            assertEquals(BigDecimal.valueOf(3000), intent.minPrice(), query);
            assertEquals(BigDecimal.valueOf(5000), intent.maxPrice(), query);
            assertFalse(intent.matches(item("iPhone 17e", 2999)), query);
            assertTrue(intent.matches(item("iPhone 17e", 3000)), query);
            assertTrue(intent.matches(item("iPhone 17e", 5000)), query);
            assertFalse(intent.matches(item("iPhone 17e", 5001)), query);
            assertFalse(intent.matches(item("iPhone 17", 4000)), query);
        }
    }

    private static RecallItem item(String name, int price) {
        return RecallItem.builder().name(name).price(BigDecimal.valueOf(price)).build();
    }
}

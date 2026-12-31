package com.macro.mall.ai.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PriceRangeTest {
    @ParameterizedTest
    @CsvSource({
            "五千到六千的手机,5000,6000",
            "3 到 5 千元的平板,3000,5000",
            "预算7000元，手机5000起,5000,7000",
            "预算 1.2 万以内，至少八千,8000,12000",
            "三千五百元以上六千以内,3500,6000",
            "一万二以内的电脑,,12000",
            "一万元以内的笔记本,,10000",
            "两千块以下,,2000",
            "不到六千的手机,,5999.99",
            "高于2999元且低于5000,2999.01,4999.99",
            "价格不超过 999.99 元,,999.99",
            "不低于五千零五十,5050,",
            "预算2000元以上,2000,",
            "￥4500,,4500",
            "预算 3000-5000 元,3000,5000",
            "预算 0.8万,,8000"
    })
    void parsesBoundsInYuan(String query, String min, String max) {
        PriceRange result = PriceRange.parse(query);
        assertEquals(min == null ? null : new BigDecimal(min), result.min());
        assertEquals(max == null ? null : new BigDecimal(max), result.max());
    }

    @ParameterizedTest
    @ValueSource(strings = {"iPhone 17 Pro 1TB", "Wi-Fi 7", "6.9 英寸", "11-13寸平板",
            "至少 512GB", "不超过13英寸", "一台 100 瓦快充手机", "5000mAh 以上", "至少五千毫安",
            "两块电池", "MacBook M5 Pro", "一千克以内", "大约三千元左右", "买一块智能手表", "换一块平板"})
    void leavesModelsAndNonMonetaryUnitsAlone(String query) {
        assertEquals(new PriceRange(null, null, query), PriceRange.parse(query));
    }

    @Test
    void removesOnlyThePriceWhenLookingForModelNames() {
        PriceRange result = PriceRange.parse("iPhone 17e 256GB 预算四千到五千元 6.1 英寸");
        assertEquals(BigDecimal.valueOf(4000), result.min());
        assertEquals(BigDecimal.valueOf(5000), result.max());
        assertTrue(result.remaining().contains("iPhone 17e 256GB"));
        assertTrue(result.remaining().contains("6.1 英寸"));
        assertFalse(result.remaining().contains("四千"));
    }
}

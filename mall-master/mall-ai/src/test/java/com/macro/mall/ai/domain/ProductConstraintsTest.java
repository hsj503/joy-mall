package com.macro.mall.ai.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class ProductConstraintsTest {
    private static RecallItem product(String name, String description) {
        return RecallItem.builder().name(name).subTitle(description).price(BigDecimal.valueOf(3899)).build();
    }

    @Test
    void requireTheRequestedBrandEvenWhenAnotherPhoneFitsTheBudget() {
        var huawei = product("华为 Pura 90 256GB 手机", "可搭配苹果配件");
        assertFalse(ProductSearchIntent.parse("四千以内的苹果手机").matches(huawei));
        assertFalse(ProductSearchIntent.parse("三星 Galaxy 系列手机").matches(huawei));
        assertTrue(ProductSearchIntent.parse("HUAWEI手机 预算四千元").matches(huawei));
        assertFalse(ProductSearchIntent.parse("华为平板").matches(product("Apple iPad 平板电脑", "华为手机可用")));
    }

    @Test
    void distinguishExplicitCapacityFromPriceAndMemory() {
        var phone = product("Apple iPhone 17 Pro 256GB 智能手机", "8GB 运行内存");
        assertFalse(ProductSearchIntent.parse("iPhone 17 Pro 1TB 版").matches(phone));
        assertTrue(ProductSearchIntent.parse("256G 的苹果手机").matches(phone));
        assertTrue(ProductSearchIntent.parse("5G 256GB 手机").matches(phone));
        assertFalse(ProductSearchIntent.parse("5G 128GB 手机").matches(phone));
        assertFalse(ProductSearchIntent.parse("128G 的苹果手机").matches(phone));
        assertFalse(ProductSearchIntent.parse("8GB 手机").matches(phone));
        assertFalse(ProductSearchIntent.parse("16 寸 iPad").matches(product("iPad 11英寸 平板电脑", "外接16寸屏")));
    }

    @Test
    void accessoryAndCompatibleDeviceAreDifferentPurchases() {
        var phone = product("Apple iPhone Air 256GB 手机", "");
        var cover = product("iPhone Air 透明保护壳", "");
        assertFalse(ProductSearchIntent.parse("给 iPhone Air 买个透明保护壳").matches(phone));
        assertTrue(ProductSearchIntent.parse("iPhone Air 保护壳").matches(cover));
        assertFalse(ProductSearchIntent.parse("iPhone Air").matches(cover));
        var tablet = product("iPad Air 11英寸 平板电脑", "支持 Apple Pencil Pro");
        assertFalse(ProductSearchIntent.parse("单买 Apple Pencil Pro").matches(tablet));
        assertFalse(ProductSearchIntent.parse("给 iPad 买一支 Apple Pencil Pro").matches(tablet));
        assertTrue(ProductSearchIntent.parse("支持 Apple Pencil Pro 的 iPad").matches(tablet));
        assertTrue(ProductSearchIntent.parse("想买能用 Apple Pencil Pro 的平板").matches(tablet));
        assertFalse(ProductSearchIntent.parse("iPhone 17 手机").matches(product("iPhone 17 钢化膜", "")));
    }

    @Test
    void featuresMustNotMatchAnotherNumberOrStorageField() {
        var phone = product("Pixel 9 手机 128GB", "8GB 运行内存，支持 100 瓦快充");
        assertFalse(ProductSearchIntent.parse("Pixel 8 手机").matches(phone));
        assertTrue(ProductSearchIntent.parse("Pixel 9 手机").matches(phone));
        assertFalse(ProductSearchIntent.parse("10 瓦快充手机").matches(phone));
        assertTrue(ProductSearchIntent.parse("8GB 运行内存的手机").matches(phone));
        assertFalse(ProductSearchIntent.parse("8GB 手机").matches(phone));
    }

    @Test
    void verifiesOptionsOfASingleSkuAndPrefersThemOverTheTitle() {
        var phone = product("旗舰手机 256GB", "");
        phone.setSkuSpecs("""
                ["invalid", [{"key":"颜色","value":"红色"},{"key":"容量","value":"128G"}],
                 [{"key":"颜色","value":"黑色"},{"key":"容量","value":"256G"}]]
                """);
        assertFalse(ProductSearchIntent.parse("红色 256GB 手机").matches(phone));
        assertTrue(ProductSearchIntent.parse("黑色 256G 手机").matches(phone));
        assertTrue(ProductSearchIntent.parse("红色 128GB 手机").matches(phone));
        phone.setSkuSpecs("invalid");
        assertFalse(ProductSearchIntent.parse("红色 256GB 手机").matches(phone));
        assertTrue(ProductSearchIntent.parse("手机").matches(phone));
    }

    @Test
    void distinguishModelFamilyChipAndSize() {
        var laptop = product("Apple MacBook Pro 14英寸 M5 Pro 笔记本电脑", "1TB");
        assertTrue(ProductSearchIntent.parse("MacBook Pro M5 Pro").matches(laptop));
        assertFalse(ProductSearchIntent.parse("MacBook Air").matches(laptop));
        assertFalse(ProductSearchIntent.parse("MacBook Pro 16英寸").matches(laptop));
        assertFalse(ProductSearchIntent.parse("MacBook Pro M4").matches(laptop));
        assertTrue(ProductSearchIntent.parse("iPad Air M4 有哪些尺寸").matches(product("iPad Air 13英寸 M4 平板电脑", "")));
        assertTrue(ProductSearchIntent.parse("畅享90 Plus 128G").matches(product("华为 畅享 90 Plus 128GB 手机", "")));
        assertFalse(ProductSearchIntent.parse("畅享90 Plus").matches(product("华为 畅享 90 128GB 手机", "")));
    }

    @Test
    void subjectCanFollowThePeripheralOrUseCase() {
        var laptop = product("笔记本电脑", "具有 SDXC 卡槽和 HDMI");
        assertTrue(ProductSearchIntent.parse("相机照片要读SDXC卡，想买台笔记本").matches(laptop));
        assertTrue(ProductSearchIntent.parse("笔记本接电视需要 HDMI").matches(laptop));
        assertFalse(ProductSearchIntent.parse("读 SDXC 的笔记本").matches(product("笔记本电脑", "高清屏")));
        assertTrue(ProductSearchIntent.parse("要能连 Wi-Fi 7 的手机").matches(product("畅享 90 手机", "支持 Wi-Fi 7")));
        assertFalse(ProductSearchIntent.parse("要有 Wi-Fi 7 的手机").matches(product("智能手机", "支持 Wi-Fi 6")));
    }
}

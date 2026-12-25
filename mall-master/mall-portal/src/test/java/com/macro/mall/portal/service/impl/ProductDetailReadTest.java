package com.macro.mall.portal.service.impl;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.macro.mall.common.service.RedisService;
import com.macro.mall.mapper.*;
import com.macro.mall.model.PmsProduct;
import com.macro.mall.model.PmsSkuStock;
import com.macro.mall.portal.dao.PortalProductDao;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProductDetailReadTest {
    @Mock PmsProductMapper products;
    @Mock PmsBrandMapper brands;
    @Mock PmsProductAttributeMapper attributes;
    @Mock PmsSkuStockMapper stocks;
    @Mock PortalProductDao coupons;
    @InjectMocks PmsPortalProductServiceImpl service;

    @Test
    void onlyMetadataIsSharedAcrossRequests() {
        RedisService redis = mock(RedisService.class);
        when(redis.acquireLock(anyString(), anyString(), anyLong())).thenReturn(true);
        var cache = new SeckillCacheServiceImpl(redis, Caffeine.newBuilder().build());
        ReflectionTestUtils.setField(service, "cacheService", cache);
        PmsProduct product = new PmsProduct();
        product.setId(7L);
        product.setBrandId(8L);
        product.setProductAttributeCategoryId(9L);
        product.setPromotionType(0);
        when(products.selectByPrimaryKey(7L)).thenReturn(product);
        PmsSkuStock first = new PmsSkuStock();
        first.setStock(2);
        PmsSkuStock next = new PmsSkuStock();
        next.setStock(1);
        when(stocks.selectByExample(any())).thenReturn(List.of(first)).thenReturn(List.of(next));

        var before = service.detail(7L);
        var after = service.detail(7L);
        assertNotSame(before, after);
        assertEquals(2, before.getSkuStockList().get(0).getStock());
        assertEquals(1, after.getSkuStockList().get(0).getStock());
        verify(products, times(2)).selectByPrimaryKey(7L);
        verify(coupons, times(2)).getAvailableCouponList(7L, null);
        verify(brands).selectByPrimaryKey(8L);
        verify(attributes).selectByExample(any());
    }
}

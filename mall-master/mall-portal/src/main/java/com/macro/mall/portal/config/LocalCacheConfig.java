package com.macro.mall.portal.config;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.TimeUnit;

/**
 * 本地缓存配置：Caffeine 商品详情多级缓存。
 */
@Configuration
public class LocalCacheConfig {

    @Bean
    public Cache<String, Object> productDetailLocalCache(
            @Value("${mall.cache.product-detail.max-size:1000}") int maxSize,
            @Value("${mall.cache.product-detail.expire-seconds:5}") int expireSeconds) {
        return Caffeine.newBuilder()
                .maximumSize(maxSize)
                .expireAfterWrite(expireSeconds, TimeUnit.SECONDS)
                .build();
    }
}

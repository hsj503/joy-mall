package com.macro.mall.search.config;

import com.macro.mall.common.config.BaseRedisConfig;
import org.springframework.context.annotation.Configuration;

/**
 * mall-search 的 Redis 基础配置。
 *
 * <p>mall-search 扫描 {@code com.macro.mall} 根包，会加载 mall-common 的
 * 限流/幂等切面（依赖 {@code RedisService}）；但本模块不依赖 mall-security，
 * 因此需要沿用工程既有的 {@link BaseRedisConfig} 提供同一组 Redis Bean，
 * 保证模块可独立启动。此配置不新增中间件，也不改变现有切面逻辑。</p>
 */
@Configuration
public class SearchRedisConfig extends BaseRedisConfig {
}

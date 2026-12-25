package com.macro.mall.common.redis;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.PropertyAccessor;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.jsontype.impl.LaissezFaireSubTypeValidator;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.serializer.Jackson2JsonRedisSerializer;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 验证 BaseRedisConfig 实际使用的 Jackson 序列化器对数值/字符串的编码结果。
 *
 * <p>该行为决定 seckill_deduct.lua 中 DECRBY 在生产配置下能否直接工作：
 * - Integer 库存被编码为纯数字（如 5），DECRBY 正常；
 * - String 库存被编码为带引号字符串（如 "5"），parse_int 可解析但 DECRBY 会报错。
 * 因此预热库存必须以 Integer/Long 写入，不能写字符串。</p>
 */
class RedisValueEncodingTest {

    private Jackson2JsonRedisSerializer<Object> serializer() {
        ObjectMapper objectMapper = new ObjectMapper();
        objectMapper.setVisibility(PropertyAccessor.ALL, JsonAutoDetect.Visibility.ANY);
        objectMapper.activateDefaultTyping(LaissezFaireSubTypeValidator.instance,
                ObjectMapper.DefaultTyping.NON_FINAL);
        return new Jackson2JsonRedisSerializer<>(objectMapper, Object.class);
    }

    @Test
    void integerValueIsEncodedAsPlainNumber() {
        assertEquals("5", new String(serializer().serialize(5), StandardCharsets.UTF_8));
    }

    @Test
    void stringValueIsEncodedWithQuotes() {
        assertEquals("\"5\"", new String(serializer().serialize("5"), StandardCharsets.UTF_8));
    }
}

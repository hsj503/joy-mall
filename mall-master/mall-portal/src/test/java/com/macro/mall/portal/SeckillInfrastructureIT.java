package com.macro.mall.portal;

import com.macro.mall.common.redis.LuaScriptLoader;
import com.macro.mall.common.service.RedisService;
import com.macro.mall.portal.mq.SeckillPublisher;
import com.macro.mall.model.PmsProductAttribute;
import com.macro.mall.portal.domain.ProductMetadata;

import java.util.ArrayList;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Explicit infrastructure check. Only touches test-owned keys and an anonymous queue. */
@SpringBootTest(properties = {"spring.rabbitmq.listener.simple.auto-startup=false", "mall.reconcile.enabled=false",
        "spring.data.redis.host=127.0.0.1", "spring.data.redis.timeout=5s"})
class SeckillInfrastructureIT {
    @Autowired RedisService redis;
    @Autowired LuaScriptLoader scripts;
    @Autowired SeckillPublisher publisher;
    @Autowired RabbitTemplate rabbit;
    @Autowired AmqpAdmin admin;

    @Test
    void compensateOnceAndAllowRetryWithActualSerialization() {
        String prefix = "mall:test:" + UUID.randomUUID();
        String stock = prefix + ":stock";
        String user = prefix + ":user";
        var keys = List.of(stock, user);
        String deduct = scripts.getScript(LuaScriptLoader.SECKILL_DEDUCT);
        String cancel = scripts.getScript(LuaScriptLoader.SECKILL_CANCEL_RESERVATION);
        try {
            redis.set(stock, "2");
            assertEquals(1L, redis.executeLua(deduct, keys, "17", 1));
            assertEquals(1L, redis.executeLua(cancel, keys, "17"));
            assertEquals(0L, redis.executeLua(cancel, keys, "17"));
            assertEquals("2", redis.get(stock).toString());
            assertEquals(1L, redis.executeLua(deduct, keys, "17", 1));
            assertEquals(-1L, redis.executeLua(deduct, keys, "17", 1));
        } finally {
            redis.del(stock);
            redis.del(user);
        }
    }

    @Test
    void metadataRoundTripsWithConfiguredSerializer() {
        String key = "mall:test:" + UUID.randomUUID();
        ProductMetadata metadata = new ProductMetadata();
        var attributes = new ArrayList<PmsProductAttribute>();
        var attribute = new PmsProductAttribute();
        attribute.setId(7L);
        attributes.add(attribute);
        metadata.setProductAttributeList(attributes);
        try {
            redis.set(key, metadata, 30);
            var restored = assertInstanceOf(ProductMetadata.class, redis.get(key));
            assertEquals(7L, restored.getProductAttributeList().get(0).getId());
        } finally {
            redis.del(key);
        }
    }

    @Test
    void confirmRoutedAndRejectUnroutable() {
        var queue = admin.declareQueue();
        assertNotNull(queue);
        try {
            publisher.publish("", queue.getName(), "probe");
            assertEquals("probe", rabbit.receiveAndConvert(queue.getName(), 2000));
            assertThrows(SeckillPublisher.Undelivered.class,
                    () -> publisher.publish("", "mall.test." + UUID.randomUUID(), "probe"));
        } finally {
            admin.deleteQueue(queue.getName());
        }
    }
}

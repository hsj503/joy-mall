package com.macro.mall.portal.mq;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.portal.mapper.SeckillOrderMapper;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.retry.annotation.EnableRetry;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.SimpleTransactionStatus;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

/** Exercise the actual retry/transaction advice order without publishing to a business queue. */
class SeckillDeliveryTransactionTest {
    @Configuration
    @EnableRetry
    @EnableTransactionManagement
    static class Advice {}

    @Test
    void eachAttemptGetsItsOwnTransactionAndExhaustionPropagates() {
        var tx = mock(PlatformTransactionManager.class);
        var orders = mock(SeckillOrderMapper.class);
        var publisher = mock(SeckillPublisher.class);
        when(tx.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
        when(orders.insertIgnore(any())).thenReturn(1);
        doThrow(new IllegalStateException("no confirm")).doNothing()
                .doThrow(new IllegalStateException("unavailable"))
                .when(publisher).publish(anyString(), anyString(), anyString());
        try (var ctx = new AnnotationConfigApplicationContext()) {
            ctx.register(Advice.class);
            ctx.registerBean(PlatformTransactionManager.class, () -> tx);
            ctx.registerBean(SeckillOrderConsumer.class,
                    () -> new SeckillOrderConsumer(orders, new ObjectMapper(), publisher));
            ctx.refresh();
            var consumer = ctx.getBean(SeckillOrderConsumer.class);
            String body = """
                    {"activityId":1,"memberId":2,"orderNo":"SK1","skuId":3,"seckillPrice":9}
                    """;
            consumer.consume(body);
            var sequence = inOrder(tx);
            sequence.verify(tx).getTransaction(any());
            sequence.verify(tx).rollback(any(TransactionStatus.class));
            sequence.verify(tx).getTransaction(any());
            sequence.verify(tx).commit(any(TransactionStatus.class));
            assertThrows(IllegalStateException.class, () -> consumer.consume(body));
            verify(tx, times(4)).rollback(any());
            verify(tx, times(1)).commit(any());
        }
    }
}

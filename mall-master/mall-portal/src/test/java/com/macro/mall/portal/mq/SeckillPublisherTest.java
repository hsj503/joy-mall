package com.macro.mall.portal.mq;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SeckillPublisherTest {
    private final RabbitTemplate template = mock(RabbitTemplate.class);
    private final SeckillPublisher publisher = new SeckillPublisher(template, 50);

    private void confirm(boolean ack, boolean returned) {
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(3);
            if (returned) {
                correlation.setReturned(mock(ReturnedMessage.class));
            }
            correlation.getFuture().complete(new CorrelationData.Confirm(ack, null));
            return null;
        }).when(template).convertAndSend(eq("exchange"), eq("route"), eq("message"), any(CorrelationData.class));
    }

    @Test
    void ackAndReturnMeansUndelivered() {
        confirm(true, true);
        assertThrows(SeckillPublisher.Undelivered.class, () -> publisher.publish("exchange", "route", "message"));
    }

    @Test
    void ackWithoutReturnSucceeds() {
        confirm(true, false);
        assertDoesNotThrow(() -> publisher.publish("exchange", "route", "message"));
    }

    @Test
    void timeoutAndNegativeConfirmAreUncertain() {
        assertThrows(IllegalStateException.class, () -> publisher.publish("exchange", "route", "message"));
        confirm(false, false);
        assertThrows(IllegalStateException.class, () -> publisher.publish("exchange", "route", "message"));
    }
}

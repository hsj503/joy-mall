package com.macro.mall.common.log;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import org.aspectj.lang.ProceedingJoinPoint;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class WebLogAspectTest {
    @Test
    void disabledLoggingSkipsRequestMetadataAndPreservesBusinessOutcome() throws Throwable {
        Logger logger = (Logger) LoggerFactory.getLogger(WebLogAspect.class);
        Level original = logger.getLevel();
        try {
            logger.setLevel(Level.WARN);
            var aspect = new WebLogAspect();
            var call = mock(ProceedingJoinPoint.class);
            Object response = new Object();
            var failure = new IllegalStateException("business failure");
            when(call.proceed()).thenReturn(response).thenThrow(failure);
            assertSame(response, aspect.doAround(call));
            assertSame(failure, assertThrows(IllegalStateException.class, () -> aspect.doAround(call)));
            verify(call, times(2)).proceed();
            verifyNoMoreInteractions(call);
        } finally {
            logger.setLevel(original);
        }
    }
}

package com.leego.analysis.observability;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.slf4j.LoggerFactory;

/** 冻结事件 MDC，便于断言作用域关闭后的日志。 */
public final class CapturingLogAppender extends ListAppender<ILoggingEvent> implements AutoCloseable {
    private final Logger logger;

    public CapturingLogAppender(Class<?> type) {
        logger = (Logger) LoggerFactory.getLogger(type);
        start();
        logger.addAppender(this);
    }

    @Override
    protected void append(ILoggingEvent event) {
        event.prepareForDeferredProcessing();
        super.append(event);
    }

    @Override
    public void close() {
        logger.detachAppender(this);
        stop();
    }
}

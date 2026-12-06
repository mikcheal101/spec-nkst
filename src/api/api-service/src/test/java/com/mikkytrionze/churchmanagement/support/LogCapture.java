package com.mikkytrionze.churchmanagement.support;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.util.stream.Collectors;
import org.slf4j.LoggerFactory;

/**
 * Captures log events for one logger for the duration of a test (HYG-US3-LEAK negative
 * tests). Attach, run the request, then assert on {@link #loggedText()}.
 */
public final class LogCapture implements AutoCloseable {

    private final Logger logger;
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

    public LogCapture(Class<?> loggedClass) {
        this.logger = (Logger) LoggerFactory.getLogger(loggedClass);
        appender.start();
        logger.addAppender(appender);
    }

    public String loggedText() {
        return appender.list.stream()
                .map(event -> String.valueOf(event.getFormattedMessage()))
                .collect(Collectors.joining("\n"));
    }

    @Override
    public void close() {
        logger.detachAppender(appender);
        appender.stop();
    }
}

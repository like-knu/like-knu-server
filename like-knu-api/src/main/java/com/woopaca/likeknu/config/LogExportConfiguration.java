package com.woopaca.likeknu.config;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.instrumentation.logback.appender.v1_0.OpenTelemetryAppender;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;

/**
 * 로그를 Grafana Cloud로 보낸다. 전송 주소를 넣은 환경에서만 켜진다.
 * 이 설정이 만들어지기 전의 시작 로그는 보내지 않으며, 서버의 로그 파일에만 남는다.
 */
@ConditionalOnProperty("management.opentelemetry.logging.export.otlp.endpoint")
@Configuration
public class LogExportConfiguration implements InitializingBean, DisposableBean {

    private final OpenTelemetryAppender appender = new OpenTelemetryAppender();
    private final OpenTelemetry openTelemetry;

    public LogExportConfiguration(OpenTelemetry openTelemetry) {
        this.openTelemetry = openTelemetry;
    }

    @Override
    public void afterPropertiesSet() {
        appender.setName("OTLP");
        appender.setContext((LoggerContext) LoggerFactory.getILoggerFactory());
        appender.setOpenTelemetry(openTelemetry);
        appender.start();
        rootLogger().addAppender(appender);
    }

    @Override
    public void destroy() {
        rootLogger().detachAppender(appender);
        appender.stop();
    }

    private Logger rootLogger() {
        return (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
    }
}

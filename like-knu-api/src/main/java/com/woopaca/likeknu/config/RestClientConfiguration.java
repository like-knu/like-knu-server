package com.woopaca.likeknu.config;

import io.netty.channel.ChannelOption;
import io.netty.handler.timeout.ReadTimeoutHandler;
import io.netty.handler.timeout.WriteTimeoutHandler;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.client5.http.io.HttpClientConnectionManager;
import org.apache.hc.core5.util.Timeout;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.client.RestClient;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

@Configuration
public class RestClientConfiguration {

    /** 학교 홈페이지에 한꺼번에 여는 연결 수. 기본값 5개로는 질문이 몰릴 때 모자란다. */
    static final int ANNOUNCEMENT_BODY_CONNECTIONS = 10;

    @Bean
    public WebClient webClient(WebClient.Builder webClientBuilder) {
        HttpClient httpClient = HttpClient.create()
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 5_000)
                .responseTimeout(Duration.ofSeconds(10))
                .doOnConnected(connection -> connection
                        .addHandlerLast(new ReadTimeoutHandler(10, TimeUnit.SECONDS))
                        .addHandlerLast(new WriteTimeoutHandler(10, TimeUnit.SECONDS)));

        return webClientBuilder.clientConnector(new ReactorClientHttpConnector(httpClient))
                .build();
    }

    @Bean
    public HttpComponentsClientHttpRequestFactory requestFactory() {
        return createRequestFactory(PoolingHttpClientConnectionManagerBuilder.create());
    }

    /** 챗봇이 공지 원문을 기다리는 동안에도 수집이 멈추지 않도록 연결을 나눈다. */
    @Bean(defaultCandidate = false)
    public HttpComponentsClientHttpRequestFactory announcementBodyRequestFactory() {
        return createRequestFactory(PoolingHttpClientConnectionManagerBuilder.create()
                .setMaxConnPerRoute(ANNOUNCEMENT_BODY_CONNECTIONS));
    }

    private HttpComponentsClientHttpRequestFactory createRequestFactory(
            PoolingHttpClientConnectionManagerBuilder connectionManagerBuilder
    ) {
        ConnectionConfig connectionConfig = ConnectionConfig.custom()
                .setConnectTimeout(Timeout.ofSeconds(5))
                .build();

        HttpClientConnectionManager connectionManager = connectionManagerBuilder
                .setDefaultConnectionConfig(connectionConfig)
                .build();

        RequestConfig requestConfig = RequestConfig.custom()
                .setConnectionRequestTimeout(Timeout.ofSeconds(3))
                .setResponseTimeout(Timeout.ofSeconds(10))
                .build();

        CloseableHttpClient httpClient = HttpClients.custom()
                .setConnectionManager(connectionManager)
                .setDefaultRequestConfig(requestConfig)
                .disableRedirectHandling()
                .build();

        return new HttpComponentsClientHttpRequestFactory(httpClient);
    }

    @Bean
    public RestClient restClient(
            RestClient.Builder restClientBuilder, HttpComponentsClientHttpRequestFactory requestFactory
    ) {
        return restClientBuilder.requestFactory(requestFactory)
                .build();
    }

    @Bean(defaultCandidate = false)
    public RestClient announcementBodyRestClient(
            RestClient.Builder restClientBuilder,
            @Qualifier("announcementBodyRequestFactory") HttpComponentsClientHttpRequestFactory requestFactory
    ) {
        return restClientBuilder.requestFactory(requestFactory)
                .build();
    }
}

package com.woopaca.likeknu.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.orm.jpa.support.OpenEntityManagerInViewInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Spring Boot가 기본으로 켜는 open-in-view에서 챗봇만 제외한다.
 * 그대로 두면 답변이 끝날 때까지 질문마다 DB 연결을 하나씩 잡아, 질문 몇 개로 앱 전체의 연결이 바닥난다.
 */
@Configuration
public class OpenInViewConfiguration {

    @Bean
    public OpenEntityManagerInViewInterceptor openEntityManagerInViewInterceptor() {
        return new OpenEntityManagerInViewInterceptor();
    }

    @Bean
    public WebMvcConfigurer openInViewConfigurer(OpenEntityManagerInViewInterceptor interceptor) {
        return new WebMvcConfigurer() {
            @Override
            public void addInterceptors(InterceptorRegistry registry) {
                registry.addWebRequestInterceptor(interceptor).excludePathPatterns("/api/chat/**");
            }
        };
    }
}

package com.example.dms.help;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

@Configuration
public class GeminiHttpClientConfig {

    @Bean
    ClientHttpRequestFactory geminiClientHttpRequestFactory(GeminiHelpProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Math.max(properties.getConnectTimeoutMs(), 500));
        factory.setReadTimeout(Math.max(properties.getReadTimeoutMs(), 500));
        return factory;
    }
}

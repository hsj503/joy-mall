package com.macro.mall.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

/**
 * mall-admin → mall-ai 的轻量转发客户端配置。
 * mall-ai(8083) 与 mall-admin(8080) 是独立进程，JWT secret 不同、前端直连有 CORS 坑。
 * 走 admin 转发避免 JWT/CORS 问题。
 */
@Configuration
public class AiForwardConfig {

    @Bean("aiForwardRestTemplate")
    public RestTemplate aiForwardRestTemplate(
            @Value("${ai.copy.connect-timeout-ms:2000}") int connectMs,
            @Value("${ai.copy.read-timeout-ms:8000}") int readMs) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Math.max(1, connectMs));
        factory.setReadTimeout(Math.max(1, readMs));
        return new RestTemplate(factory);
    }
}

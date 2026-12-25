package com.macro.mall.portal.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

/**
 * mall-portal → mall-ai 的轻量转发客户端配置。
 *
 * <p>mall-ai(8083) 与 mall-portal(8085) 是独立进程，这里只做 HTTP 透传，
 * 不引入新的中间件/注册中心依赖。连接与读超时均小于 AI 网关 8s 上限。</p>
 */
@Configuration
public class AiForwardConfig {

    /**
     * 带显式超时的 RestTemplate，避免 mall-ai 不可用时请求长时间挂起。
     *
     * @param connectMs 连接超时（毫秒）
     * @param readMs    读超时（毫秒）
     * @return 转发用 RestTemplate
     */
    @Bean("aiForwardRestTemplate")
    public RestTemplate aiForwardRestTemplate(
            @Value("${ai.service.connect-timeout-ms:2000}") int connectMs,
            @Value("${ai.service.read-timeout-ms:8000}") int readMs) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Math.max(1, connectMs));
        factory.setReadTimeout(Math.max(1, readMs));
        return new RestTemplate(factory);
    }
}

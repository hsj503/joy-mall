package com.macro.mall.ai.config;

import com.macro.mall.ai.client.ModelClient;
import io.netty.channel.ChannelOption;
import io.netty.handler.timeout.ReadTimeoutHandler;
import io.netty.handler.timeout.WriteTimeoutHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * AI Provider HTTP 客户端配置：统一连接超时与读写超时，避免慢 Provider 拖垮网关。
 */
@Configuration
public class WebClientConfig {

    /** 对外模型调用单独配置。可选 JVM HTTPS 代理不影响本机搜索和其他内部服务。 */
    @Bean
    public ModelClient modelClient(AiProperties properties) {
        HttpClient http = HttpClient.create().disableRetry(true)
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, Math.max(1, properties.getTimeout().getConnectMs()))
                .proxyWithSystemProperties();
        WebClient web = WebClient.builder().clientConnector(new ReactorClientHttpConnector(http)).build();
        return new ModelClient(web, properties);
    }

    /**
     * 创建带超时/连接池的 WebClient。
     *
     * @param properties AI 配置
     * @return 供 DifyClient / FastGPTClient / VectorStoreClient 共用的 WebClient
     */
    @Bean("aiWebClient")
    public WebClient aiWebClient(AiProperties properties) {
        int connectMs = Math.max(1, properties.getTimeout().getConnectMs());
        int responseMs = Math.max(connectMs,
                Math.max(properties.getDify().getTimeoutMs(), properties.getFastgpt().getTimeoutMs()));
        HttpClient httpClient = HttpClient.create()
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, connectMs)
                .responseTimeout(Duration.ofMillis(responseMs))
                .doOnConnected(connection -> connection
                        .addHandlerLast(new ReadTimeoutHandler(responseMs, TimeUnit.MILLISECONDS))
                        .addHandlerLast(new WriteTimeoutHandler(responseMs, TimeUnit.MILLISECONDS)));
        return WebClient.builder()
                .clientConnector(new ReactorClientHttpConnector(httpClient))
                .build();
    }
}

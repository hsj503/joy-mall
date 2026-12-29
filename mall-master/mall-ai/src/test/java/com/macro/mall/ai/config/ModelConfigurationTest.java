package com.macro.mall.ai.config;

import com.macro.mall.ai.enums.ProviderEnum;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ModelConfigurationTest {

    @Test
    void defaultIsMockAndDifyStaysAvailable() {
        AiProperties defaults = new AiProperties();
        assertTrue(defaults.getProvider().isMockMode());
        assertFalse(defaults.getVector().isEnabled());
        assertEquals(ProviderEnum.DIFY, defaults.getModel().getProvider());
        defaults.getProvider().setMockMode(false);
        assertDoesNotThrow(defaults::checkModel);
    }

    @Test
    void vectorConfigOnlyAcceptsDedicatedLocalCollectionAndBoundedSettings() {
        AiProperties props = bind(Map.of("ai.provider.mock-mode", "false", "ai.vector.enabled", "true",
                "ai.vector.collection", "joymall_test", "ai.vector.embedding-port", "18084"));
        AiProperties.Vector vector = props.getVector();
        assertTrue(vector.isEnabled());
        assertDoesNotThrow(props::checkModel);
        vector.setCollection("other/points");
        assertThrows(IllegalArgumentException.class, props::checkModel);
        vector.setCollection("joymall_test");
        vector.setQdrantPort(65536);
        assertThrows(IllegalArgumentException.class, props::checkModel);
        vector.setQdrantPort(6333);
        vector.setMinScore(Double.NaN);
        assertThrows(IllegalArgumentException.class, props::checkModel);
        vector.setMinScore(0.5);
        vector.setTimeoutMs(0);
        assertThrows(IllegalArgumentException.class, props::checkModel);
        vector.setTimeoutMs(1500);
        vector.setSyncIntervalMs(1);
        assertThrows(IllegalArgumentException.class, props::checkModel);
    }

    @Test
    void deepSeekRequiresOnlyKeyAndDefaultsToFlash() {
        AiProperties props = bind(Map.of("ai.provider.mock-mode", "false", "ai.model.provider", "deepseek"));
        assertThrows(IllegalArgumentException.class, props::checkModel);
        props.getModel().setApiKey("dummy-unit-test");
        assertDoesNotThrow(props::checkModel);
        assertEquals("deepseek-flash", props.getModel().getName());
        assertEquals("https://api.deepseek.com", props.getModel().getBaseUrl());
        assertFalse(props.toString().contains("dummy-unit-test"));
    }

    @Test
    void customOpenAiProtocolSupportsLocalEndpointsWithoutKey() {
        AiProperties props = bind(Map.of("ai.provider.mock-mode", "false",
                "ai.model.provider", "openai-compatible", "ai.model.base-url", "http://127.0.0.1:8089/v1/",
                "ai.model.name", "local-model"));
        assertDoesNotThrow(props::checkModel);
        assertEquals(ProviderEnum.OPENAI_COMPATIBLE, props.getModel().getProvider());
        assertEquals("http://127.0.0.1:8089/v1", props.getModel().getBaseUrl());
        props.getModel().setBaseUrl("https://example.org/v1");
        assertThrows(IllegalArgumentException.class, props::checkModel);
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://example.org/v1", "https://name:pass@example.org", "https://example.org/v1?token=sample",
            "https://example.org/v1#bad", "ftp://localhost/v1", "//localhost", ""})
    void rejectsUnsafeProviderUrls(String url) {
        AiProperties.Model model = new AiProperties.Model();
        model.setProvider(ProviderEnum.OPENAI_COMPATIBLE);
        model.setBaseUrl(url);
        model.setName("example");
        model.setApiKey("dummy-unit-test");
        assertThrows(IllegalArgumentException.class, model::validate);
    }

    @Test
    void allPresetsUseHttpsAndRequireExplicitModelExceptFlash() {
        for (ProviderEnum provider : ProviderEnum.values()) {
            if (!provider.isDirectModel() || provider == ProviderEnum.OPENAI_COMPATIBLE) continue;
            AiProperties.Model model = new AiProperties.Model();
            model.setProvider(provider);
            model.setApiKey("dummy-unit-test");
            if (provider != ProviderEnum.DEEPSEEK) assertThrows(IllegalArgumentException.class, model::validate);
            model.setName("model-id");
            assertDoesNotThrow(model::validate);
            assertTrue(model.getBaseUrl().startsWith("https://"));
            assertEquals(provider, ProviderEnum.fromCode(provider.getCode()));
        }
    }

    private static AiProperties bind(Map<String, String> config) {
        return new Binder(new MapConfigurationPropertySource(config)).bind("ai", AiProperties.class).get();
    }
}

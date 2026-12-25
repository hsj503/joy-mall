package com.macro.mall.ai.controller;

import com.macro.mall.ai.domain.AiCopyResponse;
import com.macro.mall.ai.service.AiCopyService;
import com.macro.mall.common.constant.AiInternalHeaders;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AiCopyAuthTest {
    private final AiCopyService service = mock(AiCopyService.class);

    private MockMvc endpoint(String key) {
        return MockMvcBuilders.standaloneSetup(new AiCopyController(service, key)).build();
    }

    private MockHttpServletRequestBuilder request() {
        return post("/ai/copy").contentType("application/json")
                .content("{\"skuId\":1,\"type\":\"title\"}");
    }

    @Test
    void rejectBeforeProviderEvenWhenServerKeyIsBlank() throws Exception {
        MockMvc mvc = endpoint(UUID.randomUUID().toString());
        mvc.perform(request()).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value(401));
        mvc.perform(request().header(AiInternalHeaders.COPY_KEY, "wrong")).andExpect(status().isUnauthorized());
        endpoint(" ").perform(request().header(AiInternalHeaders.COPY_KEY, " ")).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    void validServiceKeyPreservesPayload() throws Exception {
        String key = UUID.randomUUID().toString();
        when(service.generateCopy(any())).thenReturn(new AiCopyResponse("sample", "mock", false, "provider", true));
        endpoint(key).perform(request().header(AiInternalHeaders.COPY_KEY, key))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.text").value("sample"));
    }
}

package com.macro.mall.admin.controller;

import com.macro.mall.common.constant.AiInternalHeaders;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class AiCopyAdminControllerTest {
    @Test
    void sendsServerKeyAndUnwrapsOnlyValidResponses() {
        RestTemplate client = new RestTemplate();
        var server = MockRestServiceServer.bindTo(client).build();
        var controller = new AiCopyAdminController(client);
        String key = UUID.randomUUID().toString();
        ReflectionTestUtils.setField(controller, "aiBaseUrl", "http://localhost:8083");
        ReflectionTestUtils.setField(controller, "copyKey", "");
        assertEquals(true, controller.copy(Map.of()).getData().get("degraded"));
        ReflectionTestUtils.setField(controller, "copyKey", key);
        server.expect(requestTo("http://localhost:8083/ai/copy")).andExpect(header(AiInternalHeaders.COPY_KEY, key))
                .andRespond(withSuccess("{\"code\":200,\"data\":{\"text\":\"ok\"}}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://localhost:8083/ai/copy")).andRespond(withUnauthorizedRequest());
        assertEquals("ok", controller.copy(Map.of()).getData().get("text"));
        assertEquals(true, controller.copy(Map.of()).getData().get("degraded"));
        server.verify();
    }
}

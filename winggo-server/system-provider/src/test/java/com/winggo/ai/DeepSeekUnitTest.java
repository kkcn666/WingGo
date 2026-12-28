package com.winggo.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;
import java.io.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SuppressWarnings("unchecked")
class DeepSeekUnitTest {
    private final HttpClient http = mock(HttpClient.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final DeepSeek client = new DeepSeek(new ObjectMapper(), redis, http, "test-only");
    private final List<String> events = new ArrayList<>();

    @AfterEach void cleanup() { client.stop(); }

    private DeepSeek.Generation send() throws IOException {
        return client.generate(5,"CUSTOMER",List.of(),"如何开始？",(type,text)->events.add(type+text));
    }
    private void upstream(int code,String body) throws Exception {
        HttpResponse<InputStream> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(code);
        when(response.body()).thenReturn(new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8)));
        when(http.send(any(),any(HttpResponse.BodyHandler.class))).thenReturn(response);
        when(redis.execute(any(RedisScript.class),anyList(),any(Object[].class))).thenReturn(0L);
        when(redis.opsForValue()).thenReturn(mock(ValueOperations.class));
    }

    @Test void streamAndUsage() throws Exception {
        upstream(200,"""
                data: {"choices":[{"delta":{"reasoning_content":"private","content":"你"}}]}

                data: {"choices":[{"delta":{"content":"好"}}]}

                data: {"choices":[],"usage":{"total_tokens":32}}

                data: [DONE]
                """);
        var result=send();
        assertEquals("CLOUD",result.state());
        assertEquals("你好",result.text());
        assertEquals(32,result.tokens());
        assertEquals(List.of("delta你","delta好"),events);
    }

    @Test void noRetryAndNoLeakedProviderBody() throws Exception {
        upstream(429,"private diagnostics");
        var result=send();
        assertEquals("HTTP_429",result.state());
        assertNull(result.tokens());
        assertFalse(result.text().contains("private"));
        verify(http,times(1)).send(any(),any());
    }

    @Test void missingUsageStaysUnknown() throws Exception {
        upstream(200,"data: {\"choices\":[{\"delta\":{\"content\":\"partial\"}}]}\n");
        assertEquals("NETWORK",send().state());
    }

    @Test void limitAndBudgetFailClosed() throws Exception {
        when(redis.execute(any(RedisScript.class),anyList(),any(Object[].class))).thenReturn(1L,2L,3L);
        for(int i=0;i<3;i++) assertEquals("LIMIT",send().state());
        verifyNoInteractions(http);
    }

    @Test void noMeterNoCharge() throws Exception {
        when(redis.execute(any(RedisScript.class),anyList(),any(Object[].class))).thenThrow(new IllegalStateException());
        assertEquals("METER_OFFLINE",send().state());
        verifyNoInteractions(http);
    }

    @Test void protectSensitivePrompts() {
        for(String s: List.of("电话 13800000000","姓名：示例","宿舍A栋","Bearer test","密钥","a@example.org","账号密码"))
            assertTrue(DeepSeek.sensitive(s));
        assertFalse(DeepSeek.sensitive("如何向顾客解释模拟飞行？"));
    }
}

package com.macro.mall.common.redis;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 验证 LuaScriptLoader 能从 classpath 正确加载并缓存两个脚本。
 */
class LuaScriptLoaderTest {

    private final LuaScriptLoader luaScriptLoader = new LuaScriptLoader();

    @Test
    void shouldLoadSeckillDeductScript() {
        String script = luaScriptLoader.getScript(LuaScriptLoader.SECKILL_DEDUCT);
        assertTrue(script.contains("SISMEMBER"));
        assertTrue(script.contains("DECRBY"));
        assertTrue(script.contains("SADD"));
        assertTrue(script.contains("return 1"));
    }

    @Test
    void shouldLoadRateLimitScript() {
        String script = luaScriptLoader.getScript(LuaScriptLoader.RATE_LIMIT + ".lua");
        assertTrue(script.contains("INCR"));
        assertTrue(script.contains("EXPIRE"));
        assertTrue(script.contains("TTL"));
    }

    @Test
    void shouldCacheScriptInstance() {
        String first = luaScriptLoader.getScript(LuaScriptLoader.SECKILL_DEDUCT);
        String second = luaScriptLoader.getScript("lua/seckill_deduct.lua");
        assertSame(first, second);
        assertEquals(first, luaScriptLoader.getScript("SECKILL_DEDUCT".toLowerCase()));
    }

    @Test
    void shouldRejectInvalidScriptName() {
        assertThrows(IllegalArgumentException.class, () -> luaScriptLoader.getScript(" "));
        assertThrows(IllegalArgumentException.class, () -> luaScriptLoader.getScript("../secret"));
        assertThrows(IllegalStateException.class, () -> luaScriptLoader.getScript("not_exists"));
    }
}

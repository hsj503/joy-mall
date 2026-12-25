package com.macro.mall.common.redis;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lua 脚本加载器：从 classpath:lua/ 下读取脚本并缓存，避免每次调用重复读文件。
 * 设计文档约定见 docs/design-ab.md §2.2。
 */
@Component
public class LuaScriptLoader {

    /** 秒杀原子预扣脚本名称 */
    public static final String SECKILL_DEDUCT = "seckill_deduct";
    /** 秒杀库存回补脚本名称 */
    public static final String SECKILL_RESTOCK = "seckill_restock";
    public static final String SECKILL_CANCEL_RESERVATION = "seckill_cancel_reservation";
    /** 固定窗口限流脚本名称 */
    public static final String RATE_LIMIT = "rate_limit";

    private static final String LUA_DIR = "lua/";
    private static final String LUA_SUFFIX = ".lua";

    private final Map<String, String> scriptCache = new ConcurrentHashMap<>();

    /**
     * 获取脚本内容，首次访问时从 classpath 加载并缓存。
     *
     * @param scriptName 脚本名，可带或不带 .lua 后缀，例如 seckill_deduct
     * @return UTF-8 脚本内容
     * @throws IllegalArgumentException 脚本名为空或非法
     * @throws IllegalStateException    脚本不存在或读取失败
     */
    public String getScript(String scriptName) {
        if (scriptName == null || scriptName.trim().isEmpty()) {
            throw new IllegalArgumentException("Lua脚本名称不能为空");
        }
        String normalized = normalize(scriptName);
        return scriptCache.computeIfAbsent(normalized, this::loadFromClasspath);
    }

    /** 清空缓存，脚本文件内容变更后可手动刷新 */
    public void clearCache() {
        scriptCache.clear();
    }

    private static String normalize(String scriptName) {
        String value = scriptName.trim().replace('\\', '/');
        if (value.contains("..")) {
            throw new IllegalArgumentException("非法Lua脚本名称: " + scriptName);
        }
        int lastSlash = value.lastIndexOf('/');
        String simpleName = lastSlash >= 0 ? value.substring(lastSlash + 1) : value;
        if (simpleName.toLowerCase().endsWith(LUA_SUFFIX)) {
            simpleName = simpleName.substring(0, simpleName.length() - LUA_SUFFIX.length());
        }
        if (simpleName.isEmpty() || simpleName.contains("..")) {
            throw new IllegalArgumentException("非法Lua脚本名称: " + scriptName);
        }
        return simpleName;
    }

    private String loadFromClasspath(String scriptName) {
        ClassPathResource resource = new ClassPathResource(LUA_DIR + scriptName + LUA_SUFFIX);
        try (InputStream inputStream = resource.getInputStream()) {
            String script = StreamUtils.copyToString(inputStream, StandardCharsets.UTF_8);
            if (script.trim().isEmpty()) {
                throw new IllegalStateException("Lua脚本内容为空: " + scriptName);
            }
            return script;
        } catch (IOException e) {
            throw new IllegalStateException("无法加载Lua脚本: " + scriptName, e);
        }
    }
}

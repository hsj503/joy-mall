package com.macro.mall.portal.mapper;

import com.macro.mall.portal.domain.AiCallLog;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;

/**
 * ai_call_log 新增表 Mapper（mall-portal 侧，不进 mall-mbg）。
 * 秒杀关键节点复用同一埋点风格写 ai_call_log(module=seckill)。
 */
@Mapper
public interface AiCallLogMapper {

    @Insert("INSERT INTO ai_call_log (module, provider, api_path, cost_ms, tokens, success, fallback, error_msg) "
            + "VALUES (#{module}, #{provider}, #{apiPath}, #{costMs}, #{tokens}, #{success}, #{fallback}, #{errorMsg})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(AiCallLog log);
}

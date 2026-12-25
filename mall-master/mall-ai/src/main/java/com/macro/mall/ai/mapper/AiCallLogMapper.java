package com.macro.mall.ai.mapper;

import com.macro.mall.ai.domain.AiCallLog;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;

/**
 * ai_call_log 新增表 Mapper，不进入 mall-mbg（生成代码只读）。
 */
@Mapper
public interface AiCallLogMapper {

    /**
     * 插入一条调用日志，created_at 使用数据库默认值。
     *
     * @param log 调用日志
     * @return 影响行数
     */
    @Insert("INSERT INTO ai_call_log (module, provider, api_path, cost_ms, tokens, success, fallback, error_msg) "
            + "VALUES (#{module}, #{provider}, #{apiPath}, #{costMs}, #{tokens}, #{success}, #{fallback}, #{errorMsg})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(AiCallLog log);
}

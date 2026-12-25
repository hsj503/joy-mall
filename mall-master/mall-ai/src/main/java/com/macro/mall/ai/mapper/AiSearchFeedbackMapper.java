package com.macro.mall.ai.mapper;

import com.macro.mall.ai.domain.AiSearchFeedback;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * ai_search_feedback 新增表 Mapper（不进入 mall-mbg）。
 * created_at 由数据库默认值维护。
 */
@Mapper
public interface AiSearchFeedbackMapper {

    /**
     * 写入一条检索反馈。
     *
     * @param feedback 反馈实体
     * @return 影响行数
     */
    @Insert("INSERT INTO ai_search_feedback (member_id, keyword, request_id, sku_id, action, score) "
            + "VALUES (#{memberId}, #{keyword}, #{requestId}, #{skuId}, #{action}, #{score})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(AiSearchFeedback feedback);

    /**
     * 按 requestId 查询反馈，供 recall@10 评估脚本使用。
     *
     * @param requestId 检索请求ID
     * @return 反馈列表
     */
    @Select("SELECT id, member_id AS memberId, keyword, request_id AS requestId, sku_id AS skuId, "
            + "action, score, created_at AS createdAt FROM ai_search_feedback "
            + "WHERE request_id = #{requestId} ORDER BY id ASC")
    List<AiSearchFeedback> listByRequestId(@Param("requestId") String requestId);
}

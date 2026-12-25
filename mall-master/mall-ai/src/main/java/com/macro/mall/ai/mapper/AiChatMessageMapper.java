package com.macro.mall.ai.mapper;

import com.macro.mall.ai.domain.AiChatMessage;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * ai_chat_message 新增表 Mapper（不进入 mall-mbg）。
 * created_at 由数据库默认值维护。
 */
@Mapper
public interface AiChatMessageMapper {

    /**
     * 落库一条会话消息。
     *
     * @param message 消息实体
     * @return 影响行数
     */
    @Insert("INSERT INTO ai_chat_message (session_id, role, content, sku_ids) "
            + "VALUES (#{sessionId}, #{role}, #{content}, #{skuIds})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(AiChatMessage message);

    /** 追问只需上一条有效用户提问，按 idx_session(session_id, id) 从最新消息向前查找。 */
    @Select("SELECT content FROM ai_chat_message "
            + "WHERE session_id = #{sessionId} AND role = 'user' "
            + "AND content REGEXP '[^[:space:]]' ORDER BY id DESC LIMIT 1")
    String latestUserQuestion(@Param("sessionId") Long sessionId);

    /**
     * 查询会话的全部历史消息（按 id 升序），用于历史展示。
     *
     * @param sessionId 会话ID
     * @return 消息列表
     */
    @Select("SELECT id, session_id AS sessionId, role, content, sku_ids AS skuIds, created_at AS createdAt "
            + "FROM ai_chat_message WHERE session_id = #{sessionId} ORDER BY id ASC")
    List<AiChatMessage> listBySessionId(@Param("sessionId") Long sessionId);
}

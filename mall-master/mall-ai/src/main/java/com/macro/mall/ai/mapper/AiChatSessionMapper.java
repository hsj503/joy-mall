package com.macro.mall.ai.mapper;

import com.macro.mall.ai.domain.AiChatSession;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * ai_chat_session 新增表 Mapper（不进入 mall-mbg）。
 * created_at / updated_at 由数据库默认值维护。
 */
@Mapper
public interface AiChatSessionMapper {

    /**
     * 新建会话并回填自增主键。
     *
     * @param session 会话实体
     * @return 影响行数
     */
    @Insert("INSERT INTO ai_chat_session (member_id, title) VALUES (#{memberId}, #{title})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(AiChatSession session);

    /**
     * 按主键查询会话，用于判断 sessionId 是否可续接。
     *
     * @param id 会话ID
     * @return 会话实体，不存在时返回 null
     */
    @Select("SELECT id, member_id AS memberId, title, created_at AS createdAt, updated_at AS updatedAt "
            + "FROM ai_chat_session WHERE id = #{id}")
    AiChatSession selectById(@Param("id") Long id);
}

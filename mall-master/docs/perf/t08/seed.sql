-- Run once in a new, dedicated database. Stop on the first SQL error.
CREATE DATABASE joymall_t08 CHARACTER SET utf8mb4;
USE joymall_t08;
CREATE TABLE ai_chat_session LIKE mall.ai_chat_session;
CREATE TABLE ai_chat_message LIKE mall.ai_chat_message;
CREATE TABLE ai_call_log LIKE mall.ai_call_log;
CREATE TABLE ai_search_feedback LIKE mall.ai_search_feedback;
CREATE TABLE pms_product LIKE mall.pms_product;
INSERT INTO pms_product SELECT * FROM mall.pms_product
WHERE delete_status=0 AND publish_status=1;

-- Two identical banks of 64 sessions. The owner of session i is firstMember + i - 1.
-- Supply @firstMember from the local test pool in this same connection.
INSERT INTO ai_chat_session(id, member_id, title)
WITH RECURSIVE sessions(i) AS (
  SELECT 1 UNION ALL SELECT i+1 FROM sessions WHERE i < 128
)
SELECT i, @firstMember+i-1, 'T08' FROM sessions;

INSERT INTO ai_chat_message(session_id,role,content)
WITH RECURSIVE messages(i) AS (
  SELECT 1 UNION ALL SELECT i+1 FROM messages WHERE i < 512
)
SELECT s.id, IF(i%2=1, 'user', 'assistant'),
       IF(i%2=1, '手机', '为您推荐以下手机，点击商品卡片查看详情。')
FROM ai_chat_session s CROSS JOIN messages
ORDER BY s.id,i;
SELECT COUNT(*) AS sessions FROM ai_chat_session;
SELECT COUNT(*) AS messages FROM ai_chat_message;

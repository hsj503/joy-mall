-- Run in joymall_t08 after the extra follow-up in session 65 and after the AI log queue drains.
-- The output deliberately contains no conversation content, identifiers or credentials.
SELECT JSON_OBJECT(
  'sessions', (SELECT count(*) FROM ai_chat_session),
  'users', (SELECT count(*) FROM ai_chat_message WHERE role='user'),
  'assistants', (SELECT count(*) FROM ai_chat_message WHERE role='assistant'),
  'wrongSize', (SELECT count(*) FROM (
    SELECT s.id FROM ai_chat_session s LEFT JOIN ai_chat_message m ON s.id=m.session_id
    GROUP BY s.id HAVING count(m.id) <> CASE
      WHEN s.id=65 THEN 522 WHEN s.id<=128 THEN 520 ELSE 2 END
  ) incomplete),
  'calls', (SELECT count(*) FROM ai_call_log WHERE module='chat'),
  'mockOk', (SELECT count(*) FROM ai_call_log WHERE module='chat' AND provider='mock' AND success=1 AND fallback=0),
  'mockFallback', (SELECT count(*) FROM ai_call_log WHERE module='chat' AND provider='mock' AND success=0 AND fallback=1),
  'fixtureOk', (SELECT count(*) FROM ai_call_log WHERE module='chat' AND provider='dify' AND success=1 AND fallback=0),
  'fixtureFallback', (SELECT count(*) FROM ai_call_log WHERE module='chat' AND provider='dify' AND success=0 AND fallback=1),
  'slowFallback', (SELECT count(*) FROM ai_call_log WHERE module='chat' AND provider='dify' AND fallback=1 AND cost_ms>=7800)
) AS audit;

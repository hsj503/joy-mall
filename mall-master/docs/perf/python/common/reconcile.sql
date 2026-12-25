-- =============================================================
-- 压测核对 SQL（口径草案，来自 docs/performance-report.md §5 / 附录 A 与 T05 实现规格 §5）
--
-- 使用说明：
--   * 全部 <...> 为占位符，执行前替换为真实值；本文件不含任何压测结果数字。
--   * 执行前先按 §5 确认「有效订单」定义：有效订单排除 status=3 已关闭 / 4 失败。
--   * 秒杀下单返回 0L「排队中」不等于订单已生成：必须等 RabbitMQ 队列
--     mall.seckill.order.queue 清空后再执行本文件，否则「丢单数」会把仍在排队的消息误判为丢失。
--   * 超卖数 = max(0, 有效订单数 - 活动配置库存)；须同时核对 Redis 终值与 DB 订单数。
--   * 所有结果数字由使用者归档到 docs/perf/raw/，报告表格仍保持 TODO，禁止在文档里预填。
-- =============================================================

-- A1 有效订单数（口径：status IN (1,2)，排除 3 已关闭 / 4 失败；口径 TODO 确认）
SELECT COUNT(*) FROM seckill_order
WHERE activity_id = <activityId> AND status IN (1,2);

-- A2 重复订单数（期望由 uk_activity_member 唯一索引保证，仍需实测填值）
SELECT activity_id, member_id, COUNT(*) c
FROM seckill_order
GROUP BY activity_id, member_id
HAVING c > 1;

-- A3 活动配置库存
SELECT stock FROM seckill_activity WHERE id = <activityId>;

-- A4 T05 补：订单状态分布（验证延迟关单是否把超时订单置为 3 已关闭）
SELECT status, COUNT(*)
FROM seckill_order
WHERE activity_id = <activityId>
GROUP BY status;

-- A5 T05 补：关单明细（核对 15min±10s 关单与库存回补次数）
SELECT order_no, status, created_at
FROM seckill_order
WHERE activity_id = <activityId> AND status = 3;

-- A6 AI 降级率（按 provider / module 分组；mock-mode=true 与 false 必须分开统计，禁止混算）
SELECT provider, module, COUNT(*) total,
       SUM(CASE WHEN fallback = 1 THEN 1 ELSE 0 END) degraded_count,
       SUM(CASE WHEN success = 0 THEN 1 ELSE 0 END) failed_count
FROM ai_call_log
GROUP BY provider, module;

-- A7 限流 / 降级相关异常分布（A0003 限流与系统错误分桶，勿混算）
SELECT error_msg, COUNT(*) c
FROM ai_call_log
WHERE fallback = 1
GROUP BY error_msg
ORDER BY c DESC;

-- A8 对账 / 关单告警记录（T05 用 ai_call_log 按 module 区分，不新增表）
SELECT module, provider, COUNT(*) total,
       SUM(CASE WHEN success = 0 THEN 1 ELSE 0 END) failed_count
FROM ai_call_log
WHERE module IN ('reconcile', 'seckill')
GROUP BY module, provider;

-- =============================================================
-- Redis 观测命令（redis-cli 不在 PATH，用绝对路径；只读观测，不清库）
-- =============================================================
--   "C:\Program Files\Redis\redis-cli.exe" GET mall:seckill:stock:<activityId>
--   "C:\Program Files\Redis\redis-cli.exe" SCARD mall:seckill:user:<activityId>:<memberId>
--   "C:\Program Files\Redis\redis-cli.exe" GET mall:seckill:reconcile:last
--   "C:\Program Files\Redis\redis-cli.exe" KEYS mall:product:lock:*     -- 锁应已释放
-- 说明：库存值可能是 Jackson 序列化后的带引号字符串，读侧用 SeckillCacheService 兼容解析；
--       Lua 预扣已用 SET 归一化写回纯数字，勿用 DECRBY / 裸 INCRBY 处理未归一化的值。

-- =============================================================
-- MQ / ES 观测（只读，需服务已启动）
-- =============================================================
--   RabbitMQ 管理台 http://localhost:15672 （guest/guest）
--     GET /api/queues 查看 mall.seckill.order.queue / mall.order.delay.queue /
--         mall.order.close.queue / mall.es.sync.queue / mall.es.retry.queue 队列深度
--   curl -s "http://localhost:9200/pms/_doc/<productId>"   -- 上架后应命中、下架后 found:false
--   curl -s "http://localhost:9200/_cat/indices?v"          -- 本机 ES 7.17.3 无 IK 插件，pms 索引需预创建

-- =============================================================
-- 执行示例（占位符，不执行真实压测时不运行）：
--   "E:\develop\MySQL\MySQL Server 8.0\bin\mysql" -uroot -p<占位密码> mall < docs/perf/python/common/reconcile.sql
-- 禁止在本文件或文档中写入任何真实凭证。
-- =============================================================

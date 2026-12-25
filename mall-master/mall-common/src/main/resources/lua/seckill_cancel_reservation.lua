-- 仅用于确认下单消息未送达。关单仍走 seckill_restock，保留一人一单标记。
-- KEYS: 库存、会员去重集合；ARGV[1] 序列化方式必须与预扣完全一致。
-- 1 已回补，0 无预扣，-1 库存缺失或损坏（保留标记，交对账处理）。
if redis.call('SISMEMBER', KEYS[2], ARGV[1]) == 0 then
  return 0
end
local raw = redis.call('GET', KEYS[1])
if not raw then return -1 end
local stock = tonumber(raw) or tonumber(string.match(raw, '-?%d+'))
if not stock or stock < 0 then return -1 end
redis.call('SET', KEYS[1], tostring(stock + 1))
redis.call('SREM', KEYS[2], ARGV[1])
return 1

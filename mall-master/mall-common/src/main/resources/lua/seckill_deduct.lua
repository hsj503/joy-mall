--[[
  秒杀原子预扣库存脚本（兼容 Redis 3.0 / Lua 5.1，不使用高版本语法）
  KEYS[1] = mall:seckill:stock:{activityId}        库存 key
  KEYS[2] = mall:seckill:user:{activityId}:{memberId} 用户去重 set
  ARGV[1] = memberId（同一用户必须使用同一序列化形式传入）
  ARGV[2] = 本次预扣数量，默认按 1 处理

  返回值:
    1  预扣成功
    0  库存不足（售罄）
   -1  该用户已抢过，重复下单
   -2  库存 key 不存在（活动未预热）
   -3  参数非法

  说明: parse_int 同时兼容纯数字、带引号字符串与 Jackson 带类型信息的 JSON，
        因为 RedisTemplate 的 value 序列化器由 BaseRedisConfig 统一配置。
        扣减使用 SET 写入归一化纯数字，而不是直接 DECRBY：当预热侧写入 "5"
        这类带引号字符串时，DECRBY 会抛 ERR value is not an integer，
        归一化后无论原值格式如何，后续扣减与解析都能稳定工作。
        库存 key 设计为活动结束后清理、无 TTL，SET 清除 TTL 可接受。
]]
local function parse_int(value)
  if value == nil or value == false then
    return nil
  end
  local number = tonumber(value)
  if number ~= nil then
    return number
  end
  local matched = string.match(tostring(value), '-?%d+')
  if matched ~= nil then
    return tonumber(matched)
  end
  return nil
end

local member = ARGV[1]
local count = parse_int(ARGV[2])
if member == nil or member == '' or count == nil or count < 1 then
  return -3
end

-- 用户去重放在扣减之前，重复请求不会产生任何写操作
if redis.call('SISMEMBER', KEYS[2], member) == 1 then
  return -1
end

local stock = parse_int(redis.call('GET', KEYS[1]))
if stock == nil then
  return -2
end
if stock < count then
  return 0
end

-- 归一化写入：避免库存值为 "5" 这类带引号字符串时 DECRBY 报错
redis.call('SET', KEYS[1], tostring(stock - count))
redis.call('SADD', KEYS[2], member)
return 1

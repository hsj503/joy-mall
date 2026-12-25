--[[
  固定窗口限流脚本（兼容 Redis 3.0 / Lua 5.1）
  KEYS[1] = mall:ai:ratelimit:{memberId} 或 mall:{module}:ratelimit:{用户标识}
  ARGV[1] = 窗口内最大请求数
  ARGV[2] = 窗口长度（秒）

  返回值:
    1  允许通过
    0  触发限流
   -1  参数非法（按拒绝处理）

  说明: 首次 INCR 后若 TTL 为 -1 则补设过期时间，保证窗口自动滚动；
        parse_int 兼容纯数字与 Jackson 序列化后的数字字符串。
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

local limit = parse_int(ARGV[1])
local window = parse_int(ARGV[2])
if limit == nil or window == nil or limit < 1 or window < 1 then
  return -1
end

local current = redis.call('INCR', KEYS[1])
local ttl = redis.call('TTL', KEYS[1])
if ttl < 0 then
  redis.call('EXPIRE', KEYS[1], window)
end

if current > limit then
  return 0
end
return 1

--[[
  秒杀库存回补脚本（兼容 Redis 3.0 / Lua 5.1，不使用高版本语法）
  KEYS[1] = mall:seckill:stock:{activityId}        库存 key
  ARGV[1] = 回补数量，默认按 1 处理

  返回值:
    新库存值（整数）

  说明: parse_int 同 seckill_deduct.lua，兼容纯数字、带引号字符串与 Jackson 带类型信息的 JSON。
        key 不存在时 SET 为 ARGV[1]，避免未预热(-2)后无法回补。
        回补使用 SET 写入归一化纯数字，与 seckill_deduct.lua 保持一致。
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

local count = parse_int(ARGV[1])
if count == nil or count < 1 then
  return -1
end

local stock = parse_int(redis.call('GET', KEYS[1]))
if stock == nil then
  -- key 不存在时直接 SET 为回补数量，避免未预热后无法回补
  redis.call('SET', KEYS[1], tostring(count))
  return count
end

redis.call('SET', KEYS[1], tostring(stock + count))
return stock + count

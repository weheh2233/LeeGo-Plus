-- KEYS[1] 桶 key
-- ARGV[1] capacity 容量
-- ARGV[2] rate 每秒补充令牌数
-- ARGV[3] now 毫秒时间戳；传 0 用 Redis 自己的时钟
-- ARGV[4] requested 本次申请令牌数
-- 返回 { allowed, tokens_left, retry_after_ms }

local key       = KEYS[1]
local capacity  = tonumber(ARGV[1])
local rate      = tonumber(ARGV[2])
local now       = tonumber(ARGV[3])
local requested = tonumber(ARGV[4]) or 1

if capacity == nil or rate == nil then
  return redis.error_reply("capacity/rate required")
end

if now == nil or now == 0 then
  local t = redis.call('TIME')
  now = tonumber(t[1]) * 1000 + math.floor(tonumber(t[2]) / 1000)
end

-- 桶从空到满的时间 * 2 + 60s；rate=0 时固定 1 小时；最长 1 天
local ttl_ms
if rate > 0 then
  ttl_ms = math.ceil(capacity * 1000.0 / rate) * 2 + 60000
else
  ttl_ms = 3600000
end
if ttl_ms > 86400000 then ttl_ms = 86400000 end
ttl_ms = math.floor(ttl_ms)

local function save(tokens)
  -- Lua 5.1 的 tostring 会把 13 位时间戳写成科学计数法，这里显式取整
  redis.call('HSET', key, 'tokens', tostring(tokens), 'last_ts', string.format("%.0f", now))
  redis.call('PEXPIRE', key, ttl_ms)
end

local data    = redis.call('HMGET', key, 'tokens', 'last_ts')
local tokens  = tonumber(data[1])
local last_ts = tonumber(data[2])

if tokens == nil or last_ts == nil then
  tokens  = capacity
  last_ts = now
end

local elapsed = now - last_ts
if elapsed < 0 then
  -- 时钟回拨：不补充，把基准拉回当前，避免后续一直冻住
  elapsed = 0
  last_ts = now
end
tokens = math.min(capacity, tokens + elapsed * rate / 1000.0)

-- 申请量超过容量，永远满足不了
if requested > capacity then
  save(tokens)
  return {0, tostring(tokens), -1}
end

local allowed     = 0
local retry_after = 0
if tokens >= requested then
  tokens  = tokens - requested
  allowed = 1
else
  local need = requested - tokens
  if rate > 0 then
    retry_after = math.floor(need * 1000.0 / rate) + 1
  else
    retry_after = -1
  end
end

save(tokens)
return {allowed, tostring(tokens), retry_after}

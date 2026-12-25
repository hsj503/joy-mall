package com.macro.mall.admin.service.impl;

import com.macro.mall.admin.domain.SeckillActivity;
import com.macro.mall.admin.mapper.SeckillActivityMapper;
import com.macro.mall.admin.service.SeckillActivityService;
import com.macro.mall.common.constant.AiErrorCode;
import com.macro.mall.common.constant.RedisKey;
import com.macro.mall.common.exception.ApiException;
import com.macro.mall.common.service.RedisService;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 秒杀活动管理实现。
 *
 * <p>跨模块预热方案：admin 直接使用 mall-common 的 RedisService + T01 RedisKey
 * 写 stock key，portal 侧 Lua 读取同一个 key。这样无需 admin 依赖 portal 或 HTTP 调用，
 * 也不需要把预热逻辑下沉到 common，改动面最小且运行链路最短。</p>
 */
@Service
public class SeckillActivityServiceImpl implements SeckillActivityService {

    private final SeckillActivityMapper activityMapper;
    private final RedisService redisService;

    public SeckillActivityServiceImpl(SeckillActivityMapper activityMapper, RedisService redisService) {
        this.activityMapper = activityMapper;
        this.redisService = redisService;
    }

    @Override
    public Long create(SeckillActivity activity) {
        if (activity.getStatus() == null) {
            // 0=未开始，上架时再改为 1
            activity.setStatus(0);
        }
        activityMapper.insert(activity);
        return activity.getId();
    }

    @Override
    public int update(SeckillActivity activity) {
        return activityMapper.update(activity);
    }

    @Override
    public List<SeckillActivity> list() {
        return activityMapper.listAll();
    }

    @Override
    public SeckillActivity get(Long id) {
        return activityMapper.selectById(id);
    }

    @Override
    public boolean online(Long id) {
        SeckillActivity activity = activityMapper.selectById(id);
        if (activity == null || activity.getStock() == null) {
            throw new ApiException(AiErrorCode.custom(AiErrorCode.SECKILL_NOT_IN_WINDOW.getCode(),
                    "活动不存在或未配置库存"));
        }
        activityMapper.updateStatus(id, 1);
        // 预热库存：以 Integer 写入，与 portal Lua 归一化为纯数字的行为一致
        redisService.set(RedisKey.seckillStock(id), activity.getStock());
        return true;
    }
}

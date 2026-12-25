package com.macro.mall.admin.service;

import com.macro.mall.admin.domain.SeckillActivity;

import java.util.List;

/**
 * 后台秒杀活动管理服务。
 */
public interface SeckillActivityService {

    /** 新建活动，返回活动ID */
    Long create(SeckillActivity activity);

    /** 编辑活动 */
    int update(SeckillActivity activity);

    /** 活动列表 */
    List<SeckillActivity> list();

    /** 活动详情 */
    SeckillActivity get(Long id);

    /** 上架并将库存预热到 Redis，返回是否成功 */
    boolean online(Long id);
}

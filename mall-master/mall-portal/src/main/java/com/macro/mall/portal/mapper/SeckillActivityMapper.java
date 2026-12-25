package com.macro.mall.portal.mapper;

import com.macro.mall.portal.domain.SeckillActivity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * seckill_activity Mapper（新增表，不进 mall-mbg）。
 */
@Mapper
public interface SeckillActivityMapper {

    @Select("SELECT id, sku_id AS skuId, seckill_price AS seckillPrice, stock, "
            + "start_time AS startTime, end_time AS endTime, status, created_at AS createdAt "
            + "FROM seckill_activity WHERE id = #{id}")
    SeckillActivity selectById(@Param("id") Long id);

    @Select("SELECT id, sku_id AS skuId, seckill_price AS seckillPrice, stock, "
            + "start_time AS startTime, end_time AS endTime, status, created_at AS createdAt "
            + "FROM seckill_activity WHERE status IN (0,1) ORDER BY start_time ASC")
    List<SeckillActivity> listAvailable();

    @Select("SELECT id, sku_id AS skuId, seckill_price AS seckillPrice, stock, "
            + "start_time AS startTime, end_time AS endTime, status, created_at AS createdAt "
            + "FROM seckill_activity ORDER BY start_time DESC")
    List<SeckillActivity> listAll();

    @Insert("INSERT INTO seckill_activity (sku_id, seckill_price, stock, start_time, end_time, status) "
            + "VALUES (#{skuId}, #{seckillPrice}, #{stock}, #{startTime}, #{endTime}, #{status})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(SeckillActivity activity);

    @Update("UPDATE seckill_activity SET sku_id=#{skuId}, seckill_price=#{seckillPrice}, stock=#{stock}, "
            + "start_time=#{startTime}, end_time=#{endTime}, status=#{status} WHERE id=#{id}")
    int update(SeckillActivity activity);

    @Update("UPDATE seckill_activity SET status=#{status} WHERE id=#{id}")
    int updateStatus(@Param("id") Long id, @Param("status") Integer status);
}

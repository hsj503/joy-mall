package com.macro.mall.portal.mapper;

import com.macro.mall.portal.domain.SeckillOrder;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * seckill_order Mapper（新增表，不进 mall-mbg）。
 * 落库使用 INSERT IGNORE 依托 uk_activity_member 唯一索引实现重复消息幂等。
 */
@Mapper
public interface SeckillOrderMapper {

    @Insert("INSERT IGNORE INTO seckill_order (activity_id, member_id, sku_id, order_no, seckill_price, status) "
            + "VALUES (#{activityId}, #{memberId}, #{skuId}, #{orderNo}, #{seckillPrice}, #{status})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertIgnore(SeckillOrder order);

    @Select("SELECT id, activity_id AS activityId, member_id AS memberId, sku_id AS skuId, "
            + "order_no AS orderNo, seckill_price AS seckillPrice, status, "
            + "created_at AS createdAt, paid_at AS paidAt "
            + "FROM seckill_order WHERE activity_id = #{activityId} AND member_id = #{memberId}")
    SeckillOrder selectByActivityAndMember(@Param("activityId") Long activityId,
                                           @Param("memberId") Long memberId);

    @Select("SELECT id, activity_id AS activityId, member_id AS memberId, sku_id AS skuId, "
            + "order_no AS orderNo, seckill_price AS seckillPrice, status, "
            + "created_at AS createdAt, paid_at AS paidAt "
            + "FROM seckill_order WHERE order_no = #{orderNo}")
    SeckillOrder selectByOrderNo(@Param("orderNo") String orderNo);

    @Update("UPDATE seckill_order SET status=#{status}, paid_at=#{paidAt} WHERE id=#{id}")
    int updateStatus(@Param("id") Long id, @Param("status") Integer status,
                     @Param("paidAt") java.time.LocalDateTime paidAt);

    /**
     * CAS 关单：只有 status IN (0,1) 时才置为 3（已关闭），返回影响行数。
     * @return 1=关单成功；0=已支付/已关闭/已失败，不重复关单
     */
    @Update("UPDATE seckill_order SET status=3 WHERE order_no=#{orderNo} AND status IN (0,1)")
    int closeIfUnpaid(@Param("orderNo") String orderNo);

    /** 对账：有效订单数（status IN 1,2，排除已关闭3/失败4） */
    @Select("SELECT COUNT(*) FROM seckill_order WHERE activity_id = #{activityId} AND status IN (1,2)")
    int countValidOrders(@Param("activityId") Long activityId);

    /** 对账：有效订单的 member_id 列表 */
    @Select("SELECT member_id FROM seckill_order WHERE activity_id = #{activityId} AND status IN (1,2)")
    List<Long> listValidMemberIds(@Param("activityId") Long activityId);
}

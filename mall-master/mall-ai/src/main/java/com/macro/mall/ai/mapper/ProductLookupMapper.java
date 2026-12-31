package com.macro.mall.ai.mapper;

import com.macro.mall.ai.domain.RecallItem;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;
import java.util.List;

/**
 * 只读查询 pms_product。检索通道中的 skuId 对应商品主键，不是库存表的 SKU 主键。
 */
@Mapper
public interface ProductLookupMapper {

    /** 后台编辑页传入 pms_product.id。允许为已保存的草稿生成文案，不读取内部备注。 */
    @Select("SELECT id AS skuId, name, sub_title AS subTitle FROM pms_product "
            + "WHERE id = #{productId} AND delete_status = 0")
    RecallItem findForCopy(@Param("productId") Long productId);

    /** 两路候选合并后一次回查，禁止使用检索索引中的过期商品信息。 */
    @Select("""
            <script>
            SELECT id AS skuId, name, pic, price, sale, stock, sub_title AS subTitle,
                   product_category_name AS categoryName, brand_name AS brandName
            FROM pms_product
            WHERE delete_status = 0 AND publish_status = 1 AND id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    List<RecallItem> findPublishedByIds(@Param("ids") List<Long> ids);

    /** 仅在用户指定 SKU 规格时批量读取。每一行都保留该商品下各个 SKU 的完整选项组合。 */
    @Select("""
            <script>
            SELECT product_id AS skuId, JSON_ARRAYAGG(sp_data) AS skuSpecs
            FROM pms_sku_stock WHERE product_id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            GROUP BY product_id
            </script>
            """)
    List<RecallItem> findSkuSpecsByProductIds(@Param("ids") List<Long> ids);

    /**
     * 按关键词检索上架商品；关键词为空时按销量取热门商品。
     *
     * @param keyword  关键词，可为空
     * @param maxPrice 价格上限，为空时不过滤（用于「2000 元以内」这类预算意图）
     * @param limit    条数上限
     * @return 召回候选列表
     */
    @Select("SELECT id AS skuId, name, pic, price, sale, stock, sub_title AS subTitle "
            + "FROM pms_product "
            + "WHERE delete_status = 0 AND publish_status = 1 "
            + "AND (#{keyword} IS NULL OR #{keyword} = '' "
            + "   OR name LIKE CONCAT('%', #{keyword}, '%') "
            + "   OR sub_title LIKE CONCAT('%', #{keyword}, '%') "
            + "   OR keywords LIKE CONCAT('%', #{keyword}, '%')) "
            + "AND (#{maxPrice,jdbcType=DECIMAL} IS NULL OR price <= #{maxPrice,jdbcType=DECIMAL}) "
            + "ORDER BY sale DESC, id ASC LIMIT #{limit}")
    List<RecallItem> searchByKeyword(@Param("keyword") String keyword,
                                     @Param("maxPrice") BigDecimal maxPrice,
                                     @Param("limit") int limit);
}

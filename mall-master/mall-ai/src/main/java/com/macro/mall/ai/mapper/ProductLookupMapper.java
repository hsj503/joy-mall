package com.macro.mall.ai.mapper;

import com.macro.mall.ai.domain.RecallItem;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;
import java.util.List;

/**
 * 商品 DB 兜底查询：仅在 ES 无数据 / mock-mode 时使用，读取 mall 既有
 * pms_product 表（只读，不修改 mall-mbg 生成代码）。
 *
 * <p>返回真实商品 ID，保证 mock-mode 下推荐卡片仍可点进商品详情。</p>
 */
@Mapper
public interface ProductLookupMapper {

    /** 后台编辑页传入 pms_product.id。允许为已保存的草稿生成文案，不读取内部备注。 */
    @Select("SELECT id AS skuId, name, sub_title AS subTitle FROM pms_product "
            + "WHERE id = #{productId} AND delete_status = 0")
    RecallItem findForCopy(@Param("productId") Long productId);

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

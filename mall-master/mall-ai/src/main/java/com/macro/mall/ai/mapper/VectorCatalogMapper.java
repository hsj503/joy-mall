package com.macro.mall.ai.mapper;

import com.macro.mall.ai.domain.VectorCatalogProduct;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface VectorCatalogMapper {

    @Select("""
            SELECT id, name, product_category_name AS categoryName, brand_name AS brandName,
                   keywords, sub_title AS subTitle
            FROM pms_product
            WHERE delete_status = 0 AND publish_status = 1 AND id > #{afterId}
            ORDER BY id ASC LIMIT #{limit}
            """)
    List<VectorCatalogProduct> pageAfter(@Param("afterId") long afterId, @Param("limit") int limit);
}

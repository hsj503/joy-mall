package com.macro.mall.portal.domain;

import com.macro.mall.model.PmsBrand;
import com.macro.mall.model.PmsProductAttribute;
import com.macro.mall.model.PmsProductAttributeValue;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

/** 商品详情中可短暂复用的静态字段，禁止放入商品实体和 SKU 库存。 */
@Getter
@Setter
public class ProductMetadata {
    private PmsBrand brand;
    private List<PmsProductAttribute> productAttributeList;
    private List<PmsProductAttributeValue> productAttributeValueList;
}

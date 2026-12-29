package com.macro.mall.ai.domain;

import cn.hutool.http.HtmlUtil;

import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** 仅包含商品向量需要的公开字段。 */
public record VectorCatalogProduct(Long id, String name, String categoryName, String brandName,
                                   String keywords, String subTitle) {
    private static final int MAX_TEXT_LENGTH = 512;

    public String indexText() {
        String text = Stream.of(name, categoryName, brandName, keywords, subTitle)
                .filter(Objects::nonNull)
                .map(HtmlUtil::unescape)
                .map(value -> HtmlUtil.removeHtmlTag(value, "script", "style"))
                .map(HtmlUtil::cleanHtmlTag)
                .collect(Collectors.joining(" "))
                .replaceAll("(?U)\\s+", " ").strip();
        if (text.length() <= MAX_TEXT_LENGTH) {
            return text;
        }
        int end = Character.isHighSurrogate(text.charAt(MAX_TEXT_LENGTH - 1)) ? MAX_TEXT_LENGTH - 1 : MAX_TEXT_LENGTH;
        return text.substring(0, end).stripTrailing();
    }
}

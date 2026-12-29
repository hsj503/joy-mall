package com.macro.mall.ai.domain;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 检索与模型上下文共用的显式选购条件。避免把型号、容量中的数字当作预算。 */
public record ProductSearchIntent(BigDecimal minPrice, BigDecimal maxPrice, List<String> models,
                                  String category, boolean cheaper) {
    private static final Pattern PRICE_RANGE = Pattern.compile(
            "(?<![\\d.])(\\d{1,6})\\s*[元块]?\\s*[-~～—到至]\\s*(\\d{1,6})(?![\\d.a-zA-Z万千])\\s*[元块]?");
    private static final Pattern MIN_PRICE = Pattern.compile(
            "(?<![\\d.])(\\d{1,6})\\s*[元块]?\\s*(?:以上|起)"
                    + "|(?:不低于|至少|最低|下限)\\s*(\\d{1,6})(?![\\d.万千])\\s*[元块]?");
    private static final Pattern MAX_PRICE = Pattern.compile(
            "(?<![\\d.])(\\d{1,6})\\s*(?:[元块](?!\\s*(?:以上|起|左右|上下))|以?内|以下|封顶)"
                    + "|(?:预算|不超过|最多|上限)\\s*(?:为|是|在|[:：])?\\s*(\\d{1,6})(?![\\d.万千])");
    private static final Pattern MODEL = Pattern.compile(
            "(?i)(?<![a-z0-9])[a-z][a-z-]{1,24}(?:[ \\t]+[a-z]{1,24}){0,3}[ \\t-]*\\d{1,5}[a-z]*"
                    + "(?:[ \\t-]+(?:pro|max|plus|ultra|se|mini)){0,2}(?![a-z0-9])");
    private static final Pattern CATEGORY = Pattern.compile(
            "手机壳|手机|笔记本|电脑|平板|电视|相机|手表|耳机|服饰|鞋|箱包|家电|充电器|音箱");
    private static final Pattern PHONE_CASE = Pattern.compile("(?i)手机壳|手机保护壳|保护壳|\\bcase\\b");

    public static ProductSearchIntent parse(String query) {
        // 先取区间和下限，避免将「预算 2000 元以上」中的 2000 当成上限。
        BigDecimal min;
        BigDecimal max;
        String terms;
        Matcher range = PRICE_RANGE.matcher(query);
        if (range.find()) {
            min = new BigDecimal(range.group(1));
            max = new BigDecimal(range.group(2));
            terms = range.replaceAll("，");
        } else {
            Matcher lower = MIN_PRICE.matcher(query);
            min = bound(lower);
            Matcher upper = MAX_PRICE.matcher(lower.replaceAll("，"));
            max = bound(upper);
            terms = upper.replaceAll("，");
        }
        boolean cheaper = query.contains("便宜") || query.contains("低价") || query.contains("性价比");
        return new ProductSearchIntent(min, max, modelNames(terms), categoryOf(query), cheaper);
    }

    private static BigDecimal bound(Matcher matcher) {
        if (!matcher.find()) {
            return null;
        }
        return new BigDecimal(matcher.group(1) != null ? matcher.group(1) : matcher.group(2));
    }

    public static String categoryOf(String query) {
        Matcher category = CATEGORY.matcher(query);
        return category.find() ? category.group() : null;
    }

    private static List<String> modelNames(String text) {
        return MODEL.matcher(text).results().map(MatchResult::group)
                .map(value -> value.replaceAll("[ \\t-]", "").toLowerCase(Locale.ROOT)).toList();
    }

    public boolean hasModelOrBudget() {
        return !models.isEmpty() || minPrice != null || maxPrice != null;
    }

    public boolean matches(RecallItem product) {
        BigDecimal price = product.getPrice();
        if ((minPrice != null && (price == null || price.compareTo(minPrice) < 0))
                || (maxPrice != null && (price == null || price.compareTo(maxPrice) > 0))) {
            return false;
        }
        String name = product.getName();
        if (name == null || !matchesCategory(name, product.getCategoryName())) {
            return false;
        }
        // 商品名可带品牌前缀，例如 Apple iPhone 17e，但 17、17e、17 Pro 互不替代。
        return models.isEmpty() || modelNames(name).stream().anyMatch(model -> models.stream().anyMatch(model::endsWith));
    }

    private boolean matchesCategory(String name, String categoryName) {
        if (category == null) {
            return true;
        }
        String description = name + " " + (categoryName == null ? "" : categoryName);
        if ("手机壳".equals(category)) {
            return PHONE_CASE.matcher(description).find();
        }
        if ("手机".equals(category)) {
            return !PHONE_CASE.matcher(description).find() && !description.contains("手机配件")
                    && (description.contains("手机") || name.toLowerCase(Locale.ROOT).contains("iphone"));
        }
        return description.contains(category);
    }
}

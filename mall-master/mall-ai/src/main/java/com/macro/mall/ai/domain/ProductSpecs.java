package com.macro.mall.ai.domain;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.macro.mall.ai.domain.ProductSearchIntent.compact;

/** 规格以当前商品信息为准。容量、颜色和套装需要在同一个 SKU 上同时成立。 */
record ProductSpecs(String storage, String size, String color, String edition, List<String> features) {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern STORAGE = Pattern.compile("(?<![\\d.])(\\d{1,4})([gt])b?(?![a-z])");
    private static final Pattern SIZE = Pattern.compile("(?<![\\d.])\\d{1,2}(?:\\.\\d{1,2})?(?:英?寸|毫米|mm)");
    private static final Pattern COLOR = Pattern.compile("[黑白红橙黄绿蓝紫粉金银灰]色");
    private static final Pattern EDITION = Pattern.compile("单件装|四件装|无线充电盒|usbc充电盒|蜂窝");
    // 只对能从公开商品字段核对的功能设硬条件。通勤、上课等开放场景仍交给语义检索。
    private static final Pattern FEATURE = Pattern.compile(
            "wifi\\d+|(?:m|(?<![a-z])a)\\d{1,2}(?:pro|max)?(?![a-z\\d])|\\d{2,5}(?:w|mah|hz)|[48]k(?![a-z])"
            + "|\\d{1,3}gb(?:统一|运行)?内存"
            + "|hdmi|sdxc|xdr|以太网|蓝牙|雷雳\\d*|qi|gps|长焦|微距|折叠|轻薄|一寸主摄"
            + "|快充|降噪|入耳式|头戴式|无损|立体声|pencil(?:pro)?");

    static ProductSpecs parse(String query, String category) {
        String text = canonical(query);
        List<String> features = FEATURE.matcher(text).results().map(MatchResult::group)
                .filter(term -> !("手写笔".equals(category) && term.startsWith("pencil")))
                .distinct().toList();
        return new ProductSpecs(capacity(text), first(SIZE, text), first(COLOR, text),
                first(EDITION, text), features);
    }

    static String withoutDimensions(String text) {
        return SIZE.matcher(STORAGE.matcher(text).replaceAll(" ")).replaceAll(" ");
    }

    private static String canonical(String text) {
        return text.replace("英寸", "寸").replace("毫米", "mm").replace("毫安时", "mah")
                .replace("瓦", "w").replace("网线接口", "以太网").replace("网口", "以太网")
                .replace("包耳式", "头戴式").replace("四件套", "四件装")
                .replace("4件装", "四件装").replace("单个装", "单件装")
                .replace("1寸主摄", "一寸主摄").replace("qi无线充电", "qi充电");
    }

    private static String first(Pattern pattern, String text) {
        Matcher match = pattern.matcher(text);
        return match.find() ? match.group() : null;
    }

    private static String capacity(String text) {
        Matcher m = STORAGE.matcher(text);
        while (m.find()) {
            if (m.group().matches("[345]g")) continue;
            if (text.startsWith("内存", m.end()) || text.startsWith("统一内存", m.end())
                    || text.startsWith("运行内存", m.end())) continue;
            return m.group(1) + m.group(2);
        }
        return null;
    }

    boolean needsSkuOptions() {
        return storage != null || color != null || edition != null || (size != null && size.endsWith("mm"));
    }

    boolean matches(RecallItem item) {
        String title = canonical(compact(item.getName()));
        String description = canonical(compact(item.getSubTitle()));
        // 商品名中的尺寸优先，避免把“可连接 16 寸显示器”误认为机器的屏幕尺寸。
        if (size != null && !contains(SIZE, first(SIZE, title) != null ? title : description, size)
                && !size.endsWith("mm")) return false;
        String details = title + " " + description;
        if (!features.stream().allMatch(term -> hasFeature(details, term))) return false;
        String watchSize = size != null && size.endsWith("mm") ? size : null;
        if (!needsSkuOptions()) return true;
        if (item.getSkuSpecs() == null) return variantMatches(title, watchSize);
        // sp_data 是 JSON 字符串。损坏的单行不能让同款商品的其他有效规格失效。
        for (JsonNode value : readOptions(item.getSkuSpecs())) {
            JsonNode variant = value.isTextual() ? readOptions(value.asText()) : value;
            if (!variant.isArray()) continue;
            StringBuilder attributes = new StringBuilder();
            for (JsonNode attribute : variant) {
                attributes.append(' ').append(canonical(compact(attribute.path("value").asText(""))));
            }
            if (variantMatches(attributes.toString(), watchSize)) return true;
        }
        return false;
    }

    private static JsonNode readOptions(String value) {
        try {
            JsonNode options = JSON.readTree(value);
            if (options != null && options.isArray()) return options;
        } catch (JsonProcessingException ignored) {
            // 旧数据可能没有标准销售属性。
        }
        return JSON.createArrayNode();
    }

    private static boolean hasFeature(String details, String term) {
        // 100 W 不能命中 2100 W，M1 不能命中 M10。
        for (int i = details.indexOf(term); i >= 0; i = details.indexOf(term, i + 1)) {
            int end = i + term.length();
            if (i > 0 && Character.isDigit(term.charAt(0)) && Character.isDigit(details.charAt(i - 1))) continue;
            if (end < details.length() && Character.isDigit(term.charAt(term.length() - 1))
                    && Character.isDigit(details.charAt(end))) continue;
            return true;
        }
        return false;
    }

    private boolean variantMatches(String attributes, String watchSize) {
        return (storage == null || storage.equals(capacity(attributes)))
                && (watchSize == null || contains(SIZE, attributes, watchSize))
                && (color == null || attributes.contains(color))
                && (edition == null || attributes.contains(edition));
    }

    private static boolean contains(Pattern pattern, String text, String target) {
        return pattern.matcher(text).results().anyMatch(m -> target.equals(m.group()));
    }
}

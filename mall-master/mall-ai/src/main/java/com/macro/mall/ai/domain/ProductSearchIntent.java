package com.macro.mall.ai.domain;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 两路候选共用的显式选购条件。所有判断都以回查后的在售商品为准。 */
public record ProductSearchIntent(BigDecimal minPrice, BigDecimal maxPrice, List<String> models,
                                  String category, boolean cheaper, String brand, ProductSpecs specs) {
    private static final Pattern BRAND = Pattern.compile(
            "苹果|apple|华为|huawei|三星|samsung|小米|xiaomi|荣耀|honor|联想|lenovo|索尼|sony|oppo|vivo|戴尔|dell|华硕|asus");
    // 先识别产品系列。屏幕尺寸和芯片可以插在系列名中间，不能拼入型号。
    private static final Pattern MODEL = Pattern.compile(
            "iphone(?:air|se|\\d{1,2}(?:promax|pro|plus|mini|e)?)?"
            + "|(?:pura|畅享|nova|mate)(?:x?\\d{1,3}(?:promax|pro|plus|ultra|se|z|x)?)?"
            + "|(?:ipad|macbook)(?:air|pro|mini|neo)?|imac|macmini|macstudio"
            + "|airpods(?:pro|max)?\\d{0,2}|(?:applewatch|watch)(?:series|ultra|se)?\\d{0,2}"
            + "|airtag|homepod(?:mini)?\\d{0,2}|galaxy[a-z]?\\d{0,3}");
    private static final Pattern OTHER_MODEL = Pattern.compile(
            "(?<![a-z0-9])(?!(?:wifi|hdmi|usb|sdxc|xdr|qi|gps))[a-z]{2,24}\\d{1,5}(?:pro|max|plus|ultra)?(?![a-z0-9])");
    private static final Pattern ACCESSORY = Pattern.compile(
            "手机壳|保护壳|保护套|手机套|透明壳|case|钢化膜|贴膜|保护膜|充电器|数据线|充电线|充电宝|表带|键盘|鼠标");
    private static final Pattern CATEGORY = Pattern.compile(
            "手机|笔记本|平板|台式|一体机|电脑|电视|相机|手表|耳机|音箱|定位器|扫地机器人|冰箱|空调|洗衣机|鞋|服饰|箱包|家电");
    private static final Pattern TARGET = Pattern.compile("(?:买|找|选|换|推荐|来)(?:一?[件台款部个副只块支套])?$");
    private static final Pattern PEN = Pattern.compile("(?:apple)?pencil(?:pro)?|触控笔|手写笔");
    private static final Pattern PEN_COMPATIBILITY = Pattern.compile("(?:支持|能用|可用|适配|搭配|兼容).{0,8}(?:pencil|触控笔|手写笔)");
    private static final Pattern BROWSE = Pattern.compile("随便(?:看看|逛逛)|逛逛|热门(?:商品|推荐)?|有什么推荐|推荐点什么");

    public static ProductSearchIntent parse(String query) {
        String text = Normalizer.normalize(query, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        PriceRange range = PriceRange.parse(text);
        String terms = compact(range.remaining());
        boolean cheaper = terms.contains("便宜") || terms.contains("低价") || terms.contains("性价比");
        String category = categoryOf(terms);
        return new ProductSearchIntent(range.min(), range.max(), modelNames(terms), category, cheaper,
                brandOf(terms), ProductSpecs.parse(terms, category));
    }

    static String compact(String text) {
        return text == null ? "" : text.toLowerCase(Locale.ROOT)
                .replaceAll("(?<=\\d)\\s+(?=\\d)", "·").replaceAll("[\\s\\-]+", "");
    }

    public boolean hasModelOrBudget() {
        return !models.isEmpty() || minPrice != null || maxPrice != null;
    }

    public boolean needsSkuOptions() {
        return specs.needsSkuOptions();
    }

    /** 无结果时只为明确想随便逛逛的用户提供热门池。 */
    public static boolean allowsPopular(String query) {
        return BROWSE.matcher(query.strip()).matches();
    }

    private static String brandOf(String text) {
        Matcher matcher = BRAND.matcher(text);
        if (!matcher.find()) return null;
        return switch (matcher.group()) {
            case "苹果" -> "apple";
            case "华为" -> "huawei";
            case "三星" -> "samsung";
            case "小米" -> "xiaomi";
            case "荣耀" -> "honor";
            case "联想" -> "lenovo";
            case "索尼" -> "sony";
            case "戴尔" -> "dell";
            case "华硕" -> "asus";
            default -> matcher.group();
        };
    }

    private static List<String> modelNames(String text) {
        // 例如“苹果17 Pro”与“iPhone 17 Pro”，不把 256GB 或 13 英寸当作代际。
        String stripped = ProductSpecs.withoutDimensions(text).replaceAll("苹果(?=\\d)", "iphone")
                .replace("applewatch", "watch");
        List<String> named = MODEL.matcher(stripped).results().map(MatchResult::group).distinct().toList();
        if (!named.isEmpty()) return named;
        return OTHER_MODEL.matcher(stripped).results().map(MatchResult::group).distinct().toList();
    }

    public static String categoryOf(String query) {
        String text = compact(query);
        Matcher accessory = ACCESSORY.matcher(text);
        if (accessory.find()) {
            return switch (accessory.group()) {
                case "保护壳", "保护套", "手机套", "透明壳", "case" -> "手机壳";
                case "贴膜", "保护膜" -> "钢化膜";
                default -> accessory.group();
            };
        }
        Matcher pen = PEN.matcher(text);
        if (pen.find()) {
            if (text.contains("平板") || text.contains("ipad")) {
                if (PEN_COMPATIBILITY.matcher(text).find() || text.lastIndexOf("平板") >= pen.end()
                        || text.lastIndexOf("ipad") >= pen.end()) return "平板";
            }
            return "手写笔";
        }
        Matcher matcher = CATEGORY.matcher(text);
        String first = null;
        while (matcher.find()) {
            String category = matcher.group();
            // “相机素材，想买台笔记本”中的相机是使用场景。“笔记本接电视”仍然找笔记本。
            if (TARGET.matcher(text.substring(0, matcher.start())).find()) return category;
            if (first == null) first = category;
        }
        return first;
    }

    public boolean matches(RecallItem product) {
        BigDecimal price = product.getPrice();
        if ((minPrice != null && (price == null || price.compareTo(minPrice) < 0))
                || (maxPrice != null && (price == null || price.compareTo(maxPrice) > 0))) return false;
        String name = compact(product.getName());
        if (name.isEmpty()) return false;
        if (brand != null) {
            String offeredBrand = brandOf(compact(product.getBrandName()) + name);
            if (offeredBrand == null && name.matches(".*(iphone|ipad|macbook|imac|airpods|airtag|homepod).*")) {
                offeredBrand = "apple";
            }
            if (!brand.equals(offeredBrand)) return false;
        }
        String description = name + compact(product.getCategoryName());
        String target = categoryOf(description);
        if (category != null) {
            boolean compatible = switch (category) {
                case "手机" -> !description.contains("手机配件") && ("手机".equals(target)
                        || (target == null && name.contains("iphone")));
                case "平板" -> !"手写笔".equals(target) && (description.contains("平板") || name.contains("ipad"));
                case "手写笔", "手机壳", "钢化膜" -> category.equals(target);
                case "台式" -> description.contains("台式") || description.contains("一体机");
                default -> description.contains(category);
            };
            if (!compatible) return false;
        }
        if (!models.isEmpty()) {
            if (category == null && ACCESSORY.matcher(description).find()) return false;
            List<String> offered = modelNames(name);
            if (models.stream().noneMatch(wanted -> offered.stream().anyMatch(actual ->
                    wanted.equals(actual) || (!wanted.matches(".*\\d.*") && actual.startsWith(wanted))))) return false;
        }
        return specs.matches(product);
    }
}

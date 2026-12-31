package com.macro.mall.ai.domain;

import java.math.BigDecimal;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 价格范围统一为含端点的人民币金额，剩余文本留给型号和规格解析。 */
record PriceRange(BigDecimal min, BigDecimal max, String remaining) {
    private static final BigDecimal CENT = new BigDecimal("0.01");
    private static final String NUMBER =
            "(?<![\\d.])(?:\\d{1,7}+(?:\\.\\d{1,2}+)?+(?:\\s*+[千百萬万])?+"
            + "|[零〇一二两三四五六七八九十百千万]{1,14}+)(?![\\d.])";
    private static final Pattern BUDGET = Pattern.compile(
            "(?:(?<prefix>不超过|不高于|不多于|不低于|不少于|至少|最低|下限|最多|上限|不到|低于|小于|"
            + "少于|高于|超过|大于|多于|预算|限价|[￥¥])\\s*+[是为在：:]?\\s*+)?"
            + "(?<first>" + NUMBER + ")\\s*+(?<currency>元|块钱?)?"
            + "(?:\\s*+[-~～—到至]\\s*+(?<second>" + NUMBER + ")\\s*+(?<unit>元|块钱?)?)?"
            + "(?:\\s*+(?<suffix>以上|起步?|以下|以内|内|封顶|左右|上下))?");
    private static final Pattern SPEC = Pattern.compile(
            "(?i)\\s*+(?:[a-z]|英?寸|毫米|厘米|毫安|克|公斤|瓦|赫兹|像素|台|件|个|小时|天|年|电池|屏幕)");

    static PriceRange parse(String query) {
        BigDecimal min = null;
        BigDecimal max = null;
        StringBuilder remaining = new StringBuilder();
        Matcher m = BUDGET.matcher(query);
        while (m.find()) {
            String prefix = m.group("prefix");
            String suffix = m.group("suffix");
            String first = m.group("first");
            String second = m.group("second");
            String currency = m.group(second == null ? "currency" : "unit");
            if ("左右".equals(suffix) || "上下".equals(suffix)) continue;
            // “一块手表”里的块是量词。“预算一块”“一块钱”“一块以内”仍然是价格。
            if ("块".equals(currency) && prefix == null && suffix == null && second == null
                    && first.matches("[一二两三四五六七八九1-9]") && m.end() < query.length()) continue;
            if (suffix == null && (currency == null || "块".equals(currency))
                    && SPEC.matcher(query).region(m.end(), query.length()).lookingAt()) continue;
            // 没有货币单位或比较词的孤立数字可能是型号、年份、尺寸。
            if (prefix == null && suffix == null && currency == null && second == null) continue;

            BigDecimal value = amount(first);
            if (second != null) {
                // “3 到 5 千元”省略了第一个千位单位。
                if (first.matches("[0-9一二两三四五六七八九]{1,2}") && m.group("currency") == null
                        && second.matches("[0-9一二两三四五六七八九]{1,2}\\s*+[千万]")) {
                    value = value.multiply(BigDecimal.valueOf(second.endsWith("万") ? 10000 : 1000));
                }
                min = value;
                max = amount(second);
            } else {
                String comparison = suffix != null ? suffix : prefix == null ? "" : prefix;
                switch (comparison) {
                    case "至少", "最低", "下限", "以上", "起", "起步", "不低于", "不少于" -> min = value;
                    case "高于", "超过", "大于", "多于" -> min = value.add(CENT);
                    case "低于", "不到", "小于", "少于" -> max = value.subtract(CENT);
                    default -> max = value;
                }
            }
            m.appendReplacement(remaining, "，");
        }
        return new PriceRange(min, max, m.appendTail(remaining).toString());
    }

    private static BigDecimal amount(String text) {
        if (Character.isDigit(text.charAt(0))) {
            int unit = unit(text.charAt(text.length() - 1));
            if (unit == 1) return new BigDecimal(text);
            return new BigDecimal(text.substring(0, text.length() - 1).strip())
                    .multiply(BigDecimal.valueOf(unit)).setScale(0);
        }
        // 中文金额以万分节。末尾省略单位时“一万二”是 12000，“一万零二”是 10002。
        int total = 0, section = 0, digit = 0, lastUnit = 1;
        for (char c : text.replace('两', '二').replace('〇', '零').toCharArray()) {
            int scale = unit(c);
            if (scale == 1) {
                digit = "零一二三四五六七八九".indexOf(c);
                if (digit == 0) lastUnit = 1;
            } else {
                if (scale == 10000) {
                    total = Math.max(1, section + digit) * scale;
                    section = 0;
                } else {
                    section += Math.max(1, digit) * scale;
                }
                lastUnit = scale;
                digit = 0;
            }
        }
        return BigDecimal.valueOf(total + section + digit * Math.max(1, lastUnit / 10));
    }

    private static int unit(char c) {
        return switch (c) {
            case '十' -> 10;
            case '百' -> 100;
            case '千' -> 1000;
            case '万', '萬' -> 10000;
            default -> 1;
        };
    }
}

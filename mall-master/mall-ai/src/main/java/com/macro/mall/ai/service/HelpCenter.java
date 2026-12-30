package com.macro.mall.ai.service;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.ai.client.HelpVectorClient;
import com.macro.mall.ai.client.VectorStoreClient.VectorHit;
import com.macro.mall.ai.domain.AiChatResponse;
import com.macro.mall.ai.domain.HelpCitation;
import com.macro.mall.ai.gateway.AiGateway;
import com.macro.mall.common.annotation.RateLimit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/** 帮助中心与导购共享经核对的操作说明。向量只能命中当前文章 ID，不能提供回答正文。 */
@Service
public class HelpCenter {
    private static final Logger LOG = LoggerFactory.getLogger(HelpCenter.class);
    // 普通导购里也可能补发单号或联系方式。保留“3000-5000 元”等预算区间。
    private static final Pattern PRIVATE_DETAILS = Pattern.compile(
            "(?U)\\d{8,}|\\d{3}[\\s-]?\\d{4}[\\s-]?\\d{4}|手机号|联系电话|联系邮箱|[\\w.+-]@[\\w-]+\\.\\w+");
    private static final Pattern POLICY = Pattern.compile(
            "退(?!出|格)|换货|售后|保修|质保|保质期|三包|无理由|包换|过保|维修|返修|理赔|赔偿|补偿|保价"
            + "|运费险|包邮|免邮|免运费|运费谁|谁出运费|发票|拒收|坏了|破损|多久能换|换新|换一件|换一台"
            + "|(?i:refund|warranty|returns?\\b)");
    private static final Pattern HELP = Pattern.compile(
            "订单|下单后|已下单|待付|未付款|没付|付完款|已付款|付款后|收货|快递|包裹|发货|送达|到货|配送|邮寄"
            + "|运单|收件人|签收|收件地址|地址[填写改]|(怎么|如何|在哪|怎样).{0,8}(选择?|更换)(颜色|规格|型号)"
            + "|选颜色|取消购买|取消付款|撤单|不想买了|客服|帮助中心|服务规则|售前|券.{0,8}(抵扣|结账|不能用)");
    private static final Pattern UNDOCUMENTED = Pattern.compile(
            "多久|多少天|几天|什么时候|何时|哪天|几号|几点|明天|今天能|保证|承诺|时效|预计|能到吗|具体位置|实时轨迹"
            + "|(下单后|已下单|提交订单后|已付款|已支付|付完款|已发货).*(改|换).*(地址|收件人)"
            + "|取消(收藏|关注|订阅)|删除订单|运费(怎么|如何)(算|计算)|谁(付|承担)(邮费|运费)");
    private static final String UNKNOWN = "帮助中心没有这项说明，请向商家核实具体规则或订单情况。";
    private static final Set<String> AMBIGUOUS = Set.of("颜色", "型号", "取消");
    private static final double MIN_VECTOR_ONLY_SCORE = 0.62;

    private final List<Article> entries;
    private final List<HelpCitation> articles;
    private final HelpVectorClient vectors;
    private final AiGateway gateway;

    private record Article(long id, String title, String content, String topic, List<String> terms, String evidence) {
        HelpCitation citation() {
            return new HelpCitation(id, title, content);
        }

        boolean available() {
            return !"unavailable".equals(topic);
        }
    }

    public HelpCenter(@Value("classpath:help/articles.json") Resource source,
                      HelpVectorClient vectors, AiGateway gateway) throws IOException {
        this.vectors = vectors;
        this.gateway = gateway;
        try (InputStream input = source.getInputStream()) {
            entries = List.of(new ObjectMapper().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .readValue(input, Article[].class));
        }
        Set<Long> ids = new HashSet<>();
        if (entries.isEmpty()) throw new IllegalArgumentException("帮助语料为空");
        for (Article article : entries) {
            if (article.id() <= 0 || !ids.add(article.id()) || article.title().isBlank()
                    || article.content().isBlank() || !article.content().endsWith("。")
                    || article.topic().isBlank() || article.terms().isEmpty()
                    || article.terms().stream().anyMatch(String::isBlank) || article.evidence().isBlank()) {
                throw new IllegalArgumentException("帮助语料缺少必要字段或 ID 重复");
            }
        }
        articles = entries.stream().map(Article::citation).toList();
    }

    public List<HelpCitation> articles() {
        return articles;
    }

    @Scheduled(fixedDelayString = "${ai.vector.sync-interval-ms:60000}", initialDelay = 6000)
    public void sync() {
        if (!vectors.enabled()) return;
        Map<Long, String> texts = new LinkedHashMap<>();
        for (Article article : entries) {
            if (article.available()) {
                texts.put(article.id(), article.title() + " " + article.content() + " " + String.join(" ", article.terms()));
            }
        }
        try {
            vectors.sync(texts);
        } catch (RuntimeException ex) {
            LOG.warn("帮助索引同步失败，下轮重试 ({})", ex.getClass().getSimpleName());
        }
    }

    public boolean supports(String question) {
        if (PRIVATE_DETAILS.matcher(question).find()) return true;
        String text = normalized(question);
        if (POLICY.matcher(text).find() || HELP.matcher(text).find()) return true;
        // “型号”“颜色”和“取消”单独出现时，可能是购物或其他操作。
        return entries.stream().anyMatch(a -> text.equals(a.title())
                || a.terms().stream().filter(term -> !AMBIGUOUS.contains(term))
                        .anyMatch(text::contains));
    }

    @RateLimit(key = "ai", limit = 10, window = 60)
    public AiChatResponse answer(String question) {
        if (PRIVATE_DETAILS.matcher(question).find()) {
            return unanswered("请勿发送手机号、邮箱或完整单号。请在「我的订单」中查看订单详情，或去掉个人信息后咨询操作步骤。");
        }
        String text = normalized(question);
        // 缺少商家条款，先排除相关请求，避免用普通订单运费解释退货运费。
        if (POLICY.matcher(text).find()) {
            return unanswered("帮助中心暂未提供这项售后政策。请向商家核实适用条件、办理方式和相关费用。");
        }
        if (text.isEmpty() || text.length() > 500 || UNDOCUMENTED.matcher(text).find()) return unanswered(UNKNOWN);

        Map<String, Double> scores = similarities(text);
        Match best = null;
        for (Article article : entries) {
            if (!article.available()) continue;
            List<String> terms = article.terms().stream().filter(text::contains).toList();
            double semantic = scores.getOrDefault(Long.toString(article.id()), 0.0);
            if (terms.isEmpty() && !text.equals(article.title()) && semantic < MIN_VECTOR_ONLY_SCORE) continue;
            // 具体短语优先，向量帮助区分同一句中提到的多个操作。
            int longest = terms.stream().mapToInt(String::length).max().orElse(0);
            double rank = longest + Math.min(3, terms.size()) * 0.25 + semantic;
            // “我的订单”“订单号”常与更具体的请求同现，如“我的订单在哪查物流”。
            if (article.topic().equals("order") && !terms.isEmpty()) rank = 1 + semantic;
            if (article.topic().equals("cancel") && text.contains("取消")) rank += 4;
            if (article.topic().equals("seckill") && text.contains("秒杀")) rank += 4;
            if (text.equals(article.title())) rank += 10;
            if (best == null || rank > best.rank()) best = new Match(article, terms, semantic, rank);
        }
        if (best == null) return unanswered(UNKNOWN);
        HelpCitation citation = best.article().citation();
        AiChatResponse reply = gateway.help(citation, String.join("、", best.terms()));
        reply.setSource("help");
        reply.setSearchSource(best.terms().isEmpty() && !text.equals(citation.title()) ? "help_vector" :
                best.semantic() > 0 ? "help_hybrid" : "help_keyword");
        if (vectors.enabled() && scores.isEmpty()) reply.setDegraded(true);
        reply.setCitations(List.of(citation));
        reply.setRequestId(UUID.randomUUID().toString());
        return reply;
    }

    private record Match(Article article, List<String> terms, double semantic, double rank) {}

    private Map<String, Double> similarities(String text) {
        Map<String, Double> scores = new HashMap<>();
        if (!vectors.enabled()) return scores;
        try {
            for (VectorHit hit : vectors.search(text, 3)) {
                if (hit.getScore() != null && Double.isFinite(hit.getScore()) && hit.getScore() > 0) {
                    scores.put(hit.getId(), hit.getScore());
                }
            }
        } catch (RuntimeException ex) {
            LOG.warn("帮助向量检索不可用，保留本地关键词 ({})", ex.getClass().getSimpleName());
        }
        return scores;
    }

    private static String normalized(String input) {
        return input.replaceAll("(?U)\\s+", "").replaceAll("[0-9]{5,}", "");
    }

    private static AiChatResponse unanswered(String message) {
        AiChatResponse reply = new AiChatResponse();
        reply.setSource("help_unanswered");
        reply.setProvider("local");
        reply.setGatewaySource("local");
        reply.setSearchSource("help_none");
        reply.setAnswer(message);
        reply.setRequestId(UUID.randomUUID().toString());
        return reply;
    }
}

package com.campus.roombooking.service.impl;

import com.campus.roombooking.service.PurposeClassifier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 规则式借用理由识别。
 *
 * <p>判定顺序：空 / 太短且是含糊词 → 未知；在范围外清单 → 未知；
 * 命中且仅命中一个类别（allOf 每组至少一个词，needAny 至少一个词）→ 该类别；
 * 命中多个类别（多义）或一个都没命中 → 未知。任何未知都转人工，不直接拒绝。</p>
 */
@Slf4j
@Service
public class PurposeClassifierImpl implements PurposeClassifier {

    /** 含糊短文本的长度上限：整体不超过该字数且出现在 manualPhrases 中即视为含糊。 */
    private static final int SHORT_PURPOSE_CHARS = 12;

    private final Rules rules;

    public PurposeClassifierImpl(ObjectMapper objectMapper) {
        this.rules = loadRules(objectMapper);
    }

    private Rules loadRules(ObjectMapper objectMapper) {
        try (InputStream in = new ClassPathResource("review-rules.json").getInputStream()) {
            Rules loaded = objectMapper.readValue(in, Rules.class);
            if (loaded == null || loaded.categories == null) {
                throw new IllegalStateException("review-rules.json 内容为空");
            }
            return loaded;
        } catch (Exception e) {
            log.error("加载 review-rules.json 失败", e);
            throw new IllegalStateException("review-rules.json 缺失或格式错误", e);
        }
    }

    @Override
    public Result classify(String purpose, String declaredType) {
        String version = rules.version == null ? "v0" : rules.version;
        String text = purpose == null ? "" : purpose.trim();
        String declared = declaredType == null ? "" : declaredType.trim();
        if (!declared.isEmpty()) {
            // 选项声明为主：已知类别直接采用（轻校验只打抽查标记，不阻塞、不拒绝）
            for (Category category : rules.categories) {
                if (category.code.equals(declared)) {
                    boolean spotCheck = category.signals != null && !category.signals.isEmpty()
                            && !containsAny(text, category.signals);
                    String reason = "用户声明类别：" + category.label
                            + (spotCheck ? "（用途文本未见相关描述，标记抽查）" : "");
                    return new Result(category.code, category.label, category.priority,
                            version + "-declared", reason, spotCheck);
                }
            }
            // other 或其他未知声明值：转人工审核，不直接拒绝
            return unknown(version, "用户选择其他用途，需人工审核");
        }
        if (text.isEmpty()) {
            return unknown(version, "理由为空");
        }
        if (containsAny(text, rules.outOfScope)) {
            return unknown(version, "不属于本期自动识别的场景（班会 / 作业拍摄），需人工确认");
        }
        // 第一步：类别关键词命中（allOf 每组至少一个词）——多类别同时命中视为多义，转人工
        List<Category> keywordMatched = new ArrayList<>();
        for (Category category : rules.categories) {
            if (matchesAllOf(text, category)) {
                keywordMatched.add(category);
            }
        }
        if (keywordMatched.size() > 1) {
            return unknown(version, "理由同时符合多个类别，需人工确认");
        }
        if (keywordMatched.isEmpty()) {
            if (text.length() <= SHORT_PURPOSE_CHARS && containsAny(text, rules.manualPhrases)) {
                return unknown(version, "理由过于笼统（如“" + text + "”），需人工确认具体用途");
            }
            return unknown(version, "未识别出支持的借用场景（班会 / 作业拍摄），需人工确认");
        }
        // 第二步：完整性校验（needAny 至少一个词），描述不完整同样转人工
        Category category = keywordMatched.get(0);
        if (category.needAny != null && !category.needAny.isEmpty() && !containsAny(text, category.needAny)) {
            return unknown(version, "理由描述不完整，需人工确认具体安排");
        }
        return new Result(category.code, category.label, category.priority, version,
                "命中规则，自动识别为" + category.label, false);
    }

    private boolean matchesAllOf(String text, Category category) {
        if (category.allOf == null || category.allOf.isEmpty()) {
            return false;
        }
        for (List<String> group : category.allOf) {
            if (!containsAny(text, group)) {
                return false;
            }
        }
        return true;
    }

    private boolean containsAny(String text, List<String> words) {
        if (words == null) {
            return false;
        }
        for (String word : words) {
            if (word != null && !word.isEmpty() && text.contains(word)) {
                return true;
            }
        }
        return false;
    }

    private Result unknown(String version, String reason) {
        return new Result(CATEGORY_UNKNOWN, "无法自动识别", null, version, reason, false);
    }

    /** review-rules.json 的绑定结构。 */
    public static class Rules {
        public String version;
        public List<String> manualPhrases = List.of();
        public List<String> outOfScope = List.of();
        public List<Category> categories = List.of();
    }

    public static class Category {
        public String code;
        public String label;
        public Integer priority;
        public List<List<String>> allOf = List.of();
        public List<String> needAny = List.of();
        /** 声明该类别的“一致性信号词”：用途文本一个都不含时标记抽查（不阻塞）。 */
        public List<String> signals = List.of();
    }
}

package com.leego.analysis.session.recommendation;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 推荐上下文补丁合并与输入清洗组件。
 *
 * <p>它负责把模型提交的增量条件合并到当前快照，并限制文本长度、列表数量、
 * 重复项和用户事实格式；它不负责判断会话状态是否切换。</p>
 */
@Component
public class RecommendationContextMerger {

    /** 检索文本最大长度。 */
    private static final int MAX_QUERY_LENGTH = 200;
    /** 商品类别最大长度。 */
    private static final int MAX_CATEGORY_LENGTH = 80;
    /** 每类列表条件的最大条目数。 */
    private static final int MAX_LIST_ITEMS = 20;
    /** 单个列表条件的最大文本长度。 */
    private static final int MAX_ITEM_LENGTH = 100;
    /** 用户提供事实值的最大长度。 */
    private static final int MAX_FACT_VALUE_LENGTH = 300;

    public RecommendationContext merge(
            RecommendationContext current,
            RecommendationContextPatch patch
    ) {
        //第一步：标准化当前快照
        RecommendationContext base = normalize(current);
        if (patch == null) {
            return base;
        }
        //第二步：解析清除指令
/*什么是 EnumSet？
// 普通 HashSet（占用多）
Set<RecommendationContextField> set1 = new HashSet<>();
// EnumSet（位图实现，超快）*/

        Set<RecommendationContextField> clears = patch.getClearFields() == null
                || patch.getClearFields().isEmpty()
                ? EnumSet.noneOf(RecommendationContextField.class)
                : EnumSet.copyOf(patch.getClearFields());
//第三步：合并标量字段（queryText）
        String queryText = clears.contains(RecommendationContextField.QUERY_TEXT)
                ? null : base.getQueryText();
        if (patch.getQueryText() != null) {
            queryText = requireText(patch.getQueryText(), MAX_QUERY_LENGTH, "queryText");
        }
//第四步：合并复杂对象（category）
        RecommendationContext.SourcedText category = clears.contains(RecommendationContextField.CATEGORY)
                ? null : base.getCategory();
        if (patch.getCategory() != null) {
            category = normalizeCategory(patch.getCategory());
        }
//第五步：合并复杂对象（budget）
        RecommendationContext.BudgetRange budget = clears.contains(RecommendationContextField.BUDGET)
                ? null : base.getBudget();
        if (patch.getBudget() != null) {
            budget = normalizeBudget(patch.getBudget());
        }
//第六步：合并列表字段（重点！）
        List<String> useCases = mergeTextList(
                clears.contains(RecommendationContextField.USE_CASES) ? List.of() : base.getUseCases(),
                patch.getAddUseCases(), patch.getRemoveUseCases(), "useCases");
        List<String> mustHave = mergeTextList(
                clears.contains(RecommendationContextField.MUST_HAVE) ? List.of() : base.getMustHave(),
                patch.getAddMustHave(), patch.getRemoveMustHave(), "mustHave");
        List<String> preferences = mergeTextList(
                clears.contains(RecommendationContextField.PREFERENCES) ? List.of() : base.getPreferences(),
                patch.getAddPreferences(), patch.getRemovePreferences(), "preferences");
        List<String> exclude = mergeTextList(
                clears.contains(RecommendationContextField.EXCLUDE) ? List.of() : base.getExclude(),
                patch.getAddExclude(), patch.getRemoveExclude(), "exclude");
        List<Long> excludeProductIds = mergeIdList(
                clears.contains(RecommendationContextField.EXCLUDE_PRODUCT_IDS)
                        ? List.of() : base.getExcludeProductIds(),
                patch.getAddExcludeProductIds(), patch.getRemoveExcludeProductIds());
//    第七步：合并用户事实（最复杂）
        List<RecommendationContext.UserProvidedFact> facts = mergeFacts(
                clears.contains(RecommendationContextField.USER_PROVIDED_FACTS) ? List.of() : base.getUserProvidedFacts(),
                patch.getUserProvidedFacts(), patch.getRemoveUserProvidedFacts()
                );

        List<String> assumptions = replacementList(
                clears.contains(RecommendationContextField.ASSUMPTIONS) ? List.of() : base.getAssumptions(),
                patch.getAssumptions(), "assumptions");
        List<String> missingFields = replacementList(
                clears.contains(RecommendationContextField.MISSING_FIELDS) ? List.of() : base.getMissingFields(),
                patch.getMissingFields(), "missingFields");
//        第八步：返回新的不可变快照
        return RecommendationContext.builder()
                .schemaVersion(RecommendationContext.CURRENT_SCHEMA_VERSION)
                .queryText(queryText)
                .category(category)
                .budget(budget)
                .useCases(useCases)
                .mustHave(mustHave)
                .preferences(preferences)
                .exclude(exclude)
                .excludeProductIds(excludeProductIds)
                .userProvidedFacts(facts)
                .assumptions(assumptions)
                .missingFields(missingFields)
                .build();
    }

    public RecommendationContext normalize(RecommendationContext context) {
        if (context == null) {
            return RecommendationContext.empty();
        }
        Integer schemaVersion = context.getSchemaVersion();
        if (schemaVersion != null && schemaVersion != RecommendationContext.CURRENT_SCHEMA_VERSION) {
            throw new IllegalArgumentException("不支持的推荐条件版本: " + schemaVersion);
        }
        return RecommendationContext.builder()
                .schemaVersion(RecommendationContext.CURRENT_SCHEMA_VERSION)
                .queryText(optionalText(context.getQueryText(), MAX_QUERY_LENGTH, "queryText"))
                .category(context.getCategory() == null ? null : normalizeCategory(context.getCategory()))
                .budget(context.getBudget() == null ? null : normalizeBudget(context.getBudget()))
                .useCases(normalizeTextList(context.getUseCases(), "useCases"))
                .mustHave(normalizeTextList(context.getMustHave(), "mustHave"))
                .preferences(normalizeTextList(context.getPreferences(), "preferences"))
                .exclude(normalizeTextList(context.getExclude(), "exclude"))
                .excludeProductIds(normalizeIds(context.getExcludeProductIds()))
                .userProvidedFacts(normalizeFacts(context.getUserProvidedFacts()))
                .assumptions(normalizeTextList(context.getAssumptions(), "assumptions"))
                .missingFields(normalizeTextList(context.getMissingFields(), "missingFields"))
                .build();
    }

    private RecommendationContext.SourcedText normalizeCategory(RecommendationContext.SourcedText category) {
        if (category.getSource() == null) {
            throw new IllegalArgumentException("category.source 不能为空");
        }
        return RecommendationContext.SourcedText.builder()
                .value(requireText(category.getValue(), MAX_CATEGORY_LENGTH, "category.value"))
                .source(category.getSource())
                .build();
    }

    private RecommendationContext.BudgetRange normalizeBudget(RecommendationContext.BudgetRange budget) {
        if (budget.getSource() == null) {
            throw new IllegalArgumentException("budget.source 不能为空");
        }
        BigDecimal min = positiveAmount(budget.getMin(), "budget.min");
        BigDecimal max = positiveAmount(budget.getMax(), "budget.max");
        if (min == null && max == null) {
            throw new IllegalArgumentException("预算最小值和最大值不能同时为空");
        }
        if (min != null && max != null && min.compareTo(max) > 0) {
            throw new IllegalArgumentException("预算最小值不能大于最大值");
        }
        return RecommendationContext.BudgetRange.builder()
                .min(min)
                .max(max)
                .source(budget.getSource())
                .build();
    }

    private List<String> mergeTextList(
            List<String> current,//当前值
            List<String> additions,//新增值
            List<String> removals,//删除项
            String field//字段名称（用于抛异常时报错提示）
    ) {
        LinkedHashMap<String, String> values = indexedText(current, field);
        for (String removal : nullSafe(removals)) {
            String normalized = requireText(removal, MAX_ITEM_LENGTH, field + " removal");
            values.remove(key(normalized));
        }
        for (String addition : nullSafe(additions)) {
            String normalized = requireText(addition, MAX_ITEM_LENGTH, field + " addition");
            values.put(key(normalized), normalized);
        }
        requireListSize(values.size(), field);
        return List.copyOf(values.values());
    }

    private List<String> replacementList(List<String> current, List<String> replacement, String field) {
        return replacement == null ? List.copyOf(current) : normalizeTextList(replacement, field);
    }

    private List<String> normalizeTextList(List<String> values, String field) {
        LinkedHashMap<String, String> indexed = indexedText(values, field);
        requireListSize(indexed.size(), field);
        return List.copyOf(indexed.values());
    }

//indexedText() 方法（去重核心）
// 为什么用 LinkedHashMap？:业务意义： LinkedHashMap：保持插入顺序
//用户先说"游戏"，后说"办公"
//前端展示时应该保持这个顺序（游戏优先级更高）
    private LinkedHashMap<String, String> indexedText(List<String> values, String field) {
        LinkedHashMap<String, String> indexed = new LinkedHashMap<>();
        for (String value : nullSafe(values)) {
            String normalized = requireText(value, MAX_ITEM_LENGTH, field);
            indexed.put(key(normalized), normalized);
        }
        return indexed;
    }

    private List<Long> mergeIdList(List<Long> current, List<Long> additions, List<Long> removals) {
        LinkedHashMap<Long, Long> values = indexedIds(current);
        for (Long removal : nullSafe(removals)) {
            values.remove(requirePositiveId(removal));
        }
        for (Long addition : nullSafe(additions)) {
            Long id = requirePositiveId(addition);
            values.put(id, id);
        }
        requireListSize(values.size(), "excludeProductIds");
        return List.copyOf(values.values());
    }

    private List<Long> normalizeIds(List<Long> values) {
        LinkedHashMap<Long, Long> indexed = indexedIds(values);
        requireListSize(indexed.size(), "excludeProductIds");
        return List.copyOf(indexed.values());
    }

    private LinkedHashMap<Long, Long> indexedIds(List<Long> values) {
        LinkedHashMap<Long, Long> indexed = new LinkedHashMap<>();
        for (Long value : nullSafe(values)) {
            Long id = requirePositiveId(value);
            indexed.put(id, id);
        }
        return indexed;
    }

    private List<RecommendationContext.UserProvidedFact> mergeFacts(
            List<RecommendationContext.UserProvidedFact> current,
            List<RecommendationContext.UserProvidedFact> additions,
            List<RecommendationContextPatch.FactKey> removals
    ) {
        LinkedHashMap<String, RecommendationContext.UserProvidedFact> facts = indexedFacts(current);
        for (RecommendationContextPatch.FactKey removal : nullSafe(removals)) {
            if (removal == null) {
                throw new IllegalArgumentException("removeUserProvidedFacts 不能包含 null");
            }
            facts.remove(factKey(
                    requireText(removal.getSubject(), MAX_ITEM_LENGTH, "factKey.subject"),
                    requireText(removal.getField(), MAX_ITEM_LENGTH, "factKey.field")));
        }
        for (RecommendationContext.UserProvidedFact addition : nullSafe(additions)) {
            RecommendationContext.UserProvidedFact fact = normalizeFact(addition);
            facts.put(factKey(fact.getSubject(), fact.getField()), fact);
        }
        requireListSize(facts.size(), "userProvidedFacts");
        return List.copyOf(facts.values());
    }

    private List<RecommendationContext.UserProvidedFact> normalizeFacts(
            List<RecommendationContext.UserProvidedFact> values
    ) {
        LinkedHashMap<String, RecommendationContext.UserProvidedFact> indexed = indexedFacts(values);
        requireListSize(indexed.size(), "userProvidedFacts");
        return List.copyOf(indexed.values());
    }

    private LinkedHashMap<String, RecommendationContext.UserProvidedFact> indexedFacts(
            List<RecommendationContext.UserProvidedFact> values
    ) {
        LinkedHashMap<String, RecommendationContext.UserProvidedFact> indexed = new LinkedHashMap<>();
        for (RecommendationContext.UserProvidedFact value : nullSafe(values)) {
            RecommendationContext.UserProvidedFact fact = normalizeFact(value);
            indexed.put(factKey(fact.getSubject(), fact.getField()), fact);
        }
        return indexed;
    }

    private RecommendationContext.UserProvidedFact normalizeFact(
            RecommendationContext.UserProvidedFact fact
    ) {
        if (fact == null) {
            throw new IllegalArgumentException("userProvidedFacts 不能包含 null");
        }
        if (fact.getSource() != RecommendationSource.USER) {
            throw new IllegalArgumentException("用户提供事实的 source 必须为 USER");
        }
        return RecommendationContext.UserProvidedFact.builder()
                .subject(requireText(fact.getSubject(), MAX_ITEM_LENGTH, "fact.subject"))
                .field(requireText(fact.getField(), MAX_ITEM_LENGTH, "fact.field"))
                .value(requireText(fact.getValue(), MAX_FACT_VALUE_LENGTH, "fact.value"))
                .source(RecommendationSource.USER)
                .build();
    }

    private String optionalText(String value, int maxLength, String field) {
        return value == null || value.isBlank() ? null : requireText(value, maxLength, field);
    }

    private String requireText(String value, int maxLength, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " 不能为空");
        }
        String normalized = value.trim();
        if (normalized.length() > maxLength) {
            throw new IllegalArgumentException(field + " 不能超过 " + maxLength + " 个字符");
        }
        return normalized;
    }

    private BigDecimal positiveAmount(BigDecimal value, String field) {
        if (value != null && value.signum() <= 0) {
            throw new IllegalArgumentException(field + " 必须大于 0");
        }
        return value;
    }

    private Long requirePositiveId(Long value) {
        if (value == null || value <= 0) {
            throw new IllegalArgumentException("商品 ID 必须大于 0");
        }
        return value;
    }

    private void requireListSize(int size, String field) {
        if (size > MAX_LIST_ITEMS) {
            throw new IllegalArgumentException(field + " 最多包含 " + MAX_LIST_ITEMS + " 项");
        }
    }

    private String factKey(String subject, String field) {
        return key(subject) + "\u0000" + key(field);  //  \u0000 是 null 字符
    }

    private String key(String value) {
        return value.strip().toLowerCase(Locale.ROOT);
    }

    private <T> List<T> nullSafe(Collection<T> values) {
        return values == null ? List.of() : new ArrayList<>(values);
    }
}

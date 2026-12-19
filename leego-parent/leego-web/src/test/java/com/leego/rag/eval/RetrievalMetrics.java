package com.leego.rag.eval;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 检索评测指标。
 *
 * <p>相关度约定：grade 0 不相关，1 弱相关，2 强替代，3 精确匹配。
 * 主指标默认使用 {@code minGrade = 2}，即只把“强替代及以上”视为相关。</p>
 *
 * <p>指标对没有 qrels 的查询返回 {@link Double#NaN}，由调用方过滤，
 * 避免把“未标注”误算成“零分”。</p>
 */
final class RetrievalMetrics {

    private RetrievalMetrics() {
    }

    static <T> double recallAtK(List<T> ranked, Map<T, Integer> grades, int k, int minGrade) {
        Set<T> relevant = relevantIds(grades, minGrade);
        if (relevant.isEmpty()) {
            return Double.NaN;
        }
        long hit = ranked.stream()
                .limit(Math.max(0, k))
                .filter(relevant::contains)
                .count();
        return (double) hit / relevant.size();
    }

    static <T> double ndcgAtK(List<T> ranked, Map<T, Integer> grades, int k) {
        if (grades == null || grades.isEmpty()) {
            return Double.NaN;
        }
        List<Integer> idealGrades = grades.values().stream()
                .filter(Objects::nonNull)
                .sorted(Comparator.reverseOrder())
                .toList();
        double idealDcg = dcg(idealGrades, k);
        if (idealDcg <= 0) {
            return Double.NaN;
        }

        double actualDcg = 0;
        int limit = Math.min(Math.max(0, k), ranked.size());
        for (int i = 0; i < limit; i++) {
            int grade = gradeOf(ranked.get(i), grades);
            if (grade <= 0) {
                continue;
            }
            actualDcg += gain(grade) / log2(i + 2);
        }
        return actualDcg / idealDcg;
    }

    static <T> double mrr(List<T> ranked, Map<T, Integer> grades, int minGrade) {
        Set<T> relevant = relevantIds(grades, minGrade);
        if (relevant.isEmpty()) {
            return Double.NaN;
        }
        for (int i = 0; i < ranked.size(); i++) {
            if (relevant.contains(ranked.get(i))) {
                return 1.0 / (i + 1);
            }
        }
        return 0.0;
    }

    static <T> double precisionAtK(List<T> ranked, Map<T, Integer> grades, int k, int minGrade) {
        Set<T> relevant = relevantIds(grades, minGrade);
        if (relevant.isEmpty() || k <= 0) {
            return Double.NaN;
        }
        long hit = ranked.stream()
                .limit(k)
                .filter(relevant::contains)
                .count();
        return (double) hit / k;
    }

    /**
     * topK 中有报价的商品里，最低价不超过预算的比例。
     * 没有预算或没有任何报价时返回 NaN。
     */
    static double budgetComplianceAtK(
            List<Long> ranked,
            Map<Long, Double> minPrices,
            Double budget,
            int k
    ) {
        if (budget == null || budget <= 0) {
            return Double.NaN;
        }
        int considered = 0;
        int withinBudget = 0;
        for (Long productId : ranked.stream().limit(Math.max(0, k)).toList()) {
            Double price = minPrices.get(productId);
            if (price == null) {
                continue;
            }
            considered++;
            if (price <= budget) {
                withinBudget++;
            }
        }
        return considered == 0 ? Double.NaN : (double) withinBudget / considered;
    }

    /**
     * topK 中“已标注且 grade=0”的比例。
     * 未标注候选不计入分母，避免把未知当成误召回；用于专门观察无结果查询的假阳性。
     */
    static <T> double labeledFalsePositiveAtK(
            List<T> ranked,
            Map<T, Integer> grades,
            int k
    ) {
        if (grades == null || grades.isEmpty()) {
            return Double.NaN;
        }
        int labeled = 0;
        int zeros = 0;
        for (T id : ranked.stream().limit(Math.max(0, k)).toList()) {
            Integer grade = grades.get(id);
            if (grade == null) {
                continue;
            }
            labeled++;
            if (grade == 0) {
                zeros++;
            }
        }
        return labeled == 0 ? Double.NaN : (double) zeros / labeled;
    }

    static double mean(Collection<Double> values) {
        if (values == null || values.isEmpty()) {
            return Double.NaN;
        }
        List<Double> valid = values.stream()
                .filter(value -> value != null && !value.isNaN())
                .toList();
        if (valid.isEmpty()) {
            return Double.NaN;
        }
        return valid.stream().mapToDouble(Double::doubleValue).average().orElse(Double.NaN);
    }

    /** 线性插值百分位；空集合返回 NaN。 */
    static double percentile(List<Long> values, double percentile) {
        if (values == null || values.isEmpty()) {
            return Double.NaN;
        }
        List<Long> sorted = new ArrayList<>(values);
        sorted.sort(Long::compareTo);
        double p = Math.max(0, Math.min(100, percentile));
        if (sorted.size() == 1) {
            return sorted.get(0);
        }
        double position = p / 100.0 * (sorted.size() - 1);
        int lower = (int) Math.floor(position);
        int upper = (int) Math.ceil(position);
        double weight = position - lower;
        return sorted.get(lower) * (1 - weight) + sorted.get(upper) * weight;
    }

    private static <T> Set<T> relevantIds(Map<T, Integer> grades, int minGrade) {
        if (grades == null || grades.isEmpty()) {
            return Set.of();
        }
        return grades.entrySet().stream()
                .filter(entry -> entry.getValue() != null && entry.getValue() >= minGrade)
                .map(Map.Entry::getKey)
                .collect(Collectors.toSet());
    }

    private static <T> int gradeOf(T id, Map<T, Integer> grades) {
        Integer grade = grades.get(id);
        return grade == null ? 0 : Math.max(0, grade);
    }

    private static double dcg(List<Integer> grades, int k) {
        double sum = 0;
        int limit = Math.min(Math.max(0, k), grades.size());
        for (int i = 0; i < limit; i++) {
            int grade = grades.get(i) == null ? 0 : Math.max(0, grades.get(i));
            if (grade <= 0) {
                continue;
            }
            sum += gain(grade) / log2(i + 2);
        }
        return sum;
    }

    private static double gain(int grade) {
        return Math.pow(2, grade) - 1;
    }

    private static double log2(double value) {
        return Math.log(value) / Math.log(2);
    }
}
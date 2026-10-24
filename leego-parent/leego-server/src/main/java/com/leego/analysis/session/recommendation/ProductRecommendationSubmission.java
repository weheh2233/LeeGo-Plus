package com.leego.analysis.session.recommendation;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** 模型从本轮候选白名单中选择的推荐项；商品事实字段不由模型提交。 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class ProductRecommendationSubmission {
    private Long productId;
    private String reason;
    private List<String> matchedConditions;
    private List<String> missingInformation;
}

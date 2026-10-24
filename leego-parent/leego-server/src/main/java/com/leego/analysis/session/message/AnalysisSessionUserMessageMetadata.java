package com.leego.analysis.session.message;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.leego.analysis.session.state.AnalysisSessionAction;

/**
 * 用户消息中保存的请求级动作元数据。
 *
 * @param action 用户是否通过请求显式发起推荐流程
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AnalysisSessionUserMessageMetadata(AnalysisSessionAction action) {
}

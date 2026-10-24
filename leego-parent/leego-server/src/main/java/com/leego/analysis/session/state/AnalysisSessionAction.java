package com.leego.analysis.session.state;

/**
 * 用户通过请求参数显式指定的会话动作。
 *
 * <p>动作只作为强意图提示交给模型和会话编排层，不能绕过推荐条件校验，
 * 也不能直接把会话推进到可检索状态。</p>
 */
public enum AnalysisSessionAction {
    /** 开始为当前用户收集商品推荐条件。 */
    START_RECOMMENDATION
}

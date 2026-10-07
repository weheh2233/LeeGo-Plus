package com.leego.dto;

import lombok.Data;

/**
 * VIP 追问发送请求。
 */
@Data
public class AnalysisSessionMessageRequest {

    /** 用户本轮输入的自然语言内容。 */
    private String content;

    /** 客户端生成的请求幂等键。 */
    private String clientRequestId;

    /** 可选显式动作，当前支持 START_RECOMMENDATION。 */
    private String action;
}

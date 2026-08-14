package com.leego.dto;

import lombok.Data;

@Data
public class AnalysisSessionMessageRequest {

    private String content;

    private String clientRequestId;
}

package com.leego.records;

import java.util.List;

public record AnalysisSessionHistoryVO(
        List<AnalysisSessionMessageVO> list,
        boolean hasMore,
        Long nextCursor
) {
}

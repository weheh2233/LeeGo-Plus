package com.leego.records;
import java.util.List;
//用于构建缓存的json
//Redis 中实际保存的 JSON
//{
//    "schemaVersion": 1,
//        "candidates": [
//    {
//        "productId": 12,
//            "score": 0.031
//    },
//    {
//        "productId": 34,
//            "score": 0.028
//    }
//  ]
//}
public record CandidateCachePayload(
        int schemaVersion,
        List<CandidateCacheItem> candidates
) {
}


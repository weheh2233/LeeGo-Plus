package com.leego.records;

//缓存JSON里的"candidates": [
//    {
//      "productId": ,
//      "score":
//    },
public record CandidateCacheItem(
        Long productId,
        Double score
) {
}

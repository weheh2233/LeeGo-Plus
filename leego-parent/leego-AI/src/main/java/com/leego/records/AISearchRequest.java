package com.leego.records;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.web.multipart.MultipartFile;

/**
 * AI商品搜索请求Record - 用于 /api/v1/product/search 接口请求
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AISearchRequest(
        /**
         * 用户唯一标识（必填）
         */
        String userId,

        /**
         * 商品关键字（可选，若上传图片，此项可空）
         */
        String keyword,

        /**
         * 商品图片（可选，若传图片，AI将自动识别提取关键字）
         */
        MultipartFile image,

        /**
         * 用户预算（用于后续筛选，如：800）
         */
        Double budget,

        /**
         * 用户性别（用于推荐匹配，如：male/female）
         */
        String gender
) {
}

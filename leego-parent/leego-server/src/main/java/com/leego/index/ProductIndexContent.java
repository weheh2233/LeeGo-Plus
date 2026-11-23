package com.leego.index;

import cn.hutool.crypto.SecureUtil;
import com.leego.entity.Product;

/** 商品索引内容的统一口径：向量和 ES 共用同一套文本/哈希，避免两边各算一份后漂移。 */
public final class ProductIndexContent {

    private ProductIndexContent() {
    }

    /**
     * 语义文本：只包含影响向量检索的字段，价格和规格不参与。
     * <p>必须与 ProductMapper.selectNeedReindex 里的 MD5(CONCAT(...)) 完全一致。</p>
     */
    public static String semanticText(Product product) {
        return String.join("\n",
                "商品名称: " + nullToEmpty(product.getName()),
                "品牌: " + nullToEmpty(product.getBrand()),
                "分类: " + nullToEmpty(product.getCategory()),
                "商品描述: " + nullToEmpty(product.getDescription()));
    }

    /** 关键词文本：包含 ES 文档实际参与检索的字段。 */
    public static String keywordText(Product product) {
        return String.join("\n",
                "编码: " + nullToEmpty(product.getProductCode()),
                "名称: " + nullToEmpty(product.getName()),
                "品牌: " + nullToEmpty(product.getBrand()),
                "分类: " + nullToEmpty(product.getCategory()),
                "描述: " + nullToEmpty(product.getDescription()),
                "规格: " + nullToEmpty(product.getSpecification()));
    }

    /** 语义哈希，用于 product_index_state 的增量比对。 */
    public static String semanticHash(Product product) {
        return SecureUtil.md5(semanticText(product));
    }

    /** 关键词哈希，写入 ES 文档的 contentHash。 */
    public static String keywordHash(Product product) {
        return SecureUtil.md5(keywordText(product));
    }

    // NULL 统一转空串，保证 Java 与 SQL 拼接结果一致。
    static String nullToEmpty(String value) {
        return value != null ? value : "";
    }
}

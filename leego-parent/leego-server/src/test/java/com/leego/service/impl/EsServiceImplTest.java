package com.leego.service.impl;

import com.leego.entity.Product;
import com.leego.index.ProductIndexContent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EsServiceImplTest {

    @Test
    void keywordDocumentCarriesContentHash() {
        Product product = new Product();
        product.setId(1L);
        product.setProductCode("code");
        product.setName("商品");
        product.setBrand("品牌");
        product.setCategory("分类");
        product.setDescription("描述");
        product.setSpecification("{\"color\":\"黑\"}");

        EsServiceImpl.ProductKeywordDocument document =
                EsServiceImpl.ProductKeywordDocument.from(product, "product-keyword-v1");

        assertEquals(ProductIndexContent.keywordHash(product), document.contentHash());
        assertEquals("product-keyword-v1", document.indexVersion());
        assertEquals(1L, document.productId());
    }
}

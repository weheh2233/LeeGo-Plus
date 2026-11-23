package com.leego.index;

import cn.hutool.crypto.SecureUtil;
import com.leego.entity.Product;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class ProductIndexContentTest {

    @Test
    void semanticTextMatchesSqlMd5Formula() {
        Product product = product(1L, "code", "测试商品", "测试品牌", "测试分类", "测试描述", "{\"color\":\"黑\"}");

        String text = "商品名称: 测试商品\n品牌: 测试品牌\n分类: 测试分类\n商品描述: 测试描述";
        assertEquals(text, ProductIndexContent.semanticText(product));
        assertEquals(SecureUtil.md5(text), ProductIndexContent.semanticHash(product));
    }

    @Test
    void semanticTextTreatsNullAsEmpty() {
        Product product = new Product();
        product.setId(1L);
        product.setName("只有名称");
        assertEquals("商品名称: 只有名称\n品牌: \n分类: \n商品描述: ",
                ProductIndexContent.semanticText(product));
    }

    @Test
    void semanticHashIgnoresNonSemanticFields() {
        Product a = product(1L, "code", "name", "brand", "category", "desc", "spec");
        Product b = product(1L, "code", "name", "brand", "category", "desc", "spec");
        b.setSearchCount(999);
        b.setMainImage("https://example.com/a.png");
        b.setProductCode("another-code");

        assertEquals(ProductIndexContent.semanticHash(a), ProductIndexContent.semanticHash(b));
    }

    @Test
    void keywordHashChangesWithEveryIndexedField() {
        Product base = product(1L, "code", "name", "brand", "category", "desc", "spec");
        String hash = ProductIndexContent.keywordHash(base);

        assertNotEquals(hash, ProductIndexContent.keywordHash(
                product(1L, "code2", "name", "brand", "category", "desc", "spec")));
        assertNotEquals(hash, ProductIndexContent.keywordHash(
                product(1L, "code", "name2", "brand", "category", "desc", "spec")));
        assertNotEquals(hash, ProductIndexContent.keywordHash(
                product(1L, "code", "name", "brand2", "category", "desc", "spec")));
        assertNotEquals(hash, ProductIndexContent.keywordHash(
                product(1L, "code", "name", "brand", "category2", "desc", "spec")));
        assertNotEquals(hash, ProductIndexContent.keywordHash(
                product(1L, "code", "name", "brand", "category", "desc2", "spec")));
        assertNotEquals(hash, ProductIndexContent.keywordHash(
                product(1L, "code", "name", "brand", "category", "desc", "spec2")));
    }

    private static Product product(Long id,
                                   String code,
                                   String name,
                                   String brand,
                                   String category,
                                   String description,
                                   String specification) {
        Product product = new Product();
        product.setId(id);
        product.setProductCode(code);
        product.setName(name);
        product.setBrand(brand);
        product.setCategory(category);
        product.setDescription(description);
        product.setSpecification(specification);
        return product;
    }
}

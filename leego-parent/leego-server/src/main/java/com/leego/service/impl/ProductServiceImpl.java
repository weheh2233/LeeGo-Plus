package com.leego.service.impl;

import com.leego.entity.Product;
import com.leego.exception.BusinessException;
import com.leego.mapper.ProductMapper;
import com.leego.service.ProductIndexSyncService;
import com.leego.service.ProductService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/** 商品增删改查；单条 SQL 自动提交，写完后把 id 放进索引待同步集合。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProductServiceImpl implements ProductService {

    private final ProductMapper productMapper;
    private final ProductIndexSyncService productIndexSyncService;

    @Override
    public List<Product> list() {
        return productMapper.selectAll();
    }

    @Override
    public Product getById(Long id) {
        Product product = productMapper.selectById(id);
        if (product == null) {
            throw new BusinessException(404, "商品不存在");
        }
        return product;
    }

    @Override
    public Product create(Product product) {
        if (product == null || !hasText(product.getProductCode()) || !hasText(product.getName())) {
            throw new BusinessException(400, "商品编码和名称不能为空");
        }
        if (product.getSearchCount() == null) {
            product.setSearchCount(0);
        }
        productMapper.insert(product);
        enqueueQuietly(product.getId());
        return product;
    }

    @Override
    public Product update(Long id, Product product) {
        if (product == null) {
            throw new BusinessException(400, "商品信息不能为空");
        }
        Product existing = getById(id);

        // 没传的字段沿用原值，方便后台表单做局部提交。
        if (!hasText(product.getProductCode())) {
            product.setProductCode(existing.getProductCode());
        }
        if (!hasText(product.getName())) {
            product.setName(existing.getName());
        }
        if (product.getBrand() == null) {
            product.setBrand(existing.getBrand());
        }
        if (product.getCategory() == null) {
            product.setCategory(existing.getCategory());
        }
        if (product.getMainImage() == null) {
            product.setMainImage(existing.getMainImage());
        }
        if (product.getDescription() == null) {
            product.setDescription(existing.getDescription());
        }
        if (product.getSpecification() == null) {
            product.setSpecification(existing.getSpecification());
        }
        if (product.getSearchCount() == null) {
            product.setSearchCount(existing.getSearchCount());
        }

        product.setId(id);
        productMapper.updateById(product);
        enqueueQuietly(id);
        return productMapper.selectById(id);
    }

    @Override
    public void delete(Long id) {
        getById(id);
        productMapper.deleteById(id);
        enqueueQuietly(id);
    }

    // 入队失败不阻断商品写入，下一轮对账会补上。
    private void enqueueQuietly(Long productId) {
        try {
            productIndexSyncService.enqueueProductChanged(productId);
        } catch (Exception ex) {
            log.warn("商品索引入队失败，等待对账兜底，productId={}", productId, ex);
        }
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}

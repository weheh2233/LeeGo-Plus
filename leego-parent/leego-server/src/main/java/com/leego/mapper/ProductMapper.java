package com.leego.mapper;

import com.leego.entity.Product;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Result;
import org.apache.ibatis.annotations.Results;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

@Mapper
public interface ProductMapper {
    
    @Select("""
        SELECT 
            p.id,
            p.product_code,
            p.name,
            p.shop_name,
            p.main_image,
            p.category,
            p.sub_category, 
            p.brand,
            p.description,
            pp.platform_id,
            pf.name AS platform_name,
            pp.price,
            pp.original_price,
            pp.sales
        FROM product p
        LEFT JOIN platform_price pp ON p.id = pp.product_id AND pp.is_available = 1
        LEFT JOIN platform pf ON pp.platform_id = pf.id
        ORDER BY p.id
        """)
    @Results(id = "ProductWithPriceResult", value = {
        @Result(property = "id", column = "id"),
        @Result(property = "productCode", column = "product_code"),
        @Result(property = "name", column = "name"),
        @Result(property = "shopName", column = "shop_name"),
        @Result(property = "mainImage", column = "main_image"),
        @Result(property = "category", column = "category"),
        @Result(property = "subCategory", column = "sub_category"),
        @Result(property = "brand", column = "brand"),
        @Result(property = "description", column = "description"),
        @Result(property = "createdAt", column = "created_at"),
        @Result(property = "updatedAt", column = "updated_at")
    })
    List<Map<String, Object>> selectAllWithPrice();


    @Select("SELECT id, name, main_image FROM product WHERE id = #{id}")
    @Results({
        @Result(property = "id", column = "id"),
        @Result(property = "name", column = "name"),
        @Result(property = "mainImage", column = "main_image")
    })
    Product selectById(@Param("id") Long id);
}

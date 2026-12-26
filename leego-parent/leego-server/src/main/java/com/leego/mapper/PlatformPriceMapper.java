package com.leego.mapper;

import com.leego.entity.PlatformPrice;
import org.apache.ibatis.annotations.*;

import java.util.List;

/**
 * 平台价格 Mapper
 * 管理商品在各平台的报价信息
 */
@Mapper
public interface PlatformPriceMapper {

    /**
     * 根据商品ID查询所有平台价格
     */
    @Select("""
        SELECT pp.*, pf.code AS platform_code, pf.name AS platform_name
        FROM platform_price pp
        LEFT JOIN platform pf ON pp.platform_id = pf.id
        WHERE pp.product_id = #{productId} AND pp.is_available = 1
        ORDER BY pp.price ASC
        """)
    @Results(id = "platformPriceResultMap", value = {
        @Result(property = "id", column = "id"),
        @Result(property = "productId", column = "product_id"),
        @Result(property = "platformId", column = "platform_id"),
        @Result(property = "shopName", column = "shop_name"),
        @Result(property = "price", column = "price"),
        @Result(property = "originalPrice", column = "original_price"),
        @Result(property = "sales", column = "sales"),
        @Result(property = "productUrl", column = "product_url"),
        @Result(property = "couponInfo", column = "coupon_info"),
        @Result(property = "isAvailable", column = "is_available"),
        @Result(property = "updatedAt", column = "updated_at")
    })
    List<PlatformPrice> selectByProductId(@Param("productId") Long productId);

    /** Fetch available prices for a whole result page in one query. */
    @Select({
        "<script>",
        "SELECT pp.*, pf.code AS platform_code, pf.name AS platform_name",
        "FROM platform_price pp",
        "LEFT JOIN platform pf ON pp.platform_id = pf.id",
        "WHERE pp.is_available = 1 AND pp.product_id IN",
        "<foreach collection='productIds' item='id' open='(' separator=',' close=')'>",
        "#{id}",
        "</foreach>",
        "ORDER BY pp.product_id, pp.price ASC",
        "</script>"
    })
    @ResultMap("platformPriceResultMap")
    List<PlatformPrice> selectAvailableByProductIds(@Param("productIds") List<Long> productIds);

    /** Aggregate the same available-price rows used by the existing per-product queries. */
    @Select({
        "<script>",
        "SELECT product_id, COUNT(*) AS available_count,",
        "<choose>",
        "<when test='includeMinPrice'>MIN(price) AS min_price</when>",
        "<otherwise>NULL AS min_price</otherwise>",
        "</choose>",
        "FROM platform_price",
        "WHERE is_available = 1 AND product_id IN",
        "<foreach collection='productIds' item='id' open='(' separator=',' close=')'>",
        "#{id}",
        "</foreach>",
        "GROUP BY product_id",
        "</script>"
    })
    @Results({
        @Result(property = "productId", column = "product_id"),
        @Result(property = "minPrice", column = "min_price"),
        @Result(property = "availableCount", column = "available_count")
    })
    List<ProductPriceStats> selectAvailableStatsByProductIds(
            @Param("productIds") List<Long> productIds,
            @Param("includeMinPrice") boolean includeMinPrice);

    /**
     * 查询商品的最低价格
     */
    @Select("""
        SELECT MIN(price) FROM platform_price
        WHERE product_id = #{productId} AND is_available = 1
        """)
    Double selectMinPriceByProductId(@Param("productId") Long productId);

    /**
     * 根据商品ID和平台ID查询价格
     */
    @Select("""
        SELECT * FROM platform_price
        WHERE product_id = #{productId} AND platform_id = #{platformId}
        """)
    PlatformPrice selectByProductIdAndPlatformId(
        @Param("productId") Long productId,
        @Param("platformId") Integer platformId
    );

    /**
     * 插入平台价格
     */
    @Insert("""
        INSERT INTO platform_price (product_id, platform_id, shop_name, price,
                                     original_price, sales, product_url, is_available)
        VALUES (#{productId}, #{platformId}, #{shopName}, #{price},
                #{originalPrice}, #{sales}, #{productUrl}, #{isAvailable})
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(PlatformPrice platformPrice);

    /**
     * 批量插入平台价格
     */
    @Insert({
        "<script>",
        "INSERT INTO platform_price (product_id, platform_id, shop_name, price, is_available)",
        "VALUES",
        "<foreach collection='list' item='item' separator=','>",
        "(#{item.productId}, #{item.platformId}, #{item.shopName}, #{item.price}, #{item.isAvailable})",
        "</foreach>",
        "</script>"
    })
    int batchInsert(@Param("list") List<PlatformPrice> prices);

    /**
     * 更新平台价格
     */
    @Update("""
        UPDATE platform_price
        SET shop_name = #{shopName},
            price = #{price},
            original_price = #{originalPrice},
            sales = #{sales},
            product_url = #{productUrl},
            coupon_info = #{couponInfo},
            is_available = #{isAvailable},
            updated_at = NOW()
        WHERE id = #{id}
        """)
    int updateById(PlatformPrice platformPrice);

    /**
     * 更新价格（简化版）
     */
    @Update("""
        UPDATE platform_price
        SET price = #{price}, updated_at = NOW()
        WHERE product_id = #{productId} AND platform_id = #{platformId}
        """)
    int updatePrice(
        @Param("productId") Long productId,
        @Param("platformId") Integer platformId,
        @Param("price") Double price
    );

    /**
     * 删除平台价格
     */
    @Delete("DELETE FROM platform_price WHERE id = #{id}")
    int deleteById(@Param("id") Long id);

    /**
     * 删除商品的所有平台价格
     */
    @Delete("DELETE FROM platform_price WHERE product_id = #{productId}")
    int deleteByProductId(@Param("productId") Long productId);

    /**
     * 统计商品的平台报价数量
     */
    @Select("""
        SELECT COUNT(*) FROM platform_price
        WHERE product_id = #{productId} AND is_available = 1
        """)
    int countByProductId(@Param("productId") Long productId);
}

package com.leego.mapper;

import com.leego.entity.Product;
import com.leego.entity.ProductKeywordHit;
import org.apache.ibatis.annotations.*;

import java.util.List;

/**
 * 商品 Mapper
 * 商品是 MySQL 事实源，Redis 向量索引从这里派生
 */
@Mapper
public interface ProductMapper {

    /**
     * 根据 ID 查询商品（完整字段）
     */
    @Select("""
        SELECT id, product_code, name, brand, category, main_image,
               description, specification, search_count, created_at, updated_at
        FROM product
        WHERE id = #{id}
        """)
    Product selectById(@Param("id") Long id);

    /**
     * 批量根据ID查询商品
     */
    @Select({
        "<script>",
        "SELECT id, product_code, name, brand, category, main_image,",
        "       description, specification, search_count, created_at, updated_at",
        "FROM product",
        "WHERE id IN",
        "<foreach collection='ids' item='id' open='(' separator=',' close=')'>",
        "#{id}",
        "</foreach>",
        "</script>"
    })
    List<Product> selectBatchIds(@Param("ids") List<Long> ids);

    /**
    @Select("SELECT * FROM product WHERE product_code = #{productCode}")
    Product selectByCode(@Param("productCode") String productCode);

    /**
     * 查询所有商品
     */
    @Select("SELECT * FROM product ORDER BY id")
    List<Product> selectAll();

    /**
     * 查询需要重新索引的商品
     * - 新增商品（index_state 中不存在）
     * - 内容变化的商品（contentHash 不匹配）
     * - 索引失败的商品（status = 0）
     * - 索引版本过期的商品
     */
    @Select("""
        SELECT p.*
        FROM product p
        LEFT JOIN product_index_state s ON p.id = s.product_id
        WHERE s.product_id IS NULL
           OR s.status = 0
           OR s.index_version != #{indexVersion}
           OR s.embedding_model != #{embeddingModel}
           OR MD5(CONCAT(
               '商品名称: ', COALESCE(p.name, ''), CHAR(10),
               '品牌: ', COALESCE(p.brand, ''), CHAR(10),
               '分类: ', COALESCE(p.category, ''), CHAR(10),
               '商品描述: ', COALESCE(p.description, '')
           )) != s.content_hash
        ORDER BY p.id
        """)
    List<Product> selectNeedReindex(
        @Param("indexVersion") String indexVersion,
        @Param("embeddingModel") String embeddingModel
    );

    /**
     * 根据品牌查询商品
     */
    @Select("SELECT * FROM product WHERE brand = #{brand} ORDER BY id")
    List<Product> selectByBrand(@Param("brand") String brand);

    /**
     * 根据分类查询商品
     */
    @Select("SELECT * FROM product WHERE category = #{category} ORDER BY id")
    List<Product> selectByCategory(@Param("category") String category);

    /**
     * 全文搜索（关键词召回）
     */
    @Select("""
        SELECT id AS productId,
               MATCH(name, brand, category)
                   AGAINST(#{keyword} IN NATURAL LANGUAGE MODE) AS relevance
        FROM product
        WHERE MATCH(name, brand, category)
              AGAINST(#{keyword} IN NATURAL LANGUAGE MODE)
        ORDER BY relevance DESC, search_count DESC
        LIMIT #{limit}
        """)
    List<ProductKeywordHit> fullTextSearch(
        @Param("keyword") String keyword,
        @Param("limit") int limit
    );

    /** 单字查询的关键词兜底，避免 ngram-token-size=2 无法产生 token。 */
    @Select("""
        SELECT id AS productId,
               CASE
                   WHEN name LIKE CONCAT('%', #{keyword}, '%') THEN 3.0
                   WHEN brand LIKE CONCAT('%', #{keyword}, '%') THEN 2.0
                   WHEN category LIKE CONCAT('%', #{keyword}, '%') THEN 1.0
                   ELSE 0.0
               END AS relevance
        FROM product
        WHERE name LIKE CONCAT('%', #{keyword}, '%')
           OR brand LIKE CONCAT('%', #{keyword}, '%')
           OR category LIKE CONCAT('%', #{keyword}, '%')
        ORDER BY relevance DESC, search_count DESC, id ASC
        LIMIT #{limit}
        """)
    List<ProductKeywordHit> shortKeywordSearch(
        @Param("keyword") String keyword,
        @Param("limit") int limit
    );

    /**
     * 插入商品
     */
    @Insert("""
        INSERT INTO product (product_code, name, brand, category, main_image,
                             description, specification, search_count)
        VALUES (#{productCode}, #{name}, #{brand}, #{category}, #{mainImage},
                #{description}, #{specification}, #{searchCount})
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(Product product);

    /**
     * 批量插入商品
     */
    @Insert({
        "<script>",
        "INSERT INTO product (product_code, name, brand, category, main_image, description, specification)",
        "VALUES",
        "<foreach collection='list' item='item' separator=','>",
        "(#{item.productCode}, #{item.name}, #{item.brand}, #{item.category}, ",
        "#{item.mainImage}, #{item.description}, #{item.specification})",
        "</foreach>",
        "</script>"
    })
    int batchInsert(@Param("list") List<Product> products);

    /**
     * 更新商品
     */
    @Update("""
        UPDATE product
        SET product_code = #{productCode},
            name = #{name},
            brand = #{brand},
            category = #{category},
            main_image = #{mainImage},
            description = #{description},
            specification = #{specification},
            search_count = #{searchCount},
            updated_at = NOW()
        WHERE id = #{id}
        """)
    int updateById(Product product);

    /**
     * 增加搜索次数
     */
    // updated_at = updated_at 用于阻止 ON UPDATE CURRENT_TIMESTAMP：搜索计数变化不代表商品内容变化，
    // 不应污染增量同步使用的时间水位。价格变化同样不在 product 表，不会影响索引。
    @Update("UPDATE product SET search_count = search_count + 1, updated_at = updated_at WHERE id = #{id}")
    int incrementSearchCount(@Param("id") Long id);

    /**
     * 批量增加搜索次数
     */
    @Update({
        "<script>",
        "UPDATE product SET search_count = search_count + 1, updated_at = updated_at WHERE id IN",
        "<foreach collection='ids' item='id' open='(' separator=',' close=')'>",
        "#{id}",
        "</foreach>",
        "</script>"
    })
    int batchIncrementSearchCount(@Param("ids") List<Long> ids);

    /**
     * 删除商品
     */
    @Delete("DELETE FROM product WHERE id = #{id}")
    int deleteById(@Param("id") Long id);

    /**
     * 统计商品数量
     */
    @Select("SELECT COUNT(*) FROM product")
    int count();

    /**
     * 统计指定分类的商品数量
     */
    @Select("SELECT COUNT(*) FROM product WHERE category = #{category}")
    int countByCategory(@Param("category") String category);
}

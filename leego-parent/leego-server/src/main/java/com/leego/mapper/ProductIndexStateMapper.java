package com.leego.mapper;

import com.leego.entity.ProductIndexState;
import org.apache.ibatis.annotations.*;

import java.util.List;

/**
 * 商品向量索引状态 Mapper
 * 用于跟踪商品向量化状态，支持幂等同步和增量更新
 */
@Mapper
public interface ProductIndexStateMapper {

    /**
     * 根据商品ID查询索引状态
     */
    @Select("""
        SELECT * FROM product_index_state
        WHERE product_id = #{productId}
        """)
    ProductIndexState selectByProductId(@Param("productId") Long productId);

    /**
     * 查询所有索引状态
     */
    @Select("SELECT * FROM product_index_state ORDER BY indexed_at DESC")
    List<ProductIndexState> selectAll();

    /**
     * 按商品 ID 批量查询索引状态，调用方负责按 1000 个 ID 分块。
     */
    @Select({
        "<script>",
        "SELECT * FROM product_index_state WHERE product_id IN",
        "<foreach collection='productIds' item='id' open='(' separator=',' close=')'>",
        "#{id}",
        "</foreach>",
        "</script>"
    })
    List<ProductIndexState> selectByProductIds(@Param("productIds") List<Long> productIds);

    /**
     * 查询指定版本的索引状态
     */
    @Select("""
        SELECT * FROM product_index_state
        WHERE index_version = #{indexVersion}
        """)
    List<ProductIndexState> selectByIndexVersion(@Param("indexVersion") String indexVersion);

    /**
     * 查询索引失败的商品
     */
    @Select("SELECT * FROM product_index_state WHERE status = 0")
    List<ProductIndexState> selectFailed();

    /**
     * 插入或更新索引状态（Upsert）
     * 如果 product_id 存在则更新，否则插入
     */
    @Insert("""
        INSERT INTO product_index_state
        (product_id, content_hash, index_version, embedding_model, indexed_at, status, error_message)
        VALUES (#{productId}, #{contentHash}, #{indexVersion}, #{embeddingModel}, #{indexedAt}, #{status}, #{errorMessage})
        ON DUPLICATE KEY UPDATE
            content_hash = VALUES(content_hash),
            index_version = VALUES(index_version),
            embedding_model = VALUES(embedding_model),
            indexed_at = VALUES(indexed_at),
            status = VALUES(status),
            error_message = VALUES(error_message)
        """)
    int upsert(ProductIndexState state);

    /**
     * 批量 Upsert
     */
    @Insert({
        "<script>",
        "INSERT INTO product_index_state (product_id, content_hash, index_version, embedding_model, indexed_at, status, error_message)",
        "VALUES",
        "<foreach collection='list' item='item' separator=','>",
        "(#{item.productId}, #{item.contentHash}, #{item.indexVersion}, #{item.embeddingModel}, #{item.indexedAt}, #{item.status}, #{item.errorMessage})",
        "</foreach>",
        "ON DUPLICATE KEY UPDATE",
        "content_hash = VALUES(content_hash),",
        "index_version = VALUES(index_version),",
        "embedding_model = VALUES(embedding_model),",
        "indexed_at = VALUES(indexed_at),",
        "status = VALUES(status),",
        "error_message = VALUES(error_message)",
        "</script>"
    })
    int batchUpsert(@Param("list") List<ProductIndexState> states);

    /**
     * 更新索引状态
     */
    @Update("""
        UPDATE product_index_state
        SET content_hash = #{contentHash},
            index_version = #{indexVersion},
            embedding_model = #{embeddingModel},
            indexed_at = #{indexedAt},
            status = #{status},
            error_message = #{errorMessage}
        WHERE product_id = #{productId}
        """)
    int updateByProductId(ProductIndexState state);

    /**
     * 更新状态为失败
     */
    @Update("""
        UPDATE product_index_state
        SET status = 0, error_message = #{errorMessage}
        WHERE product_id = #{productId}
        """)
    int updateStatusToFailed(
        @Param("productId") Long productId,
        @Param("errorMessage") String errorMessage
    );


    /**
     * 删除索引状态
     */
    @Delete("DELETE FROM product_index_state WHERE product_id = #{productId}")
    int deleteByProductId(@Param("productId") Long productId);

    /**
     * 删除指定版本的索引状态
     */
    @Delete("DELETE FROM product_index_state WHERE index_version = #{indexVersion}")
    int deleteByIndexVersion(@Param("indexVersion") String indexVersion);

    /**
     * 统计索引状态
     */
    @Select("SELECT COUNT(*) FROM product_index_state WHERE status = #{status}")
    int countByStatus(@Param("status") Integer status);

    /**
     * 统计指定版本的索引数量
     */
    @Select("SELECT COUNT(*) FROM product_index_state WHERE index_version = #{indexVersion}")
    int countByIndexVersion(@Param("indexVersion") String indexVersion);

    /**
     * 查询索引版本分布
     */
    @Select("""
        SELECT index_version, COUNT(*) as count
        FROM product_index_state
        GROUP BY index_version
        """)
    List<java.util.Map<String, Object>> countGroupByIndexVersion();
}

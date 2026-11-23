package com.leego.mapper;

import com.leego.entity.ProductAiAnalysis;
import org.apache.ibatis.annotations.*;

import java.util.List;

/**
 * 商品AI分析 Mapper
 * 管理基于程序评分和证据增强的个人消费决策分析结果
 */
@Mapper
public interface ProductAiAnalysisMapper {

    /**
     * 根据分析ID查询
     */
    @Select("SELECT * FROM product_ai_analysis WHERE analysis_id = #{analysisId}")
    ProductAiAnalysis selectByAnalysisId(@Param("analysisId") String analysisId);

    @Select("""
        SELECT id,
               analysis_id AS analysisId,
               product_id AS productId,
               user_id AS userId,
               query_id AS queryId,
               budget,
               ligou_value AS ligouValue,
               ligou_level AS ligouLevel,
               score_breakdown AS scoreBreakdown,
               evidence_confidence AS evidenceConfidence,
               summary,
               risks,
               alternatives,
               model,
               prompt_version AS promptVersion,
               scoring_version AS scoringVersion,
               created_at AS createdAt
        FROM product_ai_analysis
        WHERE analysis_id = #{analysisId}
          AND user_id = #{userId}
        """)
    ProductAiAnalysis selectOwnedByAnalysisId(
            @Param("analysisId") String analysisId,
            @Param("userId") Long userId
    );

    /**
     * 根据主键ID查询
     */
    @Select("SELECT * FROM product_ai_analysis WHERE id = #{id}")
    ProductAiAnalysis selectById(@Param("id") Long id);

    /**
     * 根据商品ID查询所有分析记录
     */
    @Select("""
        SELECT * FROM product_ai_analysis
        WHERE product_id = #{productId}
        ORDER BY created_at DESC
        """)
    List<ProductAiAnalysis> selectByProductId(@Param("productId") Long productId);

    /**
     * 根据用户ID查询分析历史
     */
    @Select("""
        SELECT * FROM product_ai_analysis
        WHERE user_id = #{userId}
        ORDER BY created_at DESC
        LIMIT #{limit}
        """)
    List<ProductAiAnalysis> selectByUserId(
        @Param("userId") Long userId,
        @Param("limit") int limit
    );

    /**
     * 根据商品ID和用户ID查询最近的分析
     */
    @Select("""
        SELECT * FROM product_ai_analysis
        WHERE product_id = #{productId} AND user_id = #{userId}
        ORDER BY created_at DESC
        LIMIT 1
        """)
    ProductAiAnalysis selectLatestByProductIdAndUserId(
        @Param("productId") Long productId,
        @Param("userId") Long userId
    );


    /**
     * 根据商品、用户和搜索上下文查询最近的分析快照（用于复用，避免重复分析）
     */
    @Select("""
        SELECT * FROM product_ai_analysis
        WHERE product_id = #{productId}
          AND user_id = #{userId}
          AND query_id = #{queryId}
        ORDER BY created_at DESC
        LIMIT 1
        """)
    ProductAiAnalysis selectLatestByProductQueryUser(
        @Param("productId") Long productId,
        @Param("userId") Long userId,
        @Param("queryId") String queryId
    );

    /**
     * 分页查询用户的分析历史。
     * 只取列表需要的列，避免带出 score_breakdown 等大字段。
     */
    @Select("""
        SELECT id,
               analysis_id AS analysisId,
               product_id AS productId,
               query_id AS queryId,
               budget,
               ligou_value AS ligouValue,
               ligou_level AS ligouLevel,
               LEFT(summary, 500) AS summary,
               created_at AS createdAt
        FROM product_ai_analysis
        WHERE user_id = #{userId}
        ORDER BY created_at DESC, id DESC
        LIMIT #{pageSize} OFFSET #{offset}
        """)
    List<ProductAiAnalysis> selectHistoryPageByUserId(
            @Param("userId") Long userId,
            @Param("offset") int offset,
            @Param("pageSize") int pageSize
    );

    /**
     * 查询用户在某个搜索上下文下最近一次分析的商品ID。
     * 历史记录用它定位“上次真正打开分析的商品”，避免固定取结果列表第一个商品。
     */
    @Select("""
        SELECT product_id FROM product_ai_analysis
        WHERE user_id = #{userId}
          AND query_id = #{queryId}
        ORDER BY created_at DESC
        LIMIT 1
        """)
    Long selectLatestProductIdByQueryIdAndUser(
            @Param("userId") Long userId,
            @Param("queryId") String queryId
    );

    /**
     * 插入分析结果
     */
    @Insert("""
        INSERT INTO product_ai_analysis
        (analysis_id, product_id, user_id, query_id, budget, ligou_value, ligou_level,
         score_breakdown, evidence_confidence, summary, risks, alternatives,
         model, prompt_version, scoring_version)
        VALUES
        (#{analysisId}, #{productId}, #{userId}, #{queryId}, #{budget}, #{ligouValue}, #{ligouLevel},
         #{scoreBreakdown}, #{evidenceConfidence}, #{summary}, #{risks}, #{alternatives},
         #{model}, #{promptVersion}, #{scoringVersion})
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(ProductAiAnalysis analysis);

    /**
     * 更新分析结果
     */
    @Update("""
        UPDATE product_ai_analysis
        SET ligou_value = #{ligouValue},
            ligou_level = #{ligouLevel},
            score_breakdown = #{scoreBreakdown},
            evidence_confidence = #{evidenceConfidence},
            summary = #{summary},
            risks = #{risks},
            alternatives = #{alternatives}
        WHERE id = #{id}
        """)
    int updateById(ProductAiAnalysis analysis);

    /**
     * 删除分析记录
     */
    @Delete("DELETE FROM product_ai_analysis WHERE id = #{id}")
    int deleteById(@Param("id") Long id);

    /**
     * 删除商品的所有分析记录
     */
    @Delete("DELETE FROM product_ai_analysis WHERE product_id = #{productId}")
    int deleteByProductId(@Param("productId") Long productId);

    /**
     * 统计用户的分析次数
     */
    @Select("SELECT COUNT(*) FROM product_ai_analysis WHERE user_id = #{userId}")
    int countByUserId(@Param("userId") Long userId);

    /**
     * 统计商品的分析次数
     */
    @Select("SELECT COUNT(*) FROM product_ai_analysis WHERE product_id = #{productId}")
    int countByProductId(@Param("productId") Long productId);

    /**
     * 查询指定评分规则版本的分析数量
     */
    @Select("SELECT COUNT(*) FROM product_ai_analysis WHERE scoring_version = #{scoringVersion}")
    int countByScoringVersion(@Param("scoringVersion") String scoringVersion);

    /**
     * 查询使用指定模型的分析数量
     */
    @Select("SELECT COUNT(*) FROM product_ai_analysis WHERE model = #{model}")
    int countByModel(@Param("model") String model);
}

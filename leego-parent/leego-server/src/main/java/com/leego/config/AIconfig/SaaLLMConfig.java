package com.leego.config.AIconfig;

import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.redis.RedisVectorStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.annotation.Primary;
import redis.clients.jedis.JedisPooled;
import redis.clients.jedis.search.schemafields.NumericField;
import redis.clients.jedis.search.schemafields.SchemaField;
import redis.clients.jedis.search.schemafields.TagField;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * DashScope Embedding 与 Redis Vector Store 配置。
 * 聊天模型分别由 OpenAiCompatibleChatConfig 提供。
 */
@Configuration
public class SaaLLMConfig {

    private static final List<RedisVectorStore.MetadataField> VECTOR_METADATA_FIELDS = List.of(
            RedisVectorStore.MetadataField.numeric("productId"),
            RedisVectorStore.MetadataField.tag("brand"),
            RedisVectorStore.MetadataField.tag("category"),
            RedisVectorStore.MetadataField.tag("indexVersion")
    );

    @Value("${spring.data.redis.host}")
    private String redisHost;

    @Value("${spring.data.redis.port}")
    private int redisPort;

    @Value("${spring.data.redis.password:}")
    private String redisPassword;

    @Value("${spring.ai.vectorstore.redis.index-name:custom-index}")
    private String vectorIndexName;

    @Value("${spring.ai.vectorstore.redis.prefix:custom-prefix}")
    private String vectorPrefix;

    @Value("${spring.ai.vectorstore.redis.initialize-schema:true}")
    private boolean vectorInitializeSchema;

    @Value("${leego.analysis.cache.index-name:analysis-cache-index-v1}")
    private String analysisCacheIndexName;

    @Value("${leego.analysis.cache.prefix:analysis-cache:}")
    private String analysisCachePrefix;

    @Value("${leego.analysis.evidence.index-name:analysis-evidence-index-v1}")
    private String evidenceIndexName;

    @Value("${leego.analysis.evidence.prefix:analysis-evidence:}")
    private String evidencePrefix;

    @Bean
    public JedisPooled jedisPooled() {
        String password = redisPassword.isEmpty() ? null : redisPassword;
        return new JedisPooled(redisHost, redisPort, null, password);
    }

    @Bean
    @Primary
    public VectorStore redisVectorStore(
            JedisPooled jedisPooled,
            @Qualifier("dashscopeEmbeddingModel") EmbeddingModel embeddingModel
    ) {
        migrateExistingIndexMetadataSchema(jedisPooled);

        return RedisVectorStore.builder(jedisPooled, embeddingModel)
                .indexName(vectorIndexName)
                .prefix(vectorPrefix)
                .metadataFields(VECTOR_METADATA_FIELDS)
                .initializeSchema(vectorInitializeSchema)
                .build();
    }

    @Bean("analysisCacheVectorStore")
    @Lazy
    public VectorStore analysisCacheVectorStore(
            JedisPooled jedisPooled,
            @Qualifier("dashscopeEmbeddingModel") EmbeddingModel embeddingModel
    ) {
        List<RedisVectorStore.MetadataField> metadataFields = List.of(
                RedisVectorStore.MetadataField.tag("analysisId"),
                RedisVectorStore.MetadataField.numeric("productId"),
                RedisVectorStore.MetadataField.tag("budgetBucket"),
                RedisVectorStore.MetadataField.tag("promptVersion"),
                RedisVectorStore.MetadataField.tag("scoringVersion"),
                RedisVectorStore.MetadataField.tag("evidenceIndexVersion"),
                RedisVectorStore.MetadataField.tag("contentVersion"),
                RedisVectorStore.MetadataField.tag("priceVersion"),
                RedisVectorStore.MetadataField.numeric("createdAtEpoch")
        );

        return RedisVectorStore.builder(jedisPooled, embeddingModel)
                .indexName(analysisCacheIndexName)
                .prefix(analysisCachePrefix)
                .metadataFields(metadataFields)
                .initializeSchema(vectorInitializeSchema)
                .build();
    }

    @Bean("analysisEvidenceVectorStore")
    @Lazy
    public VectorStore analysisEvidenceVectorStore(
            JedisPooled jedisPooled,
            @Qualifier("dashscopeEmbeddingModel") EmbeddingModel embeddingModel
    ) {
        List<RedisVectorStore.MetadataField> metadataFields = List.of(
                RedisVectorStore.MetadataField.tag("evidenceId"),
                RedisVectorStore.MetadataField.tag("documentType"),
                RedisVectorStore.MetadataField.numeric("productId"),
                RedisVectorStore.MetadataField.tag("title"),
                RedisVectorStore.MetadataField.tag("sourceFile"),
                RedisVectorStore.MetadataField.tag("sourceUrl"),
                RedisVectorStore.MetadataField.numeric("chunkIndex")
        );

        return RedisVectorStore.builder(jedisPooled, embeddingModel)
                .indexName(evidenceIndexName)
                .prefix(evidencePrefix)
                .metadataFields(metadataFields)
                .initializeSchema(vectorInitializeSchema)
                .build();
    }

    /**
     * 兼容 metadata fields 尚未声明的旧索引。FT.ALTER 会直接索引现有 JSON 文档，
     * 不需要重新调用 Embedding API。
     */
    private void migrateExistingIndexMetadataSchema(JedisPooled jedisPooled) {
        if (!jedisPooled.ftList().contains(vectorIndexName)) {
            return;
        }

        Map<String, Object> indexInfo = jedisPooled.ftInfo(vectorIndexName);
        String currentAttributes = String.valueOf(indexInfo.get("attributes"));
        List<SchemaField> missingFields = new ArrayList<>();

        for (RedisVectorStore.MetadataField metadataField : VECTOR_METADATA_FIELDS) {
            String fieldName = metadataField.name();
            if (!currentAttributes.contains(fieldName)) {
                missingFields.add(toSchemaField(metadataField));
            }
        }

        if (!missingFields.isEmpty()) {
            jedisPooled.ftAlter(vectorIndexName, missingFields);
        }
    }

    private SchemaField toSchemaField(RedisVectorStore.MetadataField metadataField) {
        String jsonPath = "$." + metadataField.name();
        if ("productId".equals(metadataField.name())) {
            return NumericField.of(jsonPath).as(metadataField.name());
        }
        return TagField.of(jsonPath).as(metadataField.name());
    }
}

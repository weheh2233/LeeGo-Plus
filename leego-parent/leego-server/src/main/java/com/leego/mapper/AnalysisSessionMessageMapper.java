package com.leego.mapper;

import com.leego.entity.AnalysisSessionMessage;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface AnalysisSessionMessageMapper {

    @Select("""
        SELECT id,
               message_id AS messageId,
               analysis_session_id AS analysisSessionId,
               client_request_id AS clientRequestId,
               role,
               message_type AS messageType,
               content,
               payload_json AS payloadJson,
               used_evidence_ids AS usedEvidenceIds,
               tool_summary AS toolSummary,
               status,
               created_at AS createdAt,
               updated_at AS updatedAt
        FROM analysis_session_message
        WHERE id = #{id}
        FOR UPDATE
        """)
    AnalysisSessionMessage selectByIdForUpdate(@Param("id") Long id);

    @Select("""
        SELECT id,
               message_id AS messageId,
               analysis_session_id AS analysisSessionId,
               client_request_id AS clientRequestId,
               role,
               message_type AS messageType,
               content,
               payload_json AS payloadJson,
               used_evidence_ids AS usedEvidenceIds,
               tool_summary AS toolSummary,
               status,
               created_at AS createdAt,
               updated_at AS updatedAt
        FROM analysis_session_message
        WHERE analysis_session_id = #{analysisSessionId}
          AND client_request_id = #{clientRequestId}
          AND role = #{role}
        LIMIT 1
        """)
    AnalysisSessionMessage selectByClientRequestIdAndRole(
            @Param("analysisSessionId") Long analysisSessionId,
            @Param("clientRequestId") String clientRequestId,
            @Param("role") String role
    );

    @Select("""
        SELECT id,
               message_id AS messageId,
               analysis_session_id AS analysisSessionId,
               client_request_id AS clientRequestId,
               role,
               message_type AS messageType,
               content,
               payload_json AS payloadJson,
               used_evidence_ids AS usedEvidenceIds,
               tool_summary AS toolSummary,
               status,
               created_at AS createdAt,
               updated_at AS updatedAt
        FROM analysis_session_message
        WHERE analysis_session_id = #{analysisSessionId}
          AND id < #{cursor}
        ORDER BY id DESC
        LIMIT #{limit}
        """)
    List<AnalysisSessionMessage> selectBeforeCursor(
            @Param("analysisSessionId") Long analysisSessionId,
            @Param("cursor") Long cursor,
            @Param("limit") int limit
    );

    @Select("""
        SELECT id,
               message_id AS messageId,
               analysis_session_id AS analysisSessionId,
               client_request_id AS clientRequestId,
               role,
               message_type AS messageType,
               content,
               payload_json AS payloadJson,
               used_evidence_ids AS usedEvidenceIds,
               tool_summary AS toolSummary,
               status,
               created_at AS createdAt,
               updated_at AS updatedAt
        FROM analysis_session_message
        WHERE analysis_session_id = #{analysisSessionId}
        ORDER BY id DESC
        LIMIT #{limit}
        """)
    List<AnalysisSessionMessage> selectLatest(
            @Param("analysisSessionId") Long analysisSessionId,
            @Param("limit") int limit
    );

    @Select("""
        SELECT id,
               message_id AS messageId,
               analysis_session_id AS analysisSessionId,
               client_request_id AS clientRequestId,
               role,
               message_type AS messageType,
               content,
               payload_json AS payloadJson,
               used_evidence_ids AS usedEvidenceIds,
               tool_summary AS toolSummary,
               status,
               created_at AS createdAt,
               updated_at AS updatedAt
        FROM analysis_session_message
        WHERE analysis_session_id = #{analysisSessionId}
          AND status = 'COMPLETED'
          AND id < #{beforeId}
        ORDER BY id DESC
        LIMIT #{limit}
        """)
    List<AnalysisSessionMessage> selectLatestCompletedBefore(
            @Param("analysisSessionId") Long analysisSessionId,
            @Param("beforeId") Long beforeId,
            @Param("limit") int limit
    );

    @Insert("""
        INSERT INTO analysis_session_message
        (message_id, analysis_session_id, client_request_id, role, message_type, content,
         payload_json, used_evidence_ids, tool_summary, status)
        VALUES
        (#{messageId}, #{analysisSessionId}, #{clientRequestId}, #{role}, #{messageType}, #{content},
         #{payloadJson}, #{usedEvidenceIds}, #{toolSummary}, #{status})
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(AnalysisSessionMessage message);

    @Update("""
        UPDATE analysis_session_message
        SET content = #{content},
            payload_json = #{payloadJson},
            used_evidence_ids = #{usedEvidenceIds},
            tool_summary = #{toolSummary},
            status = #{status},
            message_type = #{messageType}
        WHERE id = #{id}
        """)
    int updateResult(AnalysisSessionMessage message);

    @Update("""
        UPDATE analysis_session_message
        SET content = #{content},
            payload_json = #{payloadJson},
            used_evidence_ids = #{usedEvidenceIds},
            tool_summary = #{toolSummary},
            status = 'COMPLETED',
            message_type = #{messageType}
        WHERE id = #{id}
          AND role = 'ASSISTANT'
          AND status = 'GENERATING'
        """)
    int completeGeneratingResult(AnalysisSessionMessage message);

    @Update("""
        UPDATE analysis_session_message
        SET content = #{content},
            message_type = 'ERROR',
            status = 'FAILED'
        WHERE id = #{id}
          AND role = 'ASSISTANT'
          AND status = 'GENERATING'
        """)
    int failGeneratingResult(AnalysisSessionMessage message);

    @Update("""
        UPDATE analysis_session_message
        SET content = CASE
                WHEN content IS NULL OR content = '' THEN '服务重启导致本次生成中断，请使用原请求ID重试'
                ELSE content
            END,
            message_type = 'ERROR',
            status = 'FAILED'
        WHERE role = 'ASSISTANT'
          AND status = 'GENERATING'
          AND updated_at < #{startedAt}
        """)
    int failOrphanedGeneratingMessages(@Param("startedAt") LocalDateTime startedAt);
}

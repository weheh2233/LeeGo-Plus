package com.leego.mapper;

import com.leego.entity.AnalysisSession;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface AnalysisSessionMapper {

    @Select("""
        SELECT id,
               session_id AS sessionId,
               analysis_id AS analysisId,
               user_id AS userId,
               state,
               recommendation_context AS recommendationContext,
               round_count AS roundCount,
               user_message_count AS userMessageCount,
               status,
               last_active_at AS lastActiveAt,
               created_at AS createdAt,
               updated_at AS updatedAt
        FROM analysis_session
        WHERE session_id = #{sessionId}
        """)
    AnalysisSession selectBySessionId(@Param("sessionId") String sessionId);

    @Select("""
        SELECT id,
               session_id AS sessionId,
               analysis_id AS analysisId,
               user_id AS userId,
               state,
               recommendation_context AS recommendationContext,
               round_count AS roundCount,
               user_message_count AS userMessageCount,
               status,
               last_active_at AS lastActiveAt,
               created_at AS createdAt,
               updated_at AS updatedAt
        FROM analysis_session
        WHERE session_id = #{sessionId}
        FOR UPDATE
        """)
    AnalysisSession selectBySessionIdForUpdate(@Param("sessionId") String sessionId);

    @Select("""
        SELECT id,
               session_id AS sessionId,
               analysis_id AS analysisId,
               user_id AS userId,
               state,
               recommendation_context AS recommendationContext,
               round_count AS roundCount,
               user_message_count AS userMessageCount,
               status,
               last_active_at AS lastActiveAt,
               created_at AS createdAt,
               updated_at AS updatedAt
        FROM analysis_session
        WHERE user_id = #{userId} AND analysis_id = #{analysisId}
        """)
    AnalysisSession selectByUserIdAndAnalysisId(
            @Param("userId") Long userId,
            @Param("analysisId") String analysisId
    );

    @Select("""
        SELECT COUNT(*)
        FROM analysis_session_message
        WHERE analysis_session_id = #{analysisSessionId}
          AND role = 'ASSISTANT'
          AND status = 'GENERATING'
        """)
    int countGeneratingAssistant(@Param("analysisSessionId") Long analysisSessionId);

    @Insert("""
        INSERT INTO analysis_session
        (session_id, analysis_id, user_id, state, recommendation_context, round_count,
         user_message_count, status, last_active_at)
        VALUES
        (#{sessionId}, #{analysisId}, #{userId}, #{state}, #{recommendationContext}, #{roundCount},
         #{userMessageCount}, #{status}, NOW())
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(AnalysisSession session);

    @Update("""
        UPDATE analysis_session
        SET state = #{state},
            recommendation_context = #{recommendationContext},
            round_count = #{roundCount},
            user_message_count = #{userMessageCount},
            status = #{status},
            last_active_at = NOW()
        WHERE id = #{id}
        """)
    int updateState(AnalysisSession session);

    @Update("""
        UPDATE analysis_session
        SET user_message_count = user_message_count + 1,
            status = CASE WHEN user_message_count + 1 >= 30 THEN 0 ELSE status END,
            last_active_at = NOW()
        WHERE id = #{id}
          AND status = 1
          AND user_message_count < 30
        """)
    int incrementUserMessageCount(@Param("id") Long id);

    @Update("""
        UPDATE analysis_session
        SET last_active_at = NOW()
        WHERE id = #{id}
        """)
    int touch(@Param("id") Long id);
}

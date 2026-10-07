-- Keep the newest snapshot for each idempotent analysis request before enforcing uniqueness.
-- Existing analysis sessions are rebound so deleting an old snapshot cannot orphan a conversation.
START TRANSACTION;

CREATE TEMPORARY TABLE product_ai_analysis_dedupe_map AS
SELECT duplicate_snapshot.id AS duplicate_id,
       duplicate_snapshot.analysis_id AS duplicate_analysis_id,
       retained_snapshot.analysis_id AS retained_analysis_id
FROM product_ai_analysis AS duplicate_snapshot
JOIN (
    SELECT user_id, product_id, query_id, MAX(id) AS retained_id
    FROM product_ai_analysis
    GROUP BY user_id, product_id, query_id
    HAVING COUNT(*) > 1
) AS duplicate_group
  ON duplicate_group.user_id = duplicate_snapshot.user_id
 AND duplicate_group.product_id = duplicate_snapshot.product_id
 AND duplicate_group.query_id = duplicate_snapshot.query_id
JOIN product_ai_analysis AS retained_snapshot
  ON retained_snapshot.id = duplicate_group.retained_id
WHERE duplicate_snapshot.id <> retained_snapshot.id;

-- Select one session per duplicate group to retain. It may be an old snapshot's
-- session when the newest snapshot has never been opened as a conversation.
CREATE TEMPORARY TABLE analysis_session_candidates AS
SELECT DISTINCT dedupe_map.retained_analysis_id,
       session_row.id AS session_id
FROM analysis_session AS session_row
JOIN product_ai_analysis_dedupe_map AS dedupe_map
  ON dedupe_map.duplicate_analysis_id = session_row.analysis_id;

INSERT INTO analysis_session_candidates (retained_analysis_id, session_id)
SELECT DISTINCT dedupe_map.retained_analysis_id,
       session_row.id AS session_id
FROM analysis_session AS session_row
JOIN product_ai_analysis_dedupe_map AS dedupe_map
  ON dedupe_map.retained_analysis_id = session_row.analysis_id;

CREATE TEMPORARY TABLE analysis_session_target_map AS
SELECT retained_analysis_id,
       MAX(session_id) AS retained_session_id
FROM analysis_session_candidates
GROUP BY retained_analysis_id;

CREATE TEMPORARY TABLE analysis_session_merge_map AS
SELECT candidate.session_id AS duplicate_session_id,
       target.retained_session_id
FROM analysis_session_candidates AS candidate
JOIN analysis_session_target_map AS target
  ON target.retained_analysis_id = candidate.retained_analysis_id
WHERE candidate.session_id <> target.retained_session_id;

UPDATE analysis_session_message AS message
JOIN analysis_session_merge_map AS merge_map
  ON merge_map.duplicate_session_id = message.analysis_session_id
SET message.analysis_session_id = merge_map.retained_session_id;

DELETE duplicate_session
FROM analysis_session AS duplicate_session
JOIN analysis_session_merge_map AS merge_map
  ON merge_map.duplicate_session_id = duplicate_session.id;

UPDATE analysis_session AS session_row
JOIN analysis_session_target_map AS target
  ON target.retained_session_id = session_row.id
SET session_row.analysis_id = target.retained_analysis_id;

DELETE duplicate_snapshot
FROM product_ai_analysis AS duplicate_snapshot
JOIN product_ai_analysis_dedupe_map AS dedupe_map
  ON dedupe_map.duplicate_id = duplicate_snapshot.id;

COMMIT;

ALTER TABLE product_ai_analysis
    ADD UNIQUE KEY uk_product_ai_analysis_user_product_query (user_id, product_id, query_id);

-- Dedicated operator session, writes paused. Defaults make this a no-op.
-- Supply an evidence-backed stay ID, or NULL to record a still-unresolved review.
SET @visitor_id=NULL, @operator_id=NULL, @verified_stay_id=NULL, @explanation=NULL;
START TRANSACTION;
SELECT id FROM visitor WHERE id=@visitor_id AND accommodation_id IS NULL FOR UPDATE;
INSERT INTO visitor_accommodation_review
    (visitor_id,operator_id,original_record,accommodation_id,explanation)
SELECT v.id,u.id,JSON_OBJECT('id',v.id,'studentId',v.student_id,'roomId',v.room_id,
    'status',v.status,'version',v.version,'createdAt',v.created_at,'accommodationId',v.accommodation_id),
    a.id,@explanation
FROM visitor v
JOIN sys_user u ON u.id=@operator_id AND u.role='ADMIN' AND u.status='ACTIVE'
LEFT JOIN accommodation a ON a.id=@verified_stay_id AND a.student_id=v.student_id AND a.room_id=v.room_id
WHERE v.id=@visitor_id AND v.accommodation_id IS NULL
  AND CHAR_LENGTH(TRIM(@explanation)) BETWEEN 1 AND 1000
  AND (@verified_stay_id IS NULL OR a.id IS NOT NULL);
SET @review_rows=ROW_COUNT();
UPDATE visitor SET accommodation_id=@verified_stay_id
WHERE id=@visitor_id AND accommodation_id IS NULL AND @verified_stay_id IS NOT NULL AND @review_rows=1;
SELECT @review_rows AS audited,ROW_COUNT() AS linked;
COMMIT;

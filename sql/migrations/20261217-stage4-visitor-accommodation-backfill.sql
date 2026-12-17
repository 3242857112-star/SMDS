-- Run separately under a write pause after approving the source time windows.
-- A closed endpoint is included to expose adjoining stays with the same timestamp.
CREATE TEMPORARY TABLE visitor_stay_candidates AS
SELECT v.id AS visitor_id, COUNT(a.id) AS matches, MIN(a.id) AS accommodation_id
FROM visitor v
LEFT JOIN accommodation a ON a.student_id=v.student_id AND a.room_id=v.room_id
    AND a.check_in_at<=v.created_at AND (a.check_out_at IS NULL OR a.check_out_at>=v.created_at)
WHERE v.accommodation_id IS NULL
GROUP BY v.id;

SELECT matches,COUNT(*) AS appointments FROM visitor_stay_candidates GROUP BY matches ORDER BY matches;
START TRANSACTION;
UPDATE visitor v JOIN visitor_stay_candidates c ON c.visitor_id=v.id
SET v.accommodation_id=c.accommodation_id
WHERE c.matches=1 AND v.accommodation_id IS NULL;
SELECT ROW_COUNT() AS linked;
SELECT visitor_id,matches FROM visitor_stay_candidates WHERE matches<>1 ORDER BY visitor_id;
COMMIT;
DROP TEMPORARY TABLE visitor_stay_candidates;

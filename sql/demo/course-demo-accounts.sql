-- Local course demonstration only. Requires this course's seed rows.
-- Run as the initializer, after schema.sql, data.sql and the migrations.
CREATE TEMPORARY TABLE smds_course_seed_check (
    ok TINYINT NOT NULL CHECK (ok = 1)
);
START TRANSACTION;
INSERT INTO smds_course_seed_check (ok)
SELECT IF(REGEXP_LIKE(DATABASE(), '^smds_teacher_demo(_[a-z0-9_]+)?$', 'c') AND COUNT(*) = 3, 1, 0)
FROM sys_user
WHERE (id = 1 AND role = 'ADMIN' AND username IN ('lab_user_01', 'local_admin'))
   OR (id = 2 AND role = 'DORM_MANAGER' AND username IN ('lab_user_02', 'local_manager'))
   OR (id = 4 AND role = 'STUDENT' AND username IN ('lab_user_04', 'local_student'));

UPDATE sys_user
SET username = CASE id
        WHEN 1 THEN 'local_admin'
        WHEN 2 THEN 'local_manager'
        WHEN 4 THEN 'local_student'
    END,
    password_hash = '$2a$10$jspYrXN657CjBk.lf.gadeIefhUsHPd4mObHVO.ttj54FsVcPzemG',
    updated_at = CURRENT_TIMESTAMP(3)
WHERE REGEXP_LIKE(DATABASE(), '^smds_teacher_demo(_[a-z0-9_]+)?$', 'c')
  AND EXISTS (SELECT 1 FROM smds_course_seed_check WHERE ok = 1)
  AND (
       (id = 1 AND role = 'ADMIN' AND username IN ('lab_user_01', 'local_admin'))
    OR (id = 2 AND role = 'DORM_MANAGER' AND username IN ('lab_user_02', 'local_manager'))
    OR (id = 4 AND role = 'STUDENT' AND username IN ('lab_user_04', 'local_student'))
  );
COMMIT;
DROP TEMPORARY TABLE smds_course_seed_check;

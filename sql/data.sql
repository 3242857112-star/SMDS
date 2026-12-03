-- SMDS fictional demonstration data; first empty-database import only.
-- No usable public default login credentials. Random BCrypt test secrets discarded.
-- Run after schema.sql in an authorized EMPTY database; stop and ROLLBACK on any error.
START TRANSACTION;
INSERT INTO sys_user (`id`,`username`,`password_hash`,`name`,`identity_no`,`phone`,`role`,`status`,`created_at`,`updated_at`) VALUES
(1,'lab_user_01','$2b$10$bl33Gmka0TSgmZAEkbpI1usIMgylvr6PA35zWZpAkdMNen8wsPT6O','演示用户01','LAB0001',NULL,'ADMIN','ACTIVE','2026-01-01 08:00:00.000','2026-01-01 08:00:00.000'),
(2,'lab_user_02','$2b$10$7TZq8.rPSiRIFbokBR0p5.6GC3IRRntTQWMmd2wVGIEu.cOgJXwk2','演示用户02','LAB0002',NULL,'DORM_MANAGER','ACTIVE','2026-01-01 08:00:00.000','2026-01-01 08:00:00.000'),
(3,'lab_user_03','$2b$10$GjeSFQgWIGbq1tF8YHMW..7TOFF2tZjUX4Yin..RLrn60SJ3.V8XG','演示用户03','LAB0003',NULL,'DORM_MANAGER','ACTIVE','2026-01-01 08:00:00.000','2026-01-01 08:00:00.000'),
(4,'lab_user_04','$2b$10$rL951xuyWVxyYDlCu1FsZuGcF9nxzZzA14oFc7LqL4oTM5wi3El2O','演示用户04','LAB0004',NULL,'STUDENT','ACTIVE','2026-01-01 08:00:00.000','2026-01-01 08:00:00.000'),
(5,'lab_user_05','$2b$10$9Tc1OdSqZr2vzrwPQlmyW.qLXuiuu8FpEUYtGkNfhST./fdspRnSm','演示用户05','LAB0005',NULL,'STUDENT','ACTIVE','2026-01-01 08:00:00.000','2026-01-01 08:00:00.000'),
(6,'lab_user_06','$2b$10$y3ZysvHFZqc9WgDMWPdF9OkMou.wKwlhhkt1DRhVqqS9PDN1kIKg.','演示用户06','LAB0006',NULL,'STUDENT','ACTIVE','2026-01-01 08:00:00.000','2026-01-01 08:00:00.000'),
(7,'lab_user_07','$2b$10$.NZZL4qGsdoJj3UYtrbZEerEYG4UGn10qFTkA.iyZJdwclEHovhiW','演示用户07','LAB0007',NULL,'STUDENT','ACTIVE','2026-01-01 08:00:00.000','2026-01-01 08:00:00.000'),
(8,'lab_user_08','$2b$10$zKOTWGiVca0gQq2Ys.QzOeLVw5dUojtPG7D40OAfH713GiLRznBEa','演示用户08','LAB0008',NULL,'STUDENT','ACTIVE','2026-01-01 08:00:00.000','2026-01-01 08:00:00.000'),
(9,'lab_user_09','$2b$10$t4YRCh0L.j.T2d9.memZkOEJTR/3NYlfeFjomvx19ryhwwXQfooT2','演示用户09','LAB0009',NULL,'STUDENT','ACTIVE','2026-01-01 08:00:00.000','2026-01-01 08:00:00.000'),
(10,'lab_user_10','$2b$10$jSUuLcge/C7Tax2MhTpk4.xc.yLapRLbjBHUn3dt7plkvGq6SfEne','演示用户10','LAB0010',NULL,'STUDENT','ACTIVE','2026-01-01 08:00:00.000','2026-01-01 08:00:00.000'),
(11,'lab_user_11','$2b$10$.c4sGmBn1rfDpcNfZaPj..dz9CnAWjCo93s8QUvF/iehYLlA5HMJe','演示用户11','LAB0011',NULL,'STUDENT','ACTIVE','2026-01-01 08:00:00.000','2026-01-01 08:00:00.000'),
(12,'lab_user_12','$2b$10$0XeClHlii/wA8K.9KD6On.7mZGQOTGf1yn2jazaVEuJQ.pEezYHce','演示用户12','LAB0012',NULL,'STUDENT','ACTIVE','2026-01-01 08:00:00.000','2026-01-01 08:00:00.000');
INSERT INTO building (`id`,`code`,`name`,`address`,`manager_id`,`status`,`created_at`,`updated_at`) VALUES
(1,'LAB-B01','示例一号楼','虚构校区东区',2,'ACTIVE','2026-01-01 08:00:00','2026-01-01 08:00:00'),
(2,'LAB-B02','示例二号楼','虚构校区西区',3,'ACTIVE','2026-01-01 08:00:00','2026-01-01 08:00:00');
INSERT INTO room (`id`,`building_id`,`room_no`,`floor_no`,`room_type`,`capacity`,`occupied_count`,`status`,`created_at`,`updated_at`) VALUES
(1,1,'101',1,'STANDARD',4,1,'AVAILABLE','2026-01-01 08:00:00','2026-02-02 12:00:00'),
(2,1,'102',1,'STANDARD',4,1,'AVAILABLE','2026-01-01 08:00:00','2026-02-02 12:00:00'),
(3,1,'103',1,'STANDARD',4,1,'AVAILABLE','2026-01-01 08:00:00','2026-02-02 12:00:00'),
(4,2,'201',2,'STANDARD',4,1,'AVAILABLE','2026-01-01 08:00:00','2026-02-02 12:00:00'),
(5,2,'202',2,'ACCESSIBLE',4,0,'MAINTENANCE','2026-01-01 08:00:00','2026-02-02 12:00:00'),
(6,2,'203',2,'STANDARD',4,0,'DISABLED','2026-01-01 08:00:00','2026-02-02 12:00:00');
INSERT INTO accommodation (`id`,`student_id`,`room_id`,`bed_no`,`status`,`check_in_at`,`check_out_at`,`operator_id`,`created_at`,`updated_at`) VALUES
(1,4,1,1,'TRANSFERRED','2026-01-01 09:00:00','2026-02-01 09:00:00',2,'2026-01-01 09:00:00','2026-02-01 09:00:00'),
(2,4,2,1,'ACTIVE','2026-02-01 09:00:00',NULL,2,'2026-02-01 09:00:00','2026-02-01 09:00:00'),
(3,5,3,1,'TRANSFERRED','2026-01-01 09:00:00','2026-02-01 10:00:00',1,'2026-01-01 09:00:00','2026-02-01 10:00:00'),
(4,5,4,1,'ACTIVE','2026-02-01 10:00:00',NULL,1,'2026-02-01 10:00:00','2026-02-01 10:00:00'),
(5,6,1,2,'CHECKED_OUT','2026-01-01 09:00:00','2026-02-02 10:00:00',2,'2026-01-01 09:00:00','2026-02-02 10:00:00'),
(6,7,3,2,'CHECKED_OUT','2026-01-01 09:00:00','2026-02-02 11:00:00',2,'2026-01-01 09:00:00','2026-02-02 11:00:00'),
(7,8,1,3,'ACTIVE','2026-01-01 09:00:00',NULL,2,'2026-01-01 09:00:00','2026-01-01 09:00:00'),
(8,9,3,3,'ACTIVE','2026-01-01 09:00:00',NULL,2,'2026-01-01 09:00:00','2026-01-01 09:00:00');
INSERT INTO accommodation_log (`id`,`accommodation_id`,`source_accommodation_id`,`student_id`,`from_room_id`,`from_bed_no`,`to_room_id`,`to_bed_no`,`action`,`operator_id`,`operated_at`,`reason`,`created_at`) VALUES
(1,1,NULL,4,NULL,NULL,1,1,'CHECK_IN',2,'2026-01-01 09:00:00','虚构演示：CHECK_IN','2026-01-01 09:00:00'),
(2,3,NULL,5,NULL,NULL,3,1,'CHECK_IN',2,'2026-01-01 09:00:00','虚构演示：CHECK_IN','2026-01-01 09:00:00'),
(3,5,NULL,6,NULL,NULL,1,2,'CHECK_IN',2,'2026-01-01 09:00:00','虚构演示：CHECK_IN','2026-01-01 09:00:00'),
(4,6,NULL,7,NULL,NULL,3,2,'CHECK_IN',2,'2026-01-01 09:00:00','虚构演示：CHECK_IN','2026-01-01 09:00:00'),
(5,7,NULL,8,NULL,NULL,1,3,'CHECK_IN',2,'2026-01-01 09:00:00','虚构演示：CHECK_IN','2026-01-01 09:00:00'),
(6,8,NULL,9,NULL,NULL,3,3,'CHECK_IN',2,'2026-01-01 09:00:00','虚构演示：CHECK_IN','2026-01-01 09:00:00'),
(7,2,1,4,1,1,2,1,'TRANSFER',2,'2026-02-01 09:00:00','虚构演示：TRANSFER','2026-02-01 09:00:00'),
(8,4,3,5,3,1,4,1,'TRANSFER',1,'2026-02-01 10:00:00','虚构演示：TRANSFER','2026-02-01 10:00:00'),
(9,5,NULL,6,1,2,NULL,NULL,'CHECK_OUT',2,'2026-02-02 10:00:00','虚构演示：CHECK_OUT','2026-02-02 10:00:00'),
(10,6,NULL,7,3,2,NULL,NULL,'CHECK_OUT',2,'2026-02-02 11:00:00','虚构演示：CHECK_OUT','2026-02-02 11:00:00');
INSERT INTO repair (`id`,`student_id`,`room_id`,`category`,`title`,`description`,`image_urls`,`status`,`handler_id`,`submitted_at`,`processed_at`,`completed_at`,`version`,`created_at`,`updated_at`) VALUES
(1,4,2,'WATER','虚构报修1','仅用于教学演示，不对应真实故障',NULL,'SUBMITTED',NULL,'2026-02-03 09:00:00',NULL,NULL,0,'2026-02-03 09:00:00','2026-02-03 09:00:00'),
(2,5,4,'ELECTRICITY','虚构报修2','仅用于教学演示，不对应真实故障',NULL,'PROCESSING',3,'2026-02-03 09:00:00','2026-02-03 10:00:00',NULL,1,'2026-02-03 09:00:00','2026-02-03 10:00:00'),
(3,8,1,'FURNITURE','虚构报修3','仅用于教学演示，不对应真实故障',NULL,'PENDING_CONFIRM',2,'2026-02-03 09:00:00','2026-02-03 10:00:00',NULL,2,'2026-02-03 09:00:00','2026-02-03 11:00:00'),
(4,9,3,'OTHER','虚构报修4','仅用于教学演示，不对应真实故障',NULL,'COMPLETED',2,'2026-02-03 09:00:00','2026-02-03 10:00:00','2026-02-03 12:00:00',3,'2026-02-03 09:00:00','2026-02-03 12:00:00'),
(5,6,1,'WATER','虚构报修5','仅用于教学演示，不对应真实故障',NULL,'CANCELLED',NULL,'2026-01-15 09:00:00',NULL,NULL,1,'2026-01-15 09:00:00','2026-01-15 10:00:00');
INSERT INTO repair_log (`id`,`repair_id`,`operator_id`,`action`,`note`,`before_status`,`after_status`,`operated_at`,`created_at`) VALUES
(1,1,4,'SUBMIT','虚构演示：SUBMIT',NULL,'SUBMITTED','2026-02-03 09:00:00','2026-02-03 09:00:00'),
(2,2,5,'SUBMIT','虚构演示：SUBMIT',NULL,'SUBMITTED','2026-02-03 09:00:00','2026-02-03 09:00:00'),
(3,2,3,'START','虚构演示：START','SUBMITTED','PROCESSING','2026-02-03 10:00:00','2026-02-03 10:00:00'),
(4,3,8,'SUBMIT','虚构演示：SUBMIT',NULL,'SUBMITTED','2026-02-03 09:00:00','2026-02-03 09:00:00'),
(5,3,2,'START','虚构演示：START','SUBMITTED','PROCESSING','2026-02-03 10:00:00','2026-02-03 10:00:00'),
(6,3,2,'RESOLVE','虚构演示：RESOLVE','PROCESSING','PENDING_CONFIRM','2026-02-03 11:00:00','2026-02-03 11:00:00'),
(7,4,9,'SUBMIT','虚构演示：SUBMIT',NULL,'SUBMITTED','2026-02-03 09:00:00','2026-02-03 09:00:00'),
(8,4,2,'START','虚构演示：START','SUBMITTED','PROCESSING','2026-02-03 10:00:00','2026-02-03 10:00:00'),
(9,4,2,'RESOLVE','虚构演示：RESOLVE','PROCESSING','PENDING_CONFIRM','2026-02-03 11:00:00','2026-02-03 11:00:00'),
(10,4,9,'CONFIRM','虚构演示：CONFIRM','PENDING_CONFIRM','COMPLETED','2026-02-03 12:00:00','2026-02-03 12:00:00'),
(11,5,6,'SUBMIT','虚构演示：SUBMIT',NULL,'SUBMITTED','2026-01-15 09:00:00','2026-01-15 09:00:00'),
(12,5,6,'CANCEL','虚构演示：CANCEL','SUBMITTED','CANCELLED','2026-01-15 10:00:00','2026-01-15 10:00:00');
INSERT INTO visitor (`id`,`visitor_name`,`phone`,`student_id`,`room_id`,`purpose`,`expected_at`,`entered_at`,`left_at`,`status`,`registered_by`,`version`,`created_at`,`updated_at`,`cancelled_at`,`cancelled_by`,`cancel_reason`) VALUES
(1,'虚构访客1',NULL,4,2,'教学演示访问','2026-12-04 10:00:00',NULL,NULL,'REGISTERED',4,0,'2026-12-03 09:00:00','2026-12-03 09:00:00',NULL,NULL,NULL),
(2,'虚构访客2',NULL,5,4,'教学演示访问','2026-12-03 10:00:00','2026-12-03 10:00:00',NULL,'INSIDE',5,1,'2026-12-03 09:00:00','2026-12-03 10:00:00',NULL,NULL,NULL),
(3,'虚构访客3',NULL,8,1,'教学演示访问','2026-12-03 10:00:00','2026-12-03 10:00:00','2026-12-03 11:00:00','LEFT',8,2,'2026-12-03 09:00:00','2026-12-03 11:00:00',NULL,NULL,NULL),
(4,'虚构访客4',NULL,9,3,'教学演示访问','2026-12-03 10:00:00',NULL,NULL,'CANCELLED',9,1,'2026-12-03 09:00:00','2026-12-03 09:30:00','2026-12-03 09:30:00',9,'虚构演示取消');
INSERT INTO visitor_log (`id`,`visitor_id`,`operator_id`,`action`,`operated_at`,`remark`,`created_at`) VALUES
(1,2,3,'ENTER','2026-12-03 10:00:00','虚构入场','2026-12-03 10:00:00'),
(2,3,2,'ENTER','2026-12-03 10:00:00','虚构入场','2026-12-03 10:00:00'),
(3,3,2,'LEAVE','2026-12-03 11:00:00','虚构离场','2026-12-03 11:00:00');
COMMIT;

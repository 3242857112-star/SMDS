-- Apply once to a reviewed target after checking the baseline schema.
-- Existing PROCESSING repairs have no recorded original room state.
CREATE TABLE room_repair_cycle (
    repair_id BIGINT NOT NULL,
    start_version INT UNSIGNED NOT NULL,
    room_id BIGINT NOT NULL,
    original_status VARCHAR(16) NOT NULL,
    started_at DATETIME(3) NOT NULL,
    finished_at DATETIME(3) NULL,
    PRIMARY KEY (repair_id,start_version),
    KEY ix_room_repair_active (room_id,finished_at,repair_id),
    CONSTRAINT fk_room_repair_cycle_repair FOREIGN KEY (repair_id) REFERENCES repair(id),
    CONSTRAINT fk_room_repair_cycle_room FOREIGN KEY (room_id) REFERENCES room(id),
    CONSTRAINT ck_room_repair_original CHECK (original_status IN ('AVAILABLE','MAINTENANCE','DISABLED'))
) ENGINE=InnoDB;

ALTER TABLE repair
    DROP CHECK ck_repair_status,
    DROP CHECK ck_repair_shape,
    ADD CONSTRAINT ck_repair_status CHECK (status IN ('SUBMITTED','PROCESSING','PENDING_CONFIRM','REOPENED','COMPLETED','CANCELLED')),
    ADD CONSTRAINT ck_repair_shape CHECK ((status IN ('SUBMITTED','CANCELLED') AND handler_id IS NULL AND processed_at IS NULL AND completed_at IS NULL) OR (status IN ('PROCESSING','PENDING_CONFIRM','REOPENED') AND handler_id IS NOT NULL AND processed_at IS NOT NULL AND completed_at IS NULL) OR (status='COMPLETED' AND handler_id IS NOT NULL AND processed_at IS NOT NULL AND completed_at IS NOT NULL));

ALTER TABLE repair_log
    DROP CHECK ck_repair_log_transition,
    ADD CONSTRAINT ck_repair_log_transition CHECK ((action='SUBMIT' AND before_status IS NULL AND after_status='SUBMITTED') OR (before_status IS NOT NULL AND ((action='START' AND before_status IN ('SUBMITTED','REOPENED') AND after_status='PROCESSING') OR (action='CANCEL' AND before_status='SUBMITTED' AND after_status='CANCELLED') OR (action='RESOLVE' AND before_status='PROCESSING' AND after_status='PENDING_CONFIRM') OR (action='REJECT' AND before_status='PENDING_CONFIRM' AND after_status IN ('PROCESSING','REOPENED')) OR (action='CONFIRM' AND before_status='PENDING_CONFIRM' AND after_status='COMPLETED'))));

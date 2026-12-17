-- One-shot migration. Quiesce writes and inspect schema before running.
-- If accommodation_id or the audit table already exists, stop and reconcile the prior run.
ALTER TABLE visitor
    ADD COLUMN accommodation_id BIGINT NULL,
    ADD KEY ix_visitor_stay_status (accommodation_id,status,id),
    ADD CONSTRAINT fk_visitor_accommodation FOREIGN KEY (accommodation_id) REFERENCES accommodation(id)
        ON DELETE RESTRICT ON UPDATE RESTRICT;

CREATE TABLE visitor_accommodation_review (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    visitor_id BIGINT NOT NULL,
    operator_id BIGINT NOT NULL,
    reviewed_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    original_record JSON NOT NULL,
    accommodation_id BIGINT NULL,
    explanation VARCHAR(1000) NOT NULL,
    CONSTRAINT fk_visitor_review_visitor FOREIGN KEY (visitor_id) REFERENCES visitor(id),
    CONSTRAINT fk_visitor_review_operator FOREIGN KEY (operator_id) REFERENCES sys_user(id),
    CONSTRAINT fk_visitor_review_stay FOREIGN KEY (accommodation_id) REFERENCES accommodation(id),
    CONSTRAINT ck_visitor_review_explanation CHECK (CHAR_LENGTH(TRIM(explanation)) > 0)
) ENGINE=InnoDB;

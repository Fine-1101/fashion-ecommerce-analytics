-- Depends on sql/init.sql. Run manually in the selected development database.
-- Existing shared tables and fields are preserved.
CREATE TABLE IF NOT EXISTS image_batch_detail (
  batch_id BIGINT UNSIGNED NOT NULL,
  stage VARCHAR(64) NOT NULL,
  options_json JSON NOT NULL,
  preview_token VARCHAR(64) NULL,
  PRIMARY KEY (batch_id),
  FOREIGN KEY (batch_id) REFERENCES business_batch (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Verification
-- SELECT b.id, b.batch_type, d.stage, d.preview_token
-- FROM business_batch b JOIN image_batch_detail d ON d.batch_id=b.id
-- WHERE b.batch_type='IMAGE' ORDER BY b.id;

-- 依赖 sql/init.sql。仅用于原行补充资料，原始 Excel 字段保持可追溯。
CREATE TABLE IF NOT EXISTS copywriting_supplement (
    row_id BIGINT UNSIGNED NOT NULL PRIMARY KEY,
    facts VARCHAR(1000) NOT NULL,
    source_ref VARCHAR(500) NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    FOREIGN KEY (row_id) REFERENCES copywriting_row (id)
);
-- 验证：SELECT COUNT(*) FROM copywriting_supplement;

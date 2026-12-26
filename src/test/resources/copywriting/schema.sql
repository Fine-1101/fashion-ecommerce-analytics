CREATE TABLE IF NOT EXISTS `business_batch` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `run_id` BIGINT UNSIGNED NOT NULL COMMENT '任务',
  `batch_type` VARCHAR(64) NOT NULL COMMENT '业务类型',
  `source_ref` TEXT NOT NULL COMMENT '来源及授权说明',
  `output_dir` TEXT NULL COMMENT '图片输出目录',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  FOREIGN KEY (`run_id`) REFERENCES `workflow_run` (`id`)
);

CREATE TABLE IF NOT EXISTS `copywriting_row` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `batch_id` BIGINT UNSIGNED NOT NULL COMMENT '文案批次',
  `row_no` INT UNSIGNED NOT NULL COMMENT '原行号',
  `original_text` TEXT NOT NULL COMMENT '面料原值',
  `generated_text` TEXT NULL COMMENT '生成结果',
  `char_count` INT UNSIGNED NULL COMMENT '字数',
  `count_rule` VARCHAR(512) NULL COMMENT '计数口径',
  `check_state` VARCHAR(64) NOT NULL COMMENT '校验状态',
  `check_note` TEXT NULL COMMENT '校验说明',
  `authorized_by` VARCHAR(512) NULL COMMENT '授权人',
  `authorized_at` DATETIME(3) NULL COMMENT '授权时间',
  `submit_state` VARCHAR(64) NOT NULL COMMENT '提交状态',
  `failure_reason` TEXT NULL COMMENT '失败原因',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE (`batch_id`, `row_no`),
  CHECK (`row_no` >= 2),
  FOREIGN KEY (`batch_id`) REFERENCES `business_batch` (`id`)
);

CREATE TABLE IF NOT EXISTS `submission_receipt` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `row_id` BIGINT UNSIGNED NOT NULL COMMENT '文案原行',
  `submitted_text` TEXT NOT NULL COMMENT '实际提交内容',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE (`row_id`),
  FOREIGN KEY (`row_id`) REFERENCES `copywriting_row` (`id`)
);

-- 依赖 sql/init.sql。仅用于原行补充资料，原始 Excel 字段保持可追溯。
CREATE TABLE IF NOT EXISTS copywriting_supplement (
    row_id BIGINT UNSIGNED NOT NULL PRIMARY KEY,
    facts VARCHAR(1000) NOT NULL,
    source_ref VARCHAR(500) NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    FOREIGN KEY (row_id) REFERENCES copywriting_row (id)
);
-- 验证：SELECT COUNT(*) FROM copywriting_supplement;

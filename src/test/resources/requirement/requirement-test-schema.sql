-- B 模块测试库补充表（H2 MySQL 模式）。与 sql/init.sql 中 7 张需求相关表同构，仅作测试使用。
-- H2 不支持 MySQL 的 JSON 类型列语法，这里用 TEXT；生产库结构以 sql/init.sql 为准。
CREATE TABLE IF NOT EXISTS `knowledge_chunk` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `material_id` BIGINT UNSIGNED NOT NULL,
  `seq_no` INT UNSIGNED NOT NULL,
  `locator` VARCHAR(512) NOT NULL,
  `cleaned_text` TEXT NOT NULL,
  `metadata` TEXT NULL,
  `embedding` TEXT NULL,
  `embedding_model` VARCHAR(512) NULL,
  `index_state` VARCHAR(64) NOT NULL,
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_1` (`material_id`, `seq_no`)
);

CREATE TABLE IF NOT EXISTS `requirement_version` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `run_id` BIGINT UNSIGNED NOT NULL,
  `version_no` VARCHAR(64) NOT NULL,
  `parent_id` BIGINT UNSIGNED NULL,
  `scope_note` TEXT NULL,
  `state` VARCHAR(64) NOT NULL,
  `approved_by` VARCHAR(512) NULL,
  `approved_at` DATETIME(3) NULL,
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_2` (`run_id`, `version_no`)
);

CREATE TABLE IF NOT EXISTS `requirement` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `version_id` BIGINT UNSIGNED NOT NULL,
  `code` VARCHAR(64) NOT NULL,
  `kind` VARCHAR(64) NOT NULL,
  `actor` VARCHAR(512) NOT NULL,
  `description` TEXT NOT NULL,
  `model_explanation` TEXT NULL,
  `goal` TEXT NULL,
  `scenario` TEXT NULL,
  `constraints_text` TEXT NULL,
  `flow_json` TEXT NULL,
  `quality_json` TEXT NULL,
  `impact` TEXT NULL,
  `priority` VARCHAR(64) NULL,
  `priority_reason` TEXT NULL,
  `acceptance` TEXT NULL,
  `review_state` VARCHAR(64) NOT NULL,
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_3` (`version_id`, `code`)
);

CREATE TABLE IF NOT EXISTS `requirement_source` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `requirement_id` BIGINT UNSIGNED NOT NULL,
  `chunk_id` BIGINT UNSIGNED NOT NULL,
  `quote_text` TEXT NOT NULL,
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_4` (`requirement_id`, `chunk_id`)
);

CREATE TABLE IF NOT EXISTS `requirement_relation` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `from_id` BIGINT UNSIGNED NOT NULL,
  `to_id` BIGINT UNSIGNED NOT NULL,
  `relation_type` VARCHAR(64) NOT NULL,
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_5` (`from_id`, `to_id`, `relation_type`)
);

CREATE TABLE IF NOT EXISTS `analysis_issue` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `version_id` BIGINT UNSIGNED NOT NULL,
  `issue_type` VARCHAR(64) NOT NULL,
  `description` TEXT NOT NULL,
  `evidence` TEXT NOT NULL,
  `confidence_basis` TEXT NOT NULL,
  `impact` TEXT NOT NULL,
  `options_text` TEXT NULL,
  `reply` TEXT NULL,
  `state` VARCHAR(64) NOT NULL,
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`)
);

CREATE TABLE IF NOT EXISTS `issue_requirement` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `issue_id` BIGINT UNSIGNED NOT NULL,
  `requirement_id` BIGINT UNSIGNED NOT NULL,
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_6` (`issue_id`, `requirement_id`)
);

CREATE TABLE IF NOT EXISTS `review_record` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `version_id` BIGINT UNSIGNED NOT NULL,
  `requirement_id` BIGINT UNSIGNED NULL,
  `reviewer` VARCHAR(512) NOT NULL,
  `decision` VARCHAR(64) NOT NULL,
  `note` TEXT NULL,
  `changes_json` TEXT NULL,
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`)
);

CREATE TABLE IF NOT EXISTS `document_export` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `version_id` BIGINT UNSIGNED NOT NULL,
  `doc_type` VARCHAR(64) NOT NULL,
  `file_path` TEXT NOT NULL,
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`)
);

CREATE TABLE IF NOT EXISTS `test_case` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `version_id` BIGINT UNSIGNED NOT NULL,
  `code` VARCHAR(64) NOT NULL,
  `precondition_text` TEXT NULL,
  `input_text` TEXT NOT NULL,
  `steps` TEXT NOT NULL,
  `expected` TEXT NOT NULL,
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_7` (`version_id`, `code`)
);

CREATE TABLE IF NOT EXISTS `requirement_test` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `requirement_id` BIGINT UNSIGNED NOT NULL,
  `case_id` BIGINT UNSIGNED NOT NULL,
  `acceptance_code` VARCHAR(64) NOT NULL,
  `criterion` TEXT NOT NULL,
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_8` (`requirement_id`, `case_id`, `acceptance_code`)
);

CREATE TABLE IF NOT EXISTS `feedback` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `version_id` BIGINT UNSIGNED NOT NULL,
  `new_version_id` BIGINT UNSIGNED NULL,
  `raw_feedback` TEXT NOT NULL,
  `facts` TEXT NULL,
  `hypothesis` TEXT NULL,
  `change_note` TEXT NULL,
  `state` VARCHAR(64) NOT NULL,
  `approved_by` VARCHAR(512) NULL,
  `approved_at` DATETIME(3) NULL,
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`)
);

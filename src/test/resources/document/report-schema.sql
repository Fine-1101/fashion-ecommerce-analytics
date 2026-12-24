CREATE TABLE IF NOT EXISTS `document_export` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `version_id` BIGINT UNSIGNED NOT NULL COMMENT '需求版本',
  `doc_type` VARCHAR(64) NOT NULL COMMENT '成果类别',
  `file_path` TEXT NOT NULL COMMENT '输出文件',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`)
);
CREATE TABLE IF NOT EXISTS `document_requirement` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `document_id` BIGINT UNSIGNED NOT NULL COMMENT '成果',
  `requirement_id` BIGINT UNSIGNED NOT NULL COMMENT '需求',
  `section_ref` VARCHAR(512) NOT NULL COMMENT '章节或条目',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_document_requirement_section` (`document_id`, `requirement_id`, `section_ref`)
);

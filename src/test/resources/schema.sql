CREATE TABLE IF NOT EXISTS `workflow_run` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `current_step` VARCHAR(64) NOT NULL COMMENT '当前步骤',
  `state` VARCHAR(64) NOT NULL COMMENT '运行状态',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`)
);

CREATE TABLE IF NOT EXISTS `material` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `run_id` BIGINT UNSIGNED NOT NULL COMMENT '任务',
  `code` VARCHAR(64) NOT NULL COMMENT '资料编号',
  `revision` VARCHAR(64) NOT NULL COMMENT '来源版本',
  `source_type` VARCHAR(64) NOT NULL COMMENT '来源类别',
  `title` VARCHAR(512) NOT NULL COMMENT '标题',
  `source_ref` TEXT NOT NULL COMMENT '来源位置',
  `source_date` DATE NOT NULL COMMENT '来源日期',
  `access_scope` VARCHAR(512) NOT NULL COMMENT '权限',
  `owner_name` VARCHAR(512) NOT NULL COMMENT '责任人',
  `simulation_basis` TEXT NULL COMMENT '仿真构造依据',
  `raw_text` TEXT NULL COMMENT '原始文本',
  `file_path` TEXT NULL COMMENT '原文件',
  `import_state` VARCHAR(64) NOT NULL COMMENT '导入状态',
  `failure_reason` TEXT NULL COMMENT '失败原因',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_business` (`run_id`, `code`, `revision`),
  FOREIGN KEY (`run_id`) REFERENCES `workflow_run` (`id`)
);

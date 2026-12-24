CREATE TABLE IF NOT EXISTS `test_case` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `version_id` BIGINT UNSIGNED NOT NULL COMMENT '版本',
  `code` VARCHAR(64) NOT NULL COMMENT '用例编号',
  `precondition_text` TEXT NULL COMMENT '前置条件',
  `input_text` TEXT NOT NULL COMMENT '输入',
  `steps` TEXT NOT NULL COMMENT '步骤',
  `expected` TEXT NOT NULL COMMENT '预期',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_test_case` (`version_id`, `code`)
);
CREATE TABLE IF NOT EXISTS `requirement_test` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `requirement_id` BIGINT UNSIGNED NOT NULL COMMENT '需求',
  `case_id` BIGINT UNSIGNED NOT NULL COMMENT '测试用例',
  `acceptance_code` VARCHAR(64) NOT NULL COMMENT '验收编号',
  `criterion` TEXT NOT NULL COMMENT '对应标准',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_requirement_test` (`requirement_id`, `case_id`, `acceptance_code`)
);
CREATE TABLE IF NOT EXISTS `test_result` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `case_id` BIGINT UNSIGNED NOT NULL COMMENT '测试用例',
  `method_name` VARCHAR(512) NOT NULL COMMENT '验证方法',
  `actual` TEXT NOT NULL COMMENT '实测结果',
  `outcome` VARCHAR(64) NOT NULL COMMENT '判定',
  `evidence_path` TEXT NULL COMMENT '证据位置',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`)
);
CREATE TABLE IF NOT EXISTS `feedback` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `version_id` BIGINT UNSIGNED NOT NULL COMMENT '原版本',
  `new_version_id` BIGINT UNSIGNED NULL COMMENT '变更版本',
  `raw_feedback` TEXT NOT NULL COMMENT '原反馈',
  `facts` TEXT NULL COMMENT '事实',
  `hypothesis` TEXT NULL COMMENT '假设',
  `change_note` TEXT NULL COMMENT '变更及影响',
  `state` VARCHAR(64) NOT NULL COMMENT '处理状态',
  `approved_by` VARCHAR(512) NULL COMMENT '批准人',
  `approved_at` DATETIME(3) NULL COMMENT '批准时间',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`)
);
CREATE TABLE IF NOT EXISTS `feedback_requirement` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `feedback_id` BIGINT UNSIGNED NOT NULL COMMENT '反馈',
  `requirement_id` BIGINT UNSIGNED NOT NULL COMMENT '原需求',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_feedback_requirement` (`feedback_id`, `requirement_id`)
);
CREATE TABLE IF NOT EXISTS `evaluation_sample` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `run_id` BIGINT UNSIGNED NOT NULL COMMENT '任务',
  `sample_no` VARCHAR(64) NOT NULL COMMENT '样本编号',
  `question` TEXT NOT NULL COMMENT '问题',
  `reference_answer` TEXT NOT NULL COMMENT '人工参照',
  `user_feedback` TEXT NULL COMMENT '使用者反馈',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_evaluation_sample` (`run_id`, `sample_no`)
);
CREATE TABLE IF NOT EXISTS `evaluation_result` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `sample_id` BIGINT UNSIGNED NOT NULL COMMENT '样本',
  `strategy` VARCHAR(64) NOT NULL COMMENT '实验组',
  `round_no` INT UNSIGNED NOT NULL COMMENT '实验轮次',
  `call_id` BIGINT UNSIGNED NOT NULL COMMENT '模型记录',
  `quality_json` JSON NOT NULL COMMENT '质量计数及指标',
  `elapsed_ms` BIGINT UNSIGNED NOT NULL COMMENT '端到端耗时毫秒',
  `analysis_note` TEXT NULL COMMENT '错误分析与改进',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_evaluation_result` (`sample_id`, `strategy`, `round_no`)
);
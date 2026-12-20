-- MySQL 8.0.16+；请先选择项目专用数据库。重复运行只补建缺失表，不升级已有表。
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS `workflow_run` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `current_step` VARCHAR(64) NOT NULL COMMENT '当前步骤',
  `state` VARCHAR(64) NOT NULL COMMENT '运行状态',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='分析任务';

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
  `raw_text` MEDIUMTEXT NULL COMMENT '原始文本',
  `file_path` TEXT NULL COMMENT '原文件',
  `import_state` VARCHAR(64) NOT NULL COMMENT '导入状态',
  `failure_reason` TEXT NULL COMMENT '失败原因',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_business` (`run_id`, `code`, `revision`),
  FOREIGN KEY (`run_id`) REFERENCES `workflow_run` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='原始资料';

CREATE TABLE IF NOT EXISTS `knowledge_chunk` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `material_id` BIGINT UNSIGNED NOT NULL COMMENT '资料',
  `seq_no` INT UNSIGNED NOT NULL COMMENT '片段序号',
  `locator` VARCHAR(512) NOT NULL COMMENT '原文位置',
  `cleaned_text` MEDIUMTEXT NOT NULL COMMENT '治理后文本',
  `metadata` JSON NULL COMMENT '切分及去重记录',
  `embedding` JSON NULL COMMENT '向量',
  `embedding_model` VARCHAR(512) NULL COMMENT '嵌入模型',
  `index_state` VARCHAR(64) NOT NULL COMMENT '索引状态',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_business` (`material_id`, `seq_no`),
  KEY `idx_search` (`index_state`, `embedding_model`),
  FOREIGN KEY (`material_id`) REFERENCES `material` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='治理后片段';

CREATE TABLE IF NOT EXISTS `ai_call_log` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `run_id` BIGINT UNSIGNED NOT NULL COMMENT '任务',
  `agent_name` VARCHAR(512) NOT NULL COMMENT '智能体',
  `call_kind` VARCHAR(64) NOT NULL COMMENT '模型或工具',
  `target_name` VARCHAR(512) NOT NULL COMMENT '模型或工具名',
  `endpoint` VARCHAR(512) NULL COMMENT '脱敏入口',
  `request_body` MEDIUMTEXT NOT NULL COMMENT '脱敏请求',
  `context_json` JSON NULL COMMENT '命中片段和上下文',
  `response_body` MEDIUMTEXT NULL COMMENT '脱敏响应',
  `branch_note` TEXT NULL COMMENT '分支结果',
  `duration_ms` BIGINT UNSIGNED NULL COMMENT '耗时毫秒',
  `state` VARCHAR(64) NOT NULL COMMENT '状态',
  `failure_reason` TEXT NULL COMMENT '失败原因',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  FOREIGN KEY (`run_id`) REFERENCES `workflow_run` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='模型和工具调用';

CREATE TABLE IF NOT EXISTS `requirement_version` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `run_id` BIGINT UNSIGNED NOT NULL COMMENT '任务',
  `version_no` VARCHAR(64) NOT NULL COMMENT '版本号',
  `parent_id` BIGINT UNSIGNED NULL COMMENT '上一版本',
  `scope_note` TEXT NULL COMMENT '首版范围和取舍',
  `state` VARCHAR(64) NOT NULL COMMENT '审核状态',
  `approved_by` VARCHAR(512) NULL COMMENT '批准人',
  `approved_at` DATETIME(3) NULL COMMENT '批准时间',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_business` (`run_id`, `version_no`),
  FOREIGN KEY (`run_id`) REFERENCES `workflow_run` (`id`),
  FOREIGN KEY (`parent_id`) REFERENCES `requirement_version` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='需求版本';

CREATE TABLE IF NOT EXISTS `requirement` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `version_id` BIGINT UNSIGNED NOT NULL COMMENT '版本',
  `code` VARCHAR(64) NOT NULL COMMENT '需求编号',
  `kind` VARCHAR(64) NOT NULL COMMENT '需求类型',
  `actor` VARCHAR(512) NOT NULL COMMENT '角色',
  `description` TEXT NOT NULL COMMENT '需求描述',
  `model_explanation` TEXT NULL COMMENT '模型解释',
  `goal` TEXT NULL COMMENT '目标',
  `scenario` TEXT NULL COMMENT '场景',
  `constraints_text` TEXT NULL COMMENT '约束',
  `flow_json` JSON NULL COMMENT '主流程及异常',
  `quality_json` JSON NULL COMMENT '质量属性条件指标阈值测法',
  `impact` TEXT NULL COMMENT '影响范围',
  `priority` VARCHAR(64) NULL COMMENT '优先级',
  `priority_reason` TEXT NULL COMMENT '排序与延期依据',
  `acceptance` TEXT NULL COMMENT '验收条件',
  `review_state` VARCHAR(64) NOT NULL COMMENT '确认状态',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_business` (`version_id`, `code`),
  FOREIGN KEY (`version_id`) REFERENCES `requirement_version` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='版本内需求';

CREATE TABLE IF NOT EXISTS `requirement_source` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `requirement_id` BIGINT UNSIGNED NOT NULL COMMENT '需求',
  `chunk_id` BIGINT UNSIGNED NOT NULL COMMENT '原文片段',
  `quote_text` TEXT NOT NULL COMMENT '原话摘录',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_business` (`requirement_id`, `chunk_id`),
  FOREIGN KEY (`requirement_id`) REFERENCES `requirement` (`id`),
  FOREIGN KEY (`chunk_id`) REFERENCES `knowledge_chunk` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='需求证据';

CREATE TABLE IF NOT EXISTS `requirement_relation` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `from_id` BIGINT UNSIGNED NOT NULL COMMENT '起点',
  `to_id` BIGINT UNSIGNED NOT NULL COMMENT '终点',
  `relation_type` VARCHAR(64) NOT NULL COMMENT '关系类型',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_business` (`from_id`, `to_id`, `relation_type`),
  FOREIGN KEY (`from_id`) REFERENCES `requirement` (`id`),
  FOREIGN KEY (`to_id`) REFERENCES `requirement` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='需求关系';

CREATE TABLE IF NOT EXISTS `analysis_issue` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `version_id` BIGINT UNSIGNED NOT NULL COMMENT '版本',
  `issue_type` VARCHAR(64) NOT NULL COMMENT '问题类型',
  `description` TEXT NOT NULL COMMENT '问题',
  `evidence` TEXT NOT NULL COMMENT '证据',
  `confidence_basis` TEXT NOT NULL COMMENT '置信依据',
  `impact` TEXT NOT NULL COMMENT '影响',
  `options_text` TEXT NULL COMMENT '处理建议',
  `reply` TEXT NULL COMMENT '人工答复',
  `state` VARCHAR(64) NOT NULL COMMENT '处理状态',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  FOREIGN KEY (`version_id`) REFERENCES `requirement_version` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='分析与澄清';

CREATE TABLE IF NOT EXISTS `issue_requirement` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `issue_id` BIGINT UNSIGNED NOT NULL COMMENT '问题',
  `requirement_id` BIGINT UNSIGNED NOT NULL COMMENT '受影响需求',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_business` (`issue_id`, `requirement_id`),
  FOREIGN KEY (`issue_id`) REFERENCES `analysis_issue` (`id`),
  FOREIGN KEY (`requirement_id`) REFERENCES `requirement` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='问题涉及需求';

CREATE TABLE IF NOT EXISTS `review_record` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `version_id` BIGINT UNSIGNED NOT NULL COMMENT '审核版本',
  `requirement_id` BIGINT UNSIGNED NULL COMMENT '具体需求',
  `reviewer` VARCHAR(512) NOT NULL COMMENT '评审人',
  `decision` VARCHAR(64) NOT NULL COMMENT '决定',
  `note` TEXT NULL COMMENT '意见',
  `changes_json` JSON NULL COMMENT '修订前后',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  FOREIGN KEY (`version_id`) REFERENCES `requirement_version` (`id`),
  FOREIGN KEY (`requirement_id`) REFERENCES `requirement` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='人工评审记录';

CREATE TABLE IF NOT EXISTS `document_export` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `version_id` BIGINT UNSIGNED NOT NULL COMMENT '需求版本',
  `doc_type` VARCHAR(64) NOT NULL COMMENT '成果类别',
  `file_path` TEXT NOT NULL COMMENT '输出文件',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  FOREIGN KEY (`version_id`) REFERENCES `requirement_version` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='文档与附件';

CREATE TABLE IF NOT EXISTS `document_requirement` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `document_id` BIGINT UNSIGNED NOT NULL COMMENT '成果',
  `requirement_id` BIGINT UNSIGNED NOT NULL COMMENT '需求',
  `section_ref` VARCHAR(512) NOT NULL COMMENT '章节或条目',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_business` (`document_id`, `requirement_id`, `section_ref`),
  FOREIGN KEY (`document_id`) REFERENCES `document_export` (`id`),
  FOREIGN KEY (`requirement_id`) REFERENCES `requirement` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='文档定位';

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
  UNIQUE KEY `uk_business` (`version_id`, `code`),
  FOREIGN KEY (`version_id`) REFERENCES `requirement_version` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='验收测试用例';

CREATE TABLE IF NOT EXISTS `requirement_test` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `requirement_id` BIGINT UNSIGNED NOT NULL COMMENT '需求',
  `case_id` BIGINT UNSIGNED NOT NULL COMMENT '测试用例',
  `acceptance_code` VARCHAR(64) NOT NULL COMMENT '验收编号',
  `criterion` TEXT NOT NULL COMMENT '对应标准',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_business` (`requirement_id`, `case_id`, `acceptance_code`),
  FOREIGN KEY (`requirement_id`) REFERENCES `requirement` (`id`),
  FOREIGN KEY (`case_id`) REFERENCES `test_case` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='需求测试映射';

CREATE TABLE IF NOT EXISTS `test_result` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `case_id` BIGINT UNSIGNED NOT NULL COMMENT '测试用例',
  `method_name` VARCHAR(512) NOT NULL COMMENT '验证方法',
  `actual` TEXT NOT NULL COMMENT '实测结果',
  `outcome` VARCHAR(64) NOT NULL COMMENT '判定',
  `evidence_path` TEXT NULL COMMENT '证据位置',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  FOREIGN KEY (`case_id`) REFERENCES `test_case` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='实测记录';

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
  PRIMARY KEY (`id`),
  FOREIGN KEY (`version_id`) REFERENCES `requirement_version` (`id`),
  FOREIGN KEY (`new_version_id`) REFERENCES `requirement_version` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='反馈与变更';

CREATE TABLE IF NOT EXISTS `feedback_requirement` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `feedback_id` BIGINT UNSIGNED NOT NULL COMMENT '反馈',
  `requirement_id` BIGINT UNSIGNED NOT NULL COMMENT '原需求',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_business` (`feedback_id`, `requirement_id`),
  FOREIGN KEY (`feedback_id`) REFERENCES `feedback` (`id`),
  FOREIGN KEY (`requirement_id`) REFERENCES `requirement` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='反馈涉及需求';

CREATE TABLE IF NOT EXISTS `business_batch` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `run_id` BIGINT UNSIGNED NOT NULL COMMENT '任务',
  `batch_type` VARCHAR(64) NOT NULL COMMENT '业务类型',
  `source_ref` TEXT NOT NULL COMMENT '来源及授权说明',
  `output_dir` TEXT NULL COMMENT '图片输出目录',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  FOREIGN KEY (`run_id`) REFERENCES `workflow_run` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='文案或图片批次';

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
  UNIQUE KEY `uk_business` (`batch_id`, `row_no`),
  CHECK (`row_no` >= 2),
  FOREIGN KEY (`batch_id`) REFERENCES `business_batch` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='面料原行与文案';

CREATE TABLE IF NOT EXISTS `submission_receipt` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `row_id` BIGINT UNSIGNED NOT NULL COMMENT '文案原行',
  `submitted_text` TEXT NOT NULL COMMENT '实际提交内容',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_business` (`row_id`),
  FOREIGN KEY (`row_id`) REFERENCES `copywriting_row` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='测试页成功回执';

CREATE TABLE IF NOT EXISTS `clothing_image` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `batch_id` BIGINT UNSIGNED NOT NULL COMMENT '图片批次',
  `relative_path` VARCHAR(512) COLLATE utf8mb4_0900_as_cs NOT NULL COMMENT '相对路径',
  `features` JSON NULL COMMENT '人物方向景别平铺面料配件',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_business` (`batch_id`, `relative_path`),
  FOREIGN KEY (`batch_id`) REFERENCES `business_batch` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='图片特征';

CREATE TABLE IF NOT EXISTS `image_mapping` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `batch_id` BIGINT UNSIGNED NOT NULL COMMENT '图片批次',
  `image_id` BIGINT UNSIGNED NULL COMMENT '来源图',
  `target_name` VARCHAR(512) NOT NULL COMMENT '目标文件名',
  `state` VARCHAR(64) NOT NULL COMMENT '预览缺图跳过冲突或完成',
  `reason` TEXT NULL COMMENT '原因',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_business` (`batch_id`, `target_name`),
  FOREIGN KEY (`batch_id`) REFERENCES `business_batch` (`id`),
  FOREIGN KEY (`image_id`) REFERENCES `clothing_image` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='选图预览和执行结果';

CREATE TABLE IF NOT EXISTS `evaluation_sample` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `run_id` BIGINT UNSIGNED NOT NULL COMMENT '任务',
  `sample_no` VARCHAR(64) NOT NULL COMMENT '样本编号',
  `question` TEXT NOT NULL COMMENT '问题',
  `reference_answer` TEXT NOT NULL COMMENT '人工参照',
  `user_feedback` TEXT NULL COMMENT '使用者反馈',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_business` (`run_id`, `sample_no`),
  FOREIGN KEY (`run_id`) REFERENCES `workflow_run` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='对照实验样本';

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
  UNIQUE KEY `uk_business` (`sample_id`, `strategy`, `round_no`),
  FOREIGN KEY (`sample_id`) REFERENCES `evaluation_sample` (`id`),
  FOREIGN KEY (`call_id`) REFERENCES `ai_call_log` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='逐样本实验结果';

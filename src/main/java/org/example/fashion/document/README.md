# E 模块运行与交接

本模块实现 D02–D06、W08、V01–V03。数据库使用 sql/init.sql 的既有表，无生产表结构变更。

## 运行依赖

Java 21。通过 RequirementService.getApprovedVersion 取得 B 的指定获批快照。
模型实验通过 A 的 AiService 和 MaterialService 调用，缺服务返回错误，缺证据的 RAG 暂停。
E 不创建或修改 B 的需求版本。反馈批准前，需由 B 建立同任务下 parentId 指向原版本的新批准版本。

文件目录可通过 fashion.document.output-dir 配置，默认 ./data/documents。
该目录包含业务输出，不应加入源码提交。复制项目时须另行保留数据库与输出目录，避免历史记录失去文件。

## 页面入口

成果中心 /documents；双向追踪 /trace；验证评估 /verification。
通过 runId 恢复任务，通过版本选择器指定版本。
七项成果支持 DOCX 主文档及 XLSX 附件。生成约束和工具说明位于 XLSX 独立工作表。
PRD 与 SRS 记录发布检查缺口，缺失业务数据仍需业务审核补全。
测试预期不会自动成为实测。执行记录需人工提供观察结果、方法和证据位置。
同样本实验按 sampleId、strategy、roundNo 配对，人工参照不注入提示或检索。
新轮次可用于改进复测，历史结果保留。分母为零显示不适用。

## 模块内部 HTTP

GET /api/versions/{versionId}/documents 查询历史导出。
GET /api/versions/{versionId}/verification 查询用例、结果及两种方法完成情况。
POST /api/versions/{versionId}/cases 创建验收映射用例。
POST /api/versions/{versionId}/cases/{caseId}/results 追加执行记录。
GET、POST /api/versions/{versionId}/feedback 查询或登记事实、假设和变更建议。
POST /api/feedback/{id}/decision 人工批准或退回，批准需 newVersionId。
GET /api/feedback/{id}/impact 查询关联文档、测试、版本差异和回归情况。
POST /api/feedback/{id}/documents 重新生成已批准变更版本的指定成果。
GET、POST /api/runs/{runId}/evaluation 管理实验样本和人工参照。
POST /api/evaluation/samples/{id}/execute 输入 strategy 和 roundNo 执行一个策略。
POST /api/evaluation/results/{id}/review 保存人工分子分母和错误分析。
GET /api/runs/{runId}/evaluation/metrics?roundNo=1 查看同轮次配对统计。

## 检查

后端运行 mvnw.cmd test。若环境禁止 Mockito 动态 attach，可通过 argLine 配置
本机 Maven 缓存中的 mockito-core JAR 作为 javaagent，保持代码配置不变。
前端运行 npm run build、node tests/document.mjs、node tests/verification.mjs。
模块测试使用显式替身验证跨模块契约，不代表真实模型或 B 接口已联调。
完整联调需 B 的批准版本、A 的真实模型及检索服务和独立测试数据库。

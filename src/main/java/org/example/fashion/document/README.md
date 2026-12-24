# E 模块运行与交接

本模块实现 D02–D06、W08、V01–V03。数据库使用 sql/init.sql 的既有表，无生产表结构变更。

## 运行依赖

Java 21。通过 RequirementService.getApprovedVersion 取得 B 的指定获批快照。
模型实验通过 A 的 AiService 和 MaterialService 调用，缺服务返回错误，缺证据的 RAG 暂停。
E 不创建或修改 B 的需求版本。反馈先由人工批准。B 根据批准结果建立并批准新版本，E 再关联同任务下 parentId 指向原版本的新批准版本。已有批准子版本时，也可在审核动作中一并关联。

文件目录可通过 fashion.document.output-dir 配置，默认 ./data/documents。
该目录包含业务输出，不应加入源码提交。复制项目时须另行保留数据库与输出目录，避免历史记录失去文件。

## 页面入口

成果中心 /documents；双向追踪 /trace；验证评估 /verification。
通过 runId 恢复任务，通过版本选择器指定版本。
七项成果支持 DOCX 主文档及 XLSX 附件。生成约束和工具说明位于 XLSX 独立工作表。
三份主文档与附件记录发布检查缺口，缺失业务数据仍需业务审核补全。质量字段检查使用 attribute、condition、metric、threshold、method，缺项逐项提示。
测试预期不会自动成为实测。执行记录需人工提供观察结果、方法和证据位置。
同样本实验按 sampleId、strategy、roundNo 配对，人工参照不注入提示或检索。
新轮次可用于改进复测，历史结果保留。分母为零显示不适用。

## 模块内部 HTTP

GET /api/versions/{versionId}/documents 查询历史导出。
GET /api/versions/{versionId}/verification 查询用例、结果及两种方法完成情况。
POST /api/versions/{versionId}/cases 创建验收映射用例。
POST /api/versions/{versionId}/cases/{caseId}/results 追加执行记录。
GET、POST /api/versions/{versionId}/feedback 查询或登记事实、假设和变更建议。
POST /api/feedback/{id}/decision 人工批准或退回，newVersionId 可稍后关联。
POST /api/feedback/{id}/version 关联 B 提供的批准子版本。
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


## 按分工验收

|范围|实现与检查依据|
|---|---|
|D02|分析报告覆盖业务问题、涉众、来源、问题处理、取舍及待确认项，使用真实需求标题保存章节定位。|
|D03|PRD 独立组织目标、版本范围、用户故事、页面交互、流程和验收。|
|D04|SRS 按功能、非功能、业务规则分类，保留输入输出、前后置、异常、质量和测试映射。|
|D05|七项逐份或批量导出。DOCX 可编辑，XLSX 分表保存来源、用例、实测和评审。失败批次数据库与文件一起回滚。|
|D06|需求、测试、来源三种入口限定版本查询。章节链接跳转预览段落或真实工作表行，用例链接进入验证详情。|
|W08、V01|用例独立保存输入与预期，实测按方法与证据追加。两种方法、确认需求测试覆盖、各方法最新结果和未解决反馈共同决定 E 验证状态。|
|V02|事实、假设、拟议变更分开记录。人工批准后关联 B 的批准子版本，可查看左右差异、受影响文档与测试，再生成新版本文档和登记回归。|
|V03|同样本、同轮次 DIRECT/RAG 配对，保留响应、证据和 callId。人工分子分母统计可复算，零分母不适用，保留改进分析及多轮复测。|

针对性测试包括 DocumentArtifactTest（主文档结构、真实章节、HTML 转义、回滚、草稿拒绝和矩阵前置条件）、
VerificationFlowTest（反查原文、版本隔离、多方法记录、失败复测、反馈子版本、覆盖缺口）、
EvaluationFlowTest（同题配对、参照隔离、缺证据与失败不写成功记录、HTTP ID 精度和统计原始记录）。

## 需要 A 协调的共享逻辑

当前 A 的 WorkflowService 在 W08 仅判断 getResults 返回非空。实测列表应继续保留失败和历史记录，
列表非空不能作为验证全部完成的依据。建议 A 在步骤状态读取时复用本模块
GET /api/versions/{versionId}/verification 的 complete、unresolved 和 traceCoverage 判断。
本提交保留原 VerificationService 签名与原始结果语义，没有修改 A 的调度代码。

原始批准版本、资料访问权限和模型调用日志由 B、A 提供。现阶段使用任务说明允许的测试替身验证 E 的跨模块契约，
真实模型、B 批准版本和完整数据库联调须在各提供方实现合入后执行。测试数据仅存在 src/test 和前端 tests 文件。

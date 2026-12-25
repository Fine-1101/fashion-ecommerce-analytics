# B 模块（requirement）交付说明

范围：W04 抽取与建模、W05 分析与澄清、W06 排序与规划、W07 审核与发布、D01 统一需求记录。

## 后端（src/main/java/org/example/fashion/requirement）

- `RequirementServiceImpl`：W04 `extract`（模型抽取→校验 JSON→草稿版本、需求 FR-001 起顺序编号、来源按片段编号过滤、关系与问题）、W05 `analyze`（六类问题、去重、未覆盖时补一条人工确认项）与 `reply`/`evaluateReply`（人工答复 / 澄清智能体判断，OPEN 未清不能批准）、W06 `plan`（MoSCoW 排序必须覆盖全量需求，否则 502 且不写库）、W07 `review`（SUBMIT→PENDING_REVIEW、APPROVE 冻结并记录审核人/时间、RETURN）、`edit`（单条修改/确认/退回，记录 before/after）、`newVersion`（基于批准版建新版本，复用 FR 编号、新主键，重建来源/关系/问题）、`addRequirement`、`updateScope`、`discardDraft`、`summary`（D01 统计与待确认清单）。
- `RequirementService` 扩大为模块接口（getApprovedVersion 仍按 docs/05 只返回批准版本，未批准 409）。
- `RequirementStepsImpl` 实现 `workflow.RequirementSteps`（docs/05 约定）：W04 未传版本时新建或沿用唯一草稿/退回版本，W05/W06 沿用当前版本。其它模块测试无需求表时按“未接入”返回空版本，由 WorkflowService 暂停。
- 冻结规则：只有 DRAFT/RETURNED 可写；PENDING_REVIEW 只能批准/退回；APPROVED 任何写操作 409，修改须 newVersion。
- 模型输出解析在 DraftParser；模型调用经 A 的 AiService.generate(runId, agentName, prompt, evidence)，证据为 A 检索到的片段，调用记录与脱敏由 A 的 CallLog 负责。

## 接口

docs/05 共享：GET /api/runs/{runId}/versions、GET /api/versions/{versionId}/requirements。
模块内部：GET /api/runs/{runId}/versions/{versionId}、POST /api/runs/{runId}/version-steps/W04|W05|W06、POST /api/issues/{id}/reply、POST /api/issues/{id}/evaluate、PATCH /api/versions/{id}/scope、POST /api/versions/{id}/review、POST /api/versions/{id}/requirements/{rid}/review、POST /api/versions/{id}/requirements、POST /api/versions/{id}/new、DELETE /api/runs/{runId}/versions/{id}（放弃草稿）、GET /api/versions/{id}/summary。

## 前端（src/views/requirement、src/api/requirement.js）

Extraction.vue（W04）、Clarification.vue（W05）、Planning.vue（W06）、Review.vue（W07 + D01 指标）、VersionBar.vue、useRequirementFlow.js、useVersions.js、requirementKit.js。页面在工作台中由 Workbench.vue 直接挂载，独立请求本模块接口；未改动共享文件。

## 测试与验证

- `RequirementFlowTest`（4 个用例，真实 HTTP + 测试专用 H2 + 本地假模型服务）：W04 抽取/编号/来源过滤/关系与问题、W05 六类问题/澄清智能体分支/重复分析不重复、W06 排序与失败不覆盖、W07 修订记录/提交/退回/批准/冻结、D01 汇总、v2 复用编号新主键与跨版本 404/不串版、错误码（400/404/409/502）、与 WorkflowService 的 W04→W05 暂停、W06→W07 等待批准、批准后继续。
- 已用真实 MySQL 8.0（临时库）+ 打包 jar + 假模型服务走通同一接口流程：W03 通过→execute 停在 W05→澄清→W06 排序→SUBMIT/RETURN/APPROVE→批准版修改 409→newVersion v2 同编号新主键→跨版本 404。
- 未验证：真实大模型输出质量（测试用假模型固定回复）；前端浏览器点击交互未做自动化（npm run build 通过，vite dev 编译 4 个页面通过）。
- 注意：A 的 `WorkflowEvidenceTest` 使用无需求表的 H2，且未用 @MockitoBean 替换 RequirementService；B 的 RequirementSteps 接入后该测试在 W03 通过后会进入 W04。按分工未修改 A 的测试文件；其独立运行会失败（BadSqlGrammar requirement_version），建议 A 在该测试加 `@MockitoBean RequirementService`（本模块 RequirementStepsImpl 已能按替身暂停，但 WorkflowService 的 W07 分支仍会直接调用真实 getApprovedVersion）。
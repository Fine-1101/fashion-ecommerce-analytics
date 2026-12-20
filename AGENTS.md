# 后端开发约定

- 以 docs/02 至 06 和 sql/init.sql 为依据，保留现有单体工程和模块边界。
- 仅实现本轮明确功能。复用已有 DTO、ApiResponse、PageResult 和 Mapper，跨模块通过约定的 Service 调用。
- 不提交口令或令牌，不用固定结果代替实际 AI 请求。资料原件和测试参考答案分开。
- 完成后核对需求覆盖和无关改动，执行 Maven Wrapper 测试，说明未验证项。


## 五人协作

|成员|模块标识|后端包|前端 views 子目录|前端 api 文件名（.js）|负责范围|
|---|---|---|---|---|---|
|A|ai|ai、material、workflow|ai、material|ai、material、workflow|W01–03、AI01–03、八步调度|
|B|requirement|requirement|requirement|requirement|W04–07、D01|
|C|copywriting|copywriting|copywriting|copywriting|C01–04|
|D|image|image|image|image|P01–10|
|E|document|document、verification|document、verification|document、verification|D02–06、W08、V01–03|

A 维护公共入口，负责合入确实需要的共享变更。B–E 直接编辑已注册的页面及自己模块的请求文件。对外 DTO 和 Service 签名变更由提供方协调所有调用方，先更新 docs/05 再合入实现。仅实现当前任务。测试按模块新增文件，避免同时修改同一个测试类或用例。不得用模拟成功代替真实流程。

每人只改自己模块及其测试、src/main/resources/modules/模块标识.properties 和 sql/changes/模块标识/。pom.xml、common、config、application.properties、sql/init.sql 由 A 统一维护。workflow 只编排，步骤业务由对应模块提供。详见 docs/07-模块开发任务说明.md。

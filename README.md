# 服装电商智能需求分析系统 · 后端

JDK 21、Maven Wrapper 3.9.16、Spring Boot 4.2.1、MyBatis-Plus 3.5.15、MySQL 8。命令在仓库根目录运行。先用 `.\mvnw.cmd -v` 确认 Java 版本。IDEA 也应选择项目 Wrapper 和 JDK 21。

## 初始化和启动

按 [数据库设计](docs/04-数据库设计.md) 建立项目专用库，选中该库后在 MySQL 客户端执行 `SOURCE sql/init.sql`。应用不自动修改库表。默认连接 localhost:3306/fashion_ecommerce_analytics。配置入口是 [application.properties](src/main/resources/application.properties)，可通过 DB_URL、DB_USER、DB_PASSWORD 覆盖。不要提交真实密码。

PowerShell 7 示例：

```powershell
$env:DB_USER = Read-Host 'MySQL 用户'
$env:DB_PASSWORD = Read-Host 'MySQL 密码' -MaskInput
.\mvnw.cmd package
& "$env:JAVA_HOME/bin/java.exe" -jar target/fashion-ecommerce-analytics-0.0.1-SNAPSHOT.jar
```

单独运行 `.\mvnw.cmd test` 使用测试专用 H2 内存库，仅建任务和资料两张表，不需要本地 MySQL。正式启动后用下一节验证实际数据库连接。

## 可用接口

在另一个 PowerShell 窗口中运行：

```powershell
$base = 'http://localhost:8080/api/runs'
$run = (Invoke-RestMethod $base -Method Post).data
$path = "$base/$($run.runId)/materials"
$body = @{
    code='E07'; revision='v1'; sourceType='RULE'; title='颜色图'
    sourceRef='作业2'; sourceDate='2026-12-20'; accessScope='课程'
    ownerName='审核员'; rawText='颜色图不得与主图重复'
} | ConvertTo-Json
$item = (Invoke-RestMethod $path -Method Post -ContentType 'application/json;charset=UTF-8' -Body $body).data
Invoke-RestMethod "$base/$($run.runId)"
(Invoke-RestMethod "$path`?page=1&pageSize=20").data
(Invoke-RestMethod "$path/$($item.materialId)").data
```

文本登记后为 PENDING，表示等待 W01 解析。仿真资料另填 simulationBasis。相同任务内 code 与 revision 组合重复返回 409。保留此窗口，重启后重复最后一行可验证持久化。

## 开发边界

主包 org.example.fashion。common 放公共响应、分页、状态及共享批次，config 绑定 AI_TEXT_MODEL、AI_VISION_MODEL、AI_EMBEDDING_MODEL 三个可选模型名称。各业务包按 [架构](docs/03-技术选型与系统架构.md) 组织。25 张表各有 Entity 和 BaseMapper；JSON 列在实体中按字符串存取。

[共享调用约定](docs/05-公共接口与跨模块调用规范.md)中的 11 个跨模块方法目前仅提供 Java 接口及 DTO，未注册虚假实现。尚未接入模型、RAG、八步执行、文案填报、图片识别、文档导出和评估。不要将未实现的接口当作可注入的 Bean。前端和数据集独立维护。

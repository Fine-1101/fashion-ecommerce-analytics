package org.example.fashion.requirement;

import com.sun.net.httpserver.HttpServer;
import org.example.fashion.material.MaterialService;
import org.example.fashion.material.dto.Evidence;
import org.example.fashion.material.dto.TextMaterial;
import org.example.fashion.material.MaterialRegistrationService;
import org.example.fashion.material.KnowledgeService;
import org.example.fashion.common.PageResult;
import org.example.fashion.requirement.dto.RequirementView;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * B 模块端到端测试：真实 HTTP 接口 + 测试专用 H2 + 本地假模型服务（仅替代模型供应商的网络端点，业务全部真实执行）。
 * 覆盖 W04 抽取、W05 六类问题与澄清、W06 排序、W07 修改/批准/退回/冻结、D01 汇总、跨版本不串版。
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:requirement_test;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "spring.sql.init.schema-locations=classpath:schema.sql,classpath:requirement/requirement-test-schema.sql",
        "fashion.ai.text-model=test-chat",
        "fashion.ai.embedding-model=test-vector"
})
class RequirementFlowTest {
    static HttpServer server;
    static final AtomicReference<String> judgeReply = new AtomicReference<>("PASS");
    static String lastChatRequest = "";
    static String lastW03Request = "";
    static final AtomicReference<String> w03Reply = new AtomicReference<>("");
    static final AtomicReference<String> w04Reply = new AtomicReference<>("{}");
    static final AtomicReference<String> w05Reply = new AtomicReference<>("{\"issues\":[]}");
    static final AtomicReference<String> w06Reply = new AtomicReference<>("{}");
    static final AtomicReference<String> reviewReply = new AtomicReference<>("{}");

    static final String MATERIAL = "颜色图必须有人物主体。颜色图不得与主图重复。检索需要在3秒内返回。文案50到65字。";

    /** 测试库补充表：沿用 A 的 WorkflowEvidenceTest 做法，从 sql/init.sql 截取与生产同构的建表语句。 */
    @BeforeAll
    static void tables(@Autowired JdbcTemplate db) throws Exception {
        String sql = Files.readString(Path.of("sql/init.sql"));
        for (String name : List.of("ai_call_log")) {
            int start = sql.indexOf("CREATE TABLE IF NOT EXISTS `" + name + "`");
            String ddl = sql.substring(start, sql.indexOf(" ENGINE", start))
                    .replace(" JSON ", " TEXT ").replace(" MEDIUMTEXT", "TEXT");
            db.execute(ddl);
        }
    }

    @DynamicPropertySource
    static void model(DynamicPropertyRegistry properties) throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String response = "{\"data\":[{\"embedding\":[1,0]}]}";
            if (exchange.getRequestURI().getPath().contains("chat")) {
                if (request.contains("独立核查")) {
                    response = chatJson(judgeReply.get());
                } else if (request.contains("你是需求评审智能体，")) {
                    response = chatJson(w05Reply.get());
                } else if (request.contains("你是需求排序智能体，")) {
                    response = chatJson(w06Reply.get());
                } else if (request.contains("你是需求分析智能体，")) {
                    lastChatRequest = request;
                    response = chatJson(w04Reply.get());
                } else if (request.contains("你是澄清助理，")) {
                    response = chatJson(reviewReply.get());
                } else {
                    lastW03Request = request;
                    response = chatJson(w03Reply.get());
                }
            }
            byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        properties.add("fashion.ai.base-url", () -> "http://127.0.0.1:" + server.getAddress().getPort());
    }

    private static String chatJson(String content) {
        String escaped = content.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "");
        return "{\"choices\":[{\"message\":{\"content\":\"" + escaped + "\"}}]}";
    }

    @Autowired WebApplicationContext context;
    @Autowired ObjectMapper json;
    @Autowired MaterialRegistrationService materials;
    @Autowired KnowledgeService knowledge;
    @Autowired MaterialService materialService;
    @Autowired RequirementService requirementService;
    @Autowired RequirementStepsImpl stepsImpl;
    @Autowired RequirementServiceImpl operations;

    private MockMvc mvc() { return MockMvcBuilders.webAppContextSetup(context).build(); }

    private JsonNode call(MockMvc mvc, org.springframework.test.web.servlet.RequestBuilder builder, int expected) throws Exception {
        MvcResult result = mvc.perform(builder).andExpect(status().is(expected)).andReturn();
        byte[] body = result.getResponse().getContentAsByteArray();
        return body.length == 0 ? json.nullNode() : json.readTree(body);
    }

    private JsonNode post(MockMvc mvc, String path, String body, int expected) throws Exception {
        return call(mvc, MockMvcRequestBuilders.post(path)
                .contentType("application/json").content(body == null ? "{}" : body), expected).at("/data");
    }

    /** 记录一次任务的片段编号，用于 W03 回答中引用。 */
    private Long runId;
    private long chunkId;

    /** 建任务 → 登记资料 → W01 导入 → W02 建库，并用检索结果确定片段编号；另建一任务走真实 W03 引用核验。 */
    private Long prepareRun(MockMvc mvc) throws Exception {
        JsonNode run = call(mvc, MockMvcRequestBuilders.post("/api/runs")
                .contentType("application/json").content("{}"), 200).at("/data");
        Long id = run.get("runId").asLong();
        var m = materials.register(id, new TextMaterial("R-" + id, "v1", "业务规则", "选图与文案规则",
                "作业2", LocalDate.now(), "课程", "审核员", null, MATERIAL));
        String input = "{\"materialIds\":[\"" + m.materialId() + "\"],\"question\":\"颜色图\"}";
        post(mvc, "/api/runs/" + id + "/steps/W01", input, 200);
        post(mvc, "/api/runs/" + id + "/steps/W02", input, 200);
        // 用资料原文作为检索问题：每个片段向量与其一致，命中集合稳定（按 chunkId 升序返回）
        List<Evidence> hits = knowledge.search(id, MATERIAL, 5);
        assertFalse(hits.isEmpty(), "测试资料应能检索到片段");
        runId = id;
        chunkId = hits.getFirst().chunkId();
        // W03 的回答必须引用命中片段且独立核查通过，后续 execute 才能推进到 W04
        w03Reply.set("根据片段内容：[" + chunkId + "] " + hits.getFirst().cleanedText());
        judgeReply.set("PASS");
        return id;
    }

    /** 新任务从 W01 走到 W03：设置回答引用片段并让独立核查通过，验证与 A 的步骤衔接。 */
    private void verifyW03(MockMvc mvc) throws Exception {
        JsonNode run = call(mvc, MockMvcRequestBuilders.post("/api/runs")
                .contentType("application/json").content("{}"), 200).at("/data");
        Long id = run.get("runId").asLong();
        var m = materials.register(id, new TextMaterial("R-" + id, "v1", "业务规则", "选图与文案规则",
                "作业2", LocalDate.now(), "课程", "审核员", null, MATERIAL));
        String input = "{\"materialIds\":[\"" + m.materialId() + "\"],\"question\":\"颜色图\"}";
        post(mvc, "/api/runs/" + id + "/steps/W01", input, 200);
        post(mvc, "/api/runs/" + id + "/steps/W02", input, 200);
        String qBody = "{\"materialIds\":[\"" + m.materialId() + "\"],\"question\":\"颜色图\"}";
        var hit = materialService.search(id, MATERIAL, 5).getFirst();
        w03Reply.set("根据片段内容：[" + hit.chunkId() + "] " + hit.cleanedText());
        judgeReply.set("PASS");
        lastChatRequest = "";

        JsonNode w03 = post(mvc, "/api/runs/" + id + "/steps/W03", qBody, 200);
        assertEquals("W04", w03.get("currentStep").asString(), "W03 引用核验通过后应进入 W04: " + w03);
        // 连续运行从 W04 开始：W04 抽取 → W05 分析，仍有 OPEN 问题 → 停在 W05 等待人工处理
        w04Reply.set(extractionJson(hit.chunkId()));
        w05Reply.set("{\"issues\":[]}");
        JsonNode flow = post(mvc, "/api/runs/" + id + "/execute", "{\"question\":\"颜色图\"}", 200);
        assertEquals("W05", flow.get("currentStep").asString(), "连续运行应推进 W04 并停在 W05: " + flow);
        assertEquals("WAITING_CONFIRMATION", flow.get("state").asString());
        assertTrue(flow.get("versionId").asString().length() > 0);
        assertFalse(flow.at("/result/issueIds").isEmpty());
    }

    private String extractionJson(long c) {
        return "{\"scopeNote\":\"初版范围\",\"requirements\":["
                + "{\"kind\":\"FUNCTIONAL\",\"actor\":\"业务运营\",\"description\":\"颜色图必须包含人物主体\","
                + "\"goal\":\"满足平台颜色图要求\",\"scenario\":\"图片上传\",\"modelExplanation\":\"从规则原文抽取\","
                + "\"constraintsText\":\"颜色图不得与主图重复\",\"flowJson\":{\"main\":[\"选择图片\",\"校验人物\"],\"exceptions\":[\"无人物时提示\"]},"
                + "\"impact\":\"图片处理\",\"acceptance\":\"颜色图有人物且未被选为主图\","
                + "\"sources\":[{\"chunkIds\":[" + c + "],\"quote\":\"颜色图必须有人物主体\"}]},"
                + "{\"kind\":\"NON_FUNCTIONAL\",\"actor\":\"系统\",\"description\":\"检索响应时间不超过3秒\","
                + "\"modelExplanation\":\"性能要求\",\"qualityJson\":{\"attribute\":\"性能\",\"condition\":\"100条资料\",\"metric\":\"P95耗时\",\"threshold\":\"<=3s\",\"testMethod\":\"压测统计\"},"
                + "\"acceptance\":\"压测报告中P95不超过3秒\",\"sources\":[{\"chunkIds\":[" + c + "],\"quote\":\"检索需要在3秒内返回\"}]},"
                + "{\"kind\":\"BUSINESS_RULE\",\"actor\":\"业务运营\",\"description\":\"文案字数50–65字\","
                + "\"acceptance\":\"逐行统计字数\",\"sources\":[{\"chunkIds\":[" + c + ",999999],\"quote\":\"文案50到65字\"}]}],"
                + "\"relations\":[{\"fromIndex\":1,\"toIndex\":2,\"relationType\":\"依赖\"},"
                + "{\"fromIndex\":1,\"toIndex\":1,\"relationType\":\"自环\"}],"
                + "\"issues\":[{\"issueType\":\"AMBIGUITY\",\"description\":\"颜色图中“下面”指哪个角度\",\"evidence\":\"下面或者侧面\","
                + "\"confidenceBasis\":\"原文用词不确定\",\"impact\":\"FR-001 选图\",\"optionsText\":\"补充角度定义\",\"requirementIndexes\":[1]},"
                + "{\"issueType\":\"OMISSION\",\"description\":\"未说明文案授权流程\",\"evidence\":\"仅要求自动填报\",\"confidenceBasis\":\"规则没有覆盖授权\","
                + "\"impact\":\"FR-003\",\"optionsText\":\"补充授权规则\",\"requirementIndexes\":[3]},"
                + "{\"issueType\":\"DUPLICATE\",\"description\":\"两条规则均描述颜色图\",\"evidence\":\"规则重复\",\"confidenceBasis\":\"语义相近\","
                + "\"impact\":\"FR-001\",\"optionsText\":\"合并\",\"requirementIndexes\":[1]},"
                + "{\"issueType\":\"CONFLICT\",\"description\":\"字数要求与示例长度冲突\",\"evidence\":\"原文50字\",\"confidenceBasis\":\"示例仅40字\","
                + "\"impact\":\"FR-003\",\"optionsText\":\"确认字数口径\",\"requirementIndexes\":[3]},"
                + "{\"issueType\":\"DEPENDENCY\",\"description\":\"颜色图依赖主图选择结果\",\"evidence\":\"排除主图\",\"confidenceBasis\":\"规则明确\","
                + "\"impact\":\"FR-001\",\"optionsText\":\"先后顺序\",\"requirementIndexes\":[1]},"
                + "{\"issueType\":\"RISK\",\"description\":\"模型可能编造面料性能\",\"evidence\":\"coolmax 需补充\",\"confidenceBasis\":\"只有成分名\","
                + "\"impact\":\"FR-003\",\"optionsText\":\"缺资料时禁止生成\",\"requirementIndexes\":[3]}]}";
    }

    private String analysisJson() {
        return "{\"issues\":[{\"issueType\":\"AMBIGUITY\",\"description\":\"“下面”指正面还是下摆\",\"evidence\":\"下面或者侧面\","
                + "\"confidenceBasis\":\"原文未定义角度\",\"impact\":\"FR-001\",\"optionsText\":\"在 W05 保存人工答复\",\"requirementCodes\":[\"FR-001\",\"NOT-EXIST\"]},"
                + "{\"issueType\":\"UNKNOWN\",\"description\":\"非法类型应被忽略\",\"evidence\":\"\",\"confidenceBasis\":\"\",\"impact\":\"\",\"requirementCodes\":[]}]}";
    }

    private String planJson() {
        return "{\"priorities\":[{\"code\":\"FR-003\",\"priority\":\"SHOULD\",\"reason\":\"依赖生成结果，列首版增强\"},"
                + "{\"code\":\"FR-001\",\"priority\":\"MUST\",\"reason\":\"核心选图功能，证据直接支持\"},"
                + "{\"code\":\"FR-002\",\"priority\":\"COULD\",\"reason\":\"性能指标需压测资源，首版可延后\"},"
                + "{\"code\":\"FR-004\",\"priority\":\"SHOULD\",\"reason\":\"依赖生成结果，列首版增强\"},"
                + "{\"code\":\"FR-999\",\"priority\":\"WONT\",\"reason\":\"不存在的编号\"}],"
                + "\"scopeNote\":\"首版做 FR-001 与 FR-003，FR-002 压测后补\"}";
    }

    @Test
    void fullRequirementFlowAndVersionIsolation() throws Exception {
        MockMvc mvc = mvc();
        verifyW03(mvc);
        Long id = prepareRun(mvc);
        long c = chunkId;

        // ---- W04 抽取与建模
        w04Reply.set(extractionJson(c));
        JsonNode w04 = post(mvc, "/api/runs/" + id + "/version-steps/W04", "{\"question\":\"颜色图\"}", 200);
        assertEquals("DRAFT", w04.get("state").asString());
        assertEquals("v1", w04.get("versionNo").asString());
        String versionId = w04.get("versionId").asString();
        assertEquals(3, w04.at("/requirements").size());
        assertEquals("FR-001", w04.at("/requirements/0/code").asString());
        assertEquals("FR-002", w04.at("/requirements/1/code").asString());
        assertEquals("NON_FUNCTIONAL", w04.at("/requirements/1/kind").asString());
        assertEquals("性能", w04.at("/requirements/1/qualityJson/attribute").asString());
        assertEquals(2, w04.at("/requirements/0/flowJson/main").size());
        assertEquals("PENDING", w04.at("/requirements/0/reviewState").asString());
        assertEquals(1, w04.at("/requirements/0/sources").size(), "只保留证据里存在的片段");
        assertEquals(c, w04.at("/requirements/0/sources/0/chunkId").asLong());
        assertEquals(1, w04.at("/requirements/2/sources").size(), "不存在的片段编号被忽略");
        assertFalse(w04.at("/requirements/0/sources/0/locator").asString().isBlank(), "出处来自 locate");
        assertEquals(1, w04.at("/relations").size(), "自环关系被忽略");
        assertEquals("依赖", w04.at("/relations/0/relationType").asString());
        assertEquals(6, w04.at("/issues").size(), "六类问题全部入库");
        for (String type : List.of("DUPLICATE", "AMBIGUITY", "OMISSION", "CONFLICT", "DEPENDENCY", "RISK"))
            assertTrue(containsIssue(w04, type), "缺少问题类型 " + type);
        // 问题的受影响需求按序号映射为真实主键
        JsonNode ambiguity = w04.at("/issues/0");
        assertEquals(1, ambiguity.at("/requirementIds").size());
        assertEquals(w04.at("/requirements/0/requirementId").asLong(), ambiguity.at("/requirementIds/0").asLong());
        // 模型提示词中确实注入了证据片段与任务问题
        assertTrue(lastChatRequest.contains("[" + c + "]"), "提示词应含证据片段编号");
        assertTrue(lastChatRequest.contains("颜色图"), "提示词应含证据原文与问题");

        // 同一任务再次 W04：沿用草稿版本，不另建版本
        w04Reply.set(extractionJson(c));
        JsonNode again = post(mvc, "/api/runs/" + id + "/version-steps/W04", "{\"versionId\":\"" + versionId + "\"}", 200);
        assertEquals(versionId, again.get("versionId").asString());
        assertEquals(1, call(mvc, get("/api/runs/" + id + "/versions"), 200).at("/data").size());
        assertEquals(3, again.at("/requirements").size());
        // 不传版本时同样沿用唯一草稿（显式传 versionId 才重新抽取；workflow 的序列化结果中 versionId 为 null 时由 RequirementStepsImpl 沿用）
        w04Reply.set(extractionJson(c));
        JsonNode againAuto = post(mvc, "/api/runs/" + id + "/version-steps/W04", "{\"versionId\":\"" + versionId + "\"}", 200);
        assertEquals(versionId, againAuto.get("versionId").asString());
        assertEquals(1, call(mvc, get("/api/runs/" + id + "/versions"), 200).at("/data").size());

        // ---- W05 分析与澄清：此时版本仍无「下面指的是哪个角度」问题，模型应真实补出 1 条
        w05Reply.set(analysisJson());
        JsonNode w05 = post(mvc, "/api/runs/" + id + "/version-steps/W05", "{\"versionId\":\"" + versionId + "\"}", 200);
        assertEquals(7, w05.at("/issues").size(), "W04 的 6 条解析问题 + W05 新增 1 条（AMBIGUITY“下面”），非法类型被忽略");
        assertEquals("AMBIGUITY", w05.at("/issues/6/issueType").asString());
        assertTrue(w05.at("/issues/6/description").asString().contains("下面"));
        assertEquals(1, w05.at("/issues/6/requirementIds").size(), "只保留当前版本存在的需求");
        JsonNode w05again = post(mvc, "/api/runs/" + id + "/version-steps/W05", "{\"versionId\":\"" + versionId + "\"}", 200);
        assertEquals(7, w05again.at("/issues").size(), "重复分析不产生重复问题");

        // 仍有 OPEN 问题不得批准
        post(mvc, "/api/versions/" + versionId + "/review", "{\"decision\":\"APPROVE\",\"reviewer\":\"审核员\"}", 409);

        // 澄清智能体分支：判定已解决
        String issueId = w05.at("/issues/0/issueId").asString();
        reviewReply.set("{\"state\":\"RESOLVED\",\"reply\":\"已确认：下面指下摆角度\",\"requirementCodes\":[\"FR-001\"]}");
        JsonNode resolved = post(mvc, "/api/issues/" + issueId + "/evaluate", "{\"reply\":\"下面指下摆角度\"}", 200);
        assertEquals("RESOLVED", resolved.get("state").asString());
        assertTrue(resolved.get("reply").asString().contains("下面指下摆角度"));
        // 未解决的答复保持 OPEN（该答复会进入模型上下文，可能被模型误判为需人工处理，因此随后都人工答复）
        String secondIssue = w05.at("/issues/1/issueId").asString();
        reviewReply.set("{\"state\":\"OPEN\",\"reply\":\"答复含糊\",\"requirementCodes\":[],\"optionsText\":\"请补充授权规则原文\"}");
        JsonNode stillOpen = post(mvc, "/api/issues/" + secondIssue + "/evaluate", "{\"reply\":\"大概可以\"}", 200);
        assertEquals("OPEN", stillOpen.get("state").asString());
        assertEquals("请补充授权规则原文", stillOpen.get("optionsText").asString());
        // 其余问题人工答复
        for (JsonNode issue : w05again.at("/issues")) {
            JsonNode saved = post(mvc, "/api/issues/" + issue.get("issueId").asString() + "/reply",
                    "{\"reply\":\"已按原文确认\",\"state\":\"RESOLVE\"}", 200);
            assertEquals("RESOLVED", saved.get("state").asString());
        }
        // 重新打开再答复
        JsonNode reopened = post(mvc, "/api/issues/" + issueId + "/reply", "{\"reply\":\"还需确认\",\"state\":\"REOPEN\"}", 200);
        assertEquals("OPEN", reopened.get("state").asString());
        assertTrue(reopened.get("reply").asString().contains("还需确认"));
        assertEquals("RESOLVED", post(mvc, "/api/issues/" + issueId + "/reply",
                "{\"reply\":\"确认：下面指下摆\",\"state\":\"RESOLVE\"}", 200).get("state").asString());
        post(mvc, "/api/issues/" + issueId + "/reply", "{\"reply\":\"\"}", 400);
        post(mvc, "/api/issues/" + issueId + "/reply", "{\"reply\":\"x\",\"state\":\"BAD\"}", 400);
        post(mvc, "/api/issues/999999/reply", "{\"reply\":\"x\"}", 404);

        // ---- W06 排序与规划
        w06Reply.set(planJson());
        JsonNode w06 = post(mvc, "/api/runs/" + id + "/version-steps/W06", "{\"versionId\":\"" + versionId + "\"}", 200);
        assertEquals("MUST", w06.at("/requirements/0/priority").asString());
        assertEquals("COULD", w06.at("/requirements/1/priority").asString());
        assertEquals("SHOULD", w06.at("/requirements/2/priority").asString());
        assertTrue(w06.at("/requirements/0/priorityReason").asString().contains("核心选图"));
        assertEquals("首版做 FR-001 与 FR-003，FR-002 压测后补", w06.get("scopeNote").asString());
        // 排序必须覆盖全部需求，否则 502 不改数据
        w06Reply.set("{\"priorities\":[{\"code\":\"FR-001\",\"priority\":\"MUST\",\"reason\":\"x\"}]}");
        post(mvc, "/api/runs/" + id + "/version-steps/W06", "{\"versionId\":\"" + versionId + "\"}", 502);
        assertEquals("COULD", call(mvc, get("/api/versions/" + versionId + "/requirements?page=1&pageSize=20"), 200)
                .at("/data/records/1/priority").asString(), "失败不覆盖原排序");
        // 范围备注可人工修订
        JsonNode scope = call(mvc, MockMvcRequestBuilders.patch("/api/versions/" + versionId + "/scope")
                .contentType("application/json").content("{\"scopeNote\":\"人工修订的取舍说明\"}"), 200).at("/data");
        assertEquals("人工修订的取舍说明", scope.get("scopeNote").asString());

        // ---- D01 汇总
        JsonNode summary = call(mvc, get("/api/versions/" + versionId + "/summary"), 200).at("/data");
        assertEquals(3, summary.get("requirementCount").asInt());
        assertEquals(1, summary.get("functionalCount").asInt());
        assertEquals(1, summary.get("nonFunctionalCount").asInt());
        assertEquals(1, summary.get("qualityAttributeCount").asInt());
        assertEquals(0, summary.get("openIssueCount").asInt());
        assertEquals(3, summary.get("pendingCount").asInt());
        assertEquals(1, summary.get("sourceCount").asInt());
        assertEquals(1, summary.get("mustCount").asInt());

        // ---- W07 修改、确认、退回
        String req2 = w06.at("/requirements/1/requirementId").asString();
        JsonNode edited = post(mvc, "/api/versions/" + versionId + "/requirements/" + req2 + "/review",
                "{\"decision\":\"EDIT\",\"description\":\"检索响应时间不超过3秒（100条资料内）\",\"reviewer\":\"审核员\",\"confirm\":true,\"note\":\"补充条件\"}", 200);
        assertEquals("CONFIRMED", edited.get("reviewState").asString());
        assertEquals("检索响应时间不超过3秒（100条资料内）", edited.get("description").asString());
        // 修订记录保存 before/after
        JsonNode versionNow = call(mvc, get("/api/runs/" + id + "/versions/" + versionId), 200).at("/data");
        JsonNode editRec = null;
        for (JsonNode rec : versionNow.at("/reviews")) {
            if ("EDIT".equals(rec.get("decision").asString()) && rec.get("changesJson").asString().contains("FR-002"))
                editRec = rec;
        }
        assertNotNull(editRec, "应记录修订前后 JSON");
        assertEquals("审核员", editRec.get("reviewer").asString());
        String changes = editRec.get("changesJson").asString();
        assertTrue(changes.contains("before") && changes.contains("after"), "保存修订前后");
        assertTrue(changes.contains("检索响应时间不超过3秒（100条资料内）"), "保存修改后的描述");
        assertTrue(changes.contains("\"code\":\"FR-002\""), "修订记录对应需求");
        assertTrue(changes.contains("PENDING"), "保存修改前确认状态");
        // 退回单条
        JsonNode returnedReq = post(mvc, "/api/versions/" + versionId + "/requirements/" + req2 + "/review",
                "{\"decision\":\"RETURN\",\"reviewer\":\"审核员\",\"note\":\"需补充证据\"}", 200);
        assertEquals("RETURNED", returnedReq.get("reviewState").asString());
        // 退回后待确认过滤
        JsonNode confirmedOnly = call(mvc, get("/api/versions/" + versionId + "/requirements?reviewState=CONFIRMED"), 200).at("/data");
        assertEquals(0, confirmedOnly.get("total").asInt());
        JsonNode pendingOnly = call(mvc, get("/api/versions/" + versionId + "/requirements?reviewState=PENDING"), 200).at("/data");
        assertEquals(2, pendingOnly.get("total").asInt());
        // 人工补充遗漏需求（新编号 FR-004，待确认）
        String addBody = "{\"fields\":{\"kind\":\"FUNCTIONAL\",\"actor\":\"文案编辑\",\"description\":\"仅将校验通过且获授权的文案自动填报\","
                + "\"acceptance\":\"未授权行不提交，成功行不重复提交\"},\"reviewer\":\"审核员\"}";
        JsonNode added = post(mvc, "/api/versions/" + versionId + "/requirements", addBody, 200);
        assertEquals("FR-004", added.get("code").asString());
        assertEquals("PENDING", added.get("reviewState").asString());
        // 再次确认
        post(mvc, "/api/versions/" + versionId + "/requirements/" + req2 + "/review",
                "{\"decision\":\"APPROVE\",\"reviewer\":\"审核员\"}", 200);

        // 版本级：提交审核 → 退回 → 再提交 → 批准
        JsonNode submitted = post(mvc, "/api/versions/" + versionId + "/review",
                "{\"decision\":\"SUBMIT\",\"reviewer\":\"审核员\",\"note\":\"提交审核\"}", 200);
        assertEquals("PENDING_REVIEW", submitted.get("state").asString());
        // 待审期间不可编辑
        post(mvc, "/api/runs/" + id + "/version-steps/W05", "{\"versionId\":\"" + versionId + "\"}", 409);
        // 待审版本的问题不可再答复（答复只对草稿/退回版本开放）
        post(mvc, "/api/issues/" + issueId + "/reply", "{\"reply\":\"x\"}", 409);
        post(mvc, "/api/versions/" + versionId + "/review", "{\"decision\":\"RETURN\",\"reviewer\":\"审核员\",\"note\":\"补充来源\"}", 200);
        assertEquals("RETURNED", call(mvc, get("/api/runs/" + id + "/versions/" + versionId), 200).at("/data/state").asString());
        // 退回后可直接批准（OK），或重新提交审核后再批准（待审状态不能再次提交）
        JsonNode approved = post(mvc, "/api/versions/" + versionId + "/review",
                "{\"decision\":\"APPROVE\",\"reviewer\":\"审核员\",\"note\":\"批准\"}", 200);
        assertEquals("APPROVED", approved.get("state").asString());
        assertEquals("APPROVED", approved.get("state").asString());
        assertEquals("审核员", approved.get("approvedBy").asString());
        assertFalse(approved.get("approvedAt").isNull());

        // 批准版冻结
        post(mvc, "/api/versions/" + versionId + "/requirements/" + req2 + "/review",
                "{\"decision\":\"EDIT\",\"description\":\"试图修改已批准需求\",\"reviewer\":\"审核员\"}", 409);
        post(mvc, "/api/versions/" + versionId + "/review", "{\"decision\":\"RETURN\",\"reviewer\":\"审核员\"}", 409);
        post(mvc, "/api/runs/" + id + "/version-steps/W05", "{\"versionId\":\"" + versionId + "\"}", 409);
        post(mvc, "/api/runs/" + id + "/version-steps/W06", "{\"versionId\":\"" + versionId + "\"}", 409);
        post(mvc, "/api/runs/" + id + "/version-steps/W04", "{\"versionId\":\"" + versionId + "\"}", 409);
        post(mvc, "/api/versions/" + versionId + "/requirements", addBody, 409);

        // 批准版查询与跨模块接口
        var approvedView = requirementService.getApprovedVersion(Long.valueOf(versionId));
        assertEquals("APPROVED", approvedView.state());
        assertEquals(4, approvedView.requirements().size());
        assertNotNull(approvedView.approvedBy());

        // ---- 基于批准版建立 v2：复用编号、新主键、重建来源与问题
        JsonNode v2 = post(mvc, "/api/versions/" + versionId + "/new",
                "{\"reviewer\":\"审核员\",\"versionNo\":\"v2\",\"scopeNote\":\"v2 范围\"}", 200);
        String v2Id = v2.get("versionId").asString();
        assertEquals("v2", v2.get("versionNo").asString());
        assertNotEquals(versionId, v2Id);
        assertEquals(versionId, v2.get("parentId").asString());
        assertEquals("DRAFT", v2.get("state").asString());
        assertEquals(4, v2.at("/requirements").size());
        assertEquals("FR-001", v2.at("/requirements/0/code").asString());
        assertNotEquals(w04.at("/requirements/0/requirementId").asLong(), v2.at("/requirements/0/requirementId").asLong(),
                "v2 生成新需求主键，同编号不覆盖 v1");
        assertEquals(1, v2.at("/relations").size(), "关系按新主键重建");
        assertEquals(v2.at("/requirements/0/requirementId").asLong(), v2.at("/relations/0/fromId").asLong());
        assertEquals(7, v2.at("/issues").size());
        post(mvc, "/api/versions/" + v2Id + "/new", "{\"reviewer\":\"审核员\",\"versionNo\":\"v2\"}", 409);
        // 待审状态不能再次提交：提交后重复提交为 409，退回后可再提交
        assertEquals("PENDING_REVIEW", post(mvc, "/api/versions/" + v2Id + "/review",
                "{\"decision\":\"SUBMIT\",\"reviewer\":\"审核员\"}", 200).get("state").asString());
        post(mvc, "/api/versions/" + v2Id + "/review", "{\"decision\":\"SUBMIT\",\"reviewer\":\"审核员\"}", 409);
        assertEquals("RETURNED", post(mvc, "/api/versions/" + v2Id + "/review",
                "{\"decision\":\"RETURN\",\"reviewer\":\"审核员\"}", 200).get("state").asString());
        assertEquals("PENDING_REVIEW", post(mvc, "/api/versions/" + v2Id + "/review",
                "{\"decision\":\"SUBMIT\",\"reviewer\":\"审核员\"}", 200).get("state").asString());
        // 新版本号自动生成
        JsonNode v3 = post(mvc, "/api/versions/" + v2Id + "/new", "{\"reviewer\":\"审核员\"}", 200);
        assertEquals("v3", v3.get("versionNo").asString());
        // v2 处于待审，不可直接排序（冻结待审/批准版本）；退回后清掉 v2 的 OPEN 问题，再只对 v2 重新排序
        post(mvc, "/api/runs/" + id + "/version-steps/W06", "{\"versionId\":\"" + v2Id + "\"}", 409);
        post(mvc, "/api/versions/" + v2Id + "/review", "{\"decision\":\"RETURN\",\"reviewer\":\"审核员\"}", 200);
        JsonNode v2Now = call(mvc, get("/api/runs/" + id + "/versions/" + v2Id), 200).at("/data");
        for (JsonNode issue : v2Now.at("/issues")) {
            if ("OPEN".equals(issue.get("state").asString()))
                post(mvc, "/api/issues/" + issue.get("issueId").asString() + "/reply", "{\"reply\":\"v2 复核确认\",\"state\":\"RESOLVE\"}", 200);
        }
        w06Reply.set(planJson());
        post(mvc, "/api/runs/" + id + "/version-steps/W06", "{\"versionId\":\"" + v2Id + "\"}", 200);
        assertEquals("MUST", call(mvc, get("/api/versions/" + v2Id + "/requirements?page=1&pageSize=20"), 200)
                .at("/data/records/0/priority").asString(), "v2 独立排序");
        assertEquals("MUST", call(mvc, get("/api/versions/" + versionId + "/requirements?page=1&pageSize=20"), 200)
                .at("/data/records/0/priority").asString(), "v1 排序不受 v2 影响");
        // 跨版本：v1 与 v2 同编号需求各自独立可查
        JsonNode v1Page = call(mvc, get("/api/versions/" + versionId + "/requirements?page=1&pageSize=2"), 200).at("/data");
        JsonNode v2Page = call(mvc, get("/api/versions/" + v2Id + "/requirements?page=1&pageSize=2"), 200).at("/data");
        assertEquals(4, v1Page.get("total").asInt());
        assertEquals(4, v2Page.get("total").asInt());
        assertNotEquals(v1Page.at("/records/0/requirementId").asString(), v2Page.at("/records/0/requirementId").asString());
        assertEquals("FR-001", v1Page.at("/records/0/code").asString());
        assertEquals("FR-001", v2Page.at("/records/0/code").asString());
        // 用 v1 的需求主键查 v2 应 404（不串版）
        call(mvc, get("/api/versions/" + v2Id + "/requirements/" + req2), 404);
        // 版本列表含 v1 v2 v3
        assertEquals(3, call(mvc, get("/api/runs/" + id + "/versions"), 200).at("/data").size());
        // 其它任务查询该版本 404
        call(mvc, get("/api/runs/999999/versions/" + versionId), 404);
    }

    private boolean containsIssue(JsonNode version, String type) {
        for (JsonNode i : version.at("/issues")) if (type.equals(i.get("issueType").asString())) return true;
        return false;
    }

    @Test
    void errorPaths() throws Exception {
        MockMvc mvc = mvc();
        Long id = prepareRun(mvc);
        long c = chunkId;
        // 模型给出的需求缺少角色 → 502，不建版本
        w04Reply.set("{\"requirements\":[{\"kind\":\"FUNCTIONAL\",\"description\":\"缺角色\"}],\"issues\":[]}");
        post(mvc, "/api/runs/" + id + "/version-steps/W04", "{\"versionId\":\"\"}", 502);
        assertEquals(0, call(mvc, get("/api/runs/" + id + "/versions"), 200).at("/data").size());
        // 没有抽取到需求 → 502
        w04Reply.set("{\"requirements\":[],\"issues\":[]}");
        post(mvc, "/api/runs/" + id + "/version-steps/W04", "{\"versionId\":\"\"}", 502);
        // 模型返回非法 JSON → 502
        w04Reply.set("不是 JSON");
        post(mvc, "/api/runs/" + id + "/version-steps/W04", "{\"versionId\":\"\"}", 502);

        // 缺来源的需求可作为草稿保存并人工补充，但批准前不会被拦截（来源由后续 W07 检查）
        w04Reply.set("{\"requirements\":[{\"kind\":\"FUNCTIONAL\",\"actor\":\"运营\",\"description\":\"需求A\","
                + "\"acceptance\":\"A可验收\",\"sources\":[{\"chunkIds\":[999999],\"quote\":\"不存在\"}]}],\"issues\":[]}");
        JsonNode draft = post(mvc, "/api/runs/" + id + "/version-steps/W04", "{}", 200);
        assertEquals(0, draft.at("/requirements/0/sources").size(), "不存在的片段编号不入来源");
        String versionId = draft.get("versionId").asString();

        // W05/W06 未传版本时沿用任务唯一草稿（与工作台单步一致，不报错）；指定不存在的版本 → 404；版本属于其它任务 → 404
        JsonNode reused = post(mvc, "/api/runs/" + id + "/version-steps/W05", "{}", 200);
        assertEquals(versionId, reused.get("versionId").asString(), "未传版本时沿用唯一草稿");
        post(mvc, "/api/runs/" + id + "/version-steps/W05", "{\"versionId\":\"999999\"}", 404);
        post(mvc, "/api/runs/999999/version-steps/W05", "{\"versionId\":\"" + versionId + "\"}", 404);
        // 审核参数
        post(mvc, "/api/versions/" + versionId + "/review", "{\"decision\":\"APPROVE\"}", 400);
        post(mvc, "/api/versions/" + versionId + "/review", "{\"decision\":\"NO\",\"reviewer\":\"x\"}", 400);
        post(mvc, "/api/versions/" + versionId + "/review", "{\"decision\":\"APPROVE\",\"reviewer\":\"  \"}", 400);
        // 不存在的版本
        call(mvc, get("/api/versions/123456/requirements"), 404);
        call(mvc, get("/api/versions/123456/summary"), 404);
        // 需求详情必须属于该版本
        long reqId = draft.at("/requirements/0/requirementId").asLong();
        call(mvc, get("/api/versions/" + versionId + "/requirements/" + reqId), 200);
        call(mvc, get("/api/versions/999999/requirements/" + reqId), 404);
        // 页码非法
        call(mvc, get("/api/versions/" + versionId + "/requirements?page=0"), 400);
        call(mvc, get("/api/versions/" + versionId + "/requirements?pageSize=0"), 400);
        call(mvc, get("/api/versions/" + versionId + "/requirements?reviewState=BAD"), 400);
        // 未批准版本不允许对外取批准版（E 的文档、验证调用会得到 409）
        var ex = assertThrows(ResponseStatusException.class,
                () -> requirementService.getApprovedVersion(Long.valueOf(versionId)));
        assertEquals(409, ex.getStatusCode().value());
        // 不存在的版本编号
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> requirementService.getApprovedVersion(999999L)).getStatusCode().value());
        // 手工补充需求缺少必填 → 400
        post(mvc, "/api/versions/" + versionId + "/requirements", "{\"fields\":{\"description\":\"x\"},\"reviewer\":\"r\"}", 400);
        // 丢弃草稿
        call(mvc, MockMvcRequestBuilders.delete("/api/runs/" + id + "/versions/" + versionId), 200);
        call(mvc, get("/api/versions/" + versionId + "/requirements"), 404);
        // 被丢弃后再次 W04 新建版本（仅存在于已删除记录上的编号可复用，不留下悬空版本）
        w04Reply.set("{\"requirements\":[{\"kind\":\"FUNCTIONAL\",\"actor\":\"运营\",\"description\":\"需求B\","
                + "\"acceptance\":\"B可验收\",\"sources\":[{\"chunkIds\":[" + c + "],\"quote\":\"颜色图\"}]}],\"issues\":[]}");
        JsonNode fresh = post(mvc, "/api/runs/" + id + "/version-steps/W04", "{}", 200);
        assertEquals("v1", fresh.get("versionNo").asString());
        assertNotEquals(versionId, fresh.get("versionId").asString());
    }

    @Test
    void stepAdapterThroughWorkflow() throws Exception {
        // 通过 A 的 WorkflowService 单步/连续执行 W04→W06，验证 RequirementSteps 实现衔接与暂停点
        MockMvc mvc = mvc();
        Long id = prepareRun(mvc);
        w04Reply.set(extractionJson(chunkId));
        JsonNode paused = post(mvc, "/api/runs/" + id + "/execute", "{\"question\":\"颜色图\"}", 200);
        // 连续运行：W04 完成 → W05 分析，仍有 OPEN 问题 → 停在 W05 等待人工处理
        assertEquals("W05", paused.get("currentStep").asString(), "连续运行应推进 W04 并停在 W05: " + paused);
        assertEquals("WAITING_CONFIRMATION", paused.get("state").asString());
        String versionId = paused.get("versionId").asString();
        assertNotNull(versionId);
        // 处理全部问题后继续：W05 重新执行（无新增）→ W06 排序 → W07 等待批准
        w05Reply.set("{\"issues\":[]}");
        JsonNode versionNow = call(mvc, get("/api/runs/" + id + "/versions/" + versionId), 200).at("/data");
        for (JsonNode i : versionNow.at("/issues")) {
            if ("OPEN".equals(i.get("state").asString()))
                post(mvc, "/api/issues/" + i.get("issueId").asString() + "/reply", "{\"reply\":\"已确认\",\"state\":\"RESOLVE\"}", 200);
        }
        JsonNode w05 = post(mvc, "/api/runs/" + id + "/steps/W05", "{\"versionId\":\"" + versionId + "\"}", 200);
        assertEquals("W06", w05.get("currentStep").asString(), "全部问题处理后 W05 通过");
        w06Reply.set(planJson());
        JsonNode w06 = post(mvc, "/api/runs/" + id + "/steps/W06", "{\"versionId\":\"" + versionId + "\"}", 200);
        // W06 通过后 A 把 currentStep 指向 W07 并置 READY（等待用户点击 W07 或继续运行）
        assertEquals("W07", w06.get("currentStep").asString());
        assertEquals("READY", w06.get("state").asString());
        // 继续运行进入 W07：版本未批准，A 调用 RequirementService.getApprovedVersion 得到 409 并暂停等待批准
        JsonNode w07 = post(mvc, "/api/runs/" + id + "/execute", "{\"versionId\":\"" + versionId + "\"}", 200);
        assertEquals("W07", w07.get("currentStep").asString());
        assertEquals("WAITING_CONFIRMATION", w07.get("state").asString());
        assertEquals("等待指定版本批准", w07.get("reason").asString());
        // 排序结果已写入该版本
        assertEquals("MUST", call(mvc, get("/api/versions/" + versionId + "/requirements?page=1&pageSize=20"), 200)
                .at("/data/records/0/priority").asString());
        // 批准后 W07 继续；文档生成由 E 提供，未接入时仍等待
        post(mvc, "/api/versions/" + versionId + "/review", "{\"decision\":\"APPROVE\",\"reviewer\":\"审核员\"}", 200);
        JsonNode resumed = post(mvc, "/api/runs/" + id + "/execute", "{\"versionId\":\"" + versionId + "\"}", 200);
        assertEquals("W07", resumed.get("currentStep").asString());
        assertEquals("WAITING_CONFIRMATION", resumed.get("state").asString());
        assertNotEquals("等待指定版本批准", resumed.get("reason").asString(), "批准后应进入文档发布阶段");
    }

    @Test
    void pagingAndVersionEndpoint() throws Exception {
        MockMvc mvc = mvc();
        Long id = prepareRun(mvc);
        w04Reply.set(extractionJson(chunkId));
        JsonNode draft = post(mvc, "/api/runs/" + id + "/version-steps/W04", "{}", 200);
        String versionId = draft.get("versionId").asString();
        JsonNode page1 = call(mvc, get("/api/versions/" + versionId + "/requirements?page=1&pageSize=2"), 200).at("/data");
        assertEquals(3, page1.get("total").asInt());
        assertEquals(2, page1.at("/records").size());
        assertEquals(1, page1.get("page").asInt());
        assertEquals(2, page1.get("pageSize").asInt());
        JsonNode page2 = call(mvc, get("/api/versions/" + versionId + "/requirements?page=2&pageSize=2"), 200).at("/data");
        assertEquals(1, page2.at("/records").size());
        assertEquals("FR-003", page2.at("/records/0/code").asString());
        // 默认分页 1/20
        JsonNode defaults = call(mvc, get("/api/versions/" + versionId + "/requirements"), 200).at("/data");
        assertEquals(1, defaults.get("page").asInt());
        assertEquals(20, defaults.get("pageSize").asInt());
        // 版本快照接口包含 requirements/relations/issues/reviews
        JsonNode view = call(mvc, get("/api/runs/" + id + "/versions/" + versionId), 200).at("/data");
        assertEquals(3, view.at("/requirements").size());
        assertEquals(1, view.at("/relations").size());
        assertEquals(6, view.at("/issues").size(), "W04 抽取的问题（6 条解析问题，非法类型被忽略）");
        assertEquals(0, view.at("/reviews").size());
        // 非本任务 404
        call(mvc, get("/api/runs/999999/versions/" + versionId), 404);
    }
}
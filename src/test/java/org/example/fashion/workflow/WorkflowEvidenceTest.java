package org.example.fashion.workflow;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import org.example.fashion.material.*;
import org.example.fashion.material.dto.TextMaterial;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties={"fashion.ai.text-model=test-chat","fashion.ai.embedding-model=test-vector"})
class WorkflowEvidenceTest {
    static HttpServer server;
    static String chat;
    static String reply;
    static String verdict;

    @DynamicPropertySource
    static void model(DynamicPropertyRegistry properties) throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/", exchange -> {
            String request = new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8);
            String response = "{\"data\":[{\"embedding\":[1,0]}]}";
            if (exchange.getRequestURI().getPath().contains("chat")) {
                boolean audit = request.contains("独立核查");
                if (!audit) chat = request;
                response = "{\"choices\":[{\"message\":{\"content\":\""+(audit ? verdict : reply)+"\"}}]}";
            }
            byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200,bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        properties.add("fashion.ai.base-url",() -> "http://127.0.0.1:"+server.getAddress().getPort());
    }

    @AfterAll
    static void stop() { server.stop(0); }

    @Test
    void pauseSupplementResumeAndExport(@Autowired WorkflowService flow, @Autowired JdbcTemplate db,
            @Autowired MaterialRegistrationService registry, @Autowired KnowledgeService knowledge,
            @Autowired WebApplicationContext context) throws Exception {
        String sql = Files.readString(Path.of("sql/init.sql"));
        for (String name : List.of("knowledge_chunk","ai_call_log")) {
            int start = sql.indexOf("CREATE TABLE IF NOT EXISTS "+(char)96+name+(char)96);
            db.execute(sql.substring(start,sql.indexOf(" ENGINE",start)).replace("uk_business","uk_chunk").replace(" JSON "," TEXT ").replace("MEDIUMTEXT","TEXT"));
        }
        Long run = flow.create().getId();
        var question = new WorkflowService.StepInput(null,"颜色图规则？ token=private123 13812345678",null);
        var paused = flow.execute(run,"W03",question);
        assertEquals("WAITING_CONFIRMATION",paused.state());
        assertEquals("W03",paused.currentStep());
        var item = registry.register(run,new TextMaterial("R","v1","规则","颜色图","访谈",LocalDate.now(),
                "课程","负责人",null,"颜色图不能重复。颜色图不能重复。联系 a@example.com"));
        var input = new WorkflowService.StepInput(List.of(Long.valueOf(item.materialId())),null,null);
        flow.execute(run,"W01",input);
        flow.execute(run,"W02",input);
        var hits = knowledge.search(run,"颜色图",5);
        assertEquals(2,hits.size());
        var chunk = hits.getFirst().chunkId();
        reply = "允许重复 ["+chunk+"]";
        verdict = "FAIL";
        var rejected = flow.execute(run,null,question);
        assertEquals("WAITING_CONFIRMATION",rejected.state());
        assertEquals("W03",rejected.currentStep());
        assertTrue(((EvidenceAnswer.Answer)rejected.result()).citations().isEmpty());
        verdict = "PASS";
        reply = "不能重复 ["+chunk+"] 密码=hidden456";
        var resumed = flow.execute(run,null,question);
        assertEquals("W04",resumed.currentStep());
        assertTrue(chat.contains("颜色图不能重复"));
        assertFalse(chat.contains("private123"));
        var mvc = MockMvcBuilders.webAppContextSetup(context).build();
        var response = mvc.perform(get("/api/runs/"+run+"/calls/export")).andExpect(status().isOk()).andReturn();
        String output = response.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(output.contains("缺证") && output.contains("引用有效") && output.contains("test-chat"),output);
        assertFalse(output.contains("hidden456") || output.contains("private123") || output.contains("13812345678") || output.contains("a@example.com"));
        var lines = output.lines().toList();
        assertTrue(lines.size() >= 6);
        var mapper = context.getBean(tools.jackson.databind.ObjectMapper.class);
        for (String line : lines) assertEquals(run.toString(),mapper.readTree(line).get("runId").asString());
        knowledge.withdraw(run,Long.valueOf(item.materialId()));
        assertTrue(knowledge.search(run,"颜色图",5).isEmpty());
        assertEquals(chunk,knowledge.locate(chunk).chunkId());
    }
}

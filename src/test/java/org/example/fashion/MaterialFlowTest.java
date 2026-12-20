package org.example.fashion;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.ObjectMapper;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
class MaterialFlowTest {
    @Test
    void registerAndReadText(@Autowired WebApplicationContext context, @Autowired ObjectMapper json) throws Exception {
        var mvc = MockMvcBuilders.webAppContextSetup(context).build();
        var created = mvc.perform(post("/api/runs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.runId").isString()).andReturn();
        var run = "/api/runs/" + json.readTree(created.getResponse().getContentAsByteArray()).at("/data/runId").asString();
        mvc.perform(get(run)).andExpect(jsonPath("$.data.currentStep").value("W01"));
        String path = run + "/materials";
        String input = """
                {"code":"E07","revision":"v1","sourceType":"RULE","title":"颜色图",
                 "sourceRef":"作业2","sourceDate":"2026-12-20","accessScope":"课程",
                 "ownerName":"审核员","rawText":"颜色图不得与主图重复"}
                """;
        var saved = mvc.perform(post(path).contentType("application/json").content(input))
                .andExpect(status().isOk()).andReturn();
        String id = json.readTree(saved.getResponse().getContentAsByteArray()).at("/data/materialId").asString();
        mvc.perform(get(path)).andExpect(jsonPath("$.data.total").value(1));
        mvc.perform(get(path + "/" + id)).andExpect(jsonPath("$.data.rawText").value("颜色图不得与主图重复"));
        mvc.perform(get("/api/runs/999/materials/" + id)).andExpect(status().isNotFound());
        mvc.perform(post(path).contentType("application/json").content(input)).andExpect(status().isConflict());
    }
}

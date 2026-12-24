package org.example.fashion.document;

import java.util.List;
import org.example.fashion.ai.AiService;
import org.example.fashion.ai.dto.ModelResult;
import org.example.fashion.material.MaterialService;
import org.example.fashion.material.dto.Evidence;
import org.example.fashion.verification.EvaluationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
@SpringBootTest
@Sql("/document/verification-schema.sql")
class EvaluationFlowTest {
    @MockitoBean AiService ai;
    @MockitoBean org.example.fashion.material.KnowledgeService materials;
    @Autowired EvaluationService evaluation;
    @Autowired org.springframework.test.web.servlet.MockMvc mvc;
    @Autowired tools.jackson.databind.ObjectMapper json;

    @Test
    void sameSamplePairHasRawResponsesAndRecomputableMetricsWithoutLeakingReference() {
        var sample = evaluation.create(71L, new EvaluationService.SampleInput(
                "Q-1", "颜色图如何选择", "PRIVATE REFERENCE", "清晰"));
        var evidence = new Evidence(1L, 1L, "C04", "v1", "C04-04", "颜色图排除主图", 1.0);
        when(materials.search(71L, "颜色图如何选择", 6)).thenReturn(List.of(evidence));
        when(ai.generate(eq(71L), eq("evaluation-DIRECT"), anyString(), eq(List.of())))
                .thenReturn(new ModelResult(91L, "直接回答"));
        when(ai.generate(eq(71L), eq("evaluation-RAG"), anyString(), eq(List.of(evidence))))
                .thenReturn(new ModelResult(92L, "有证据的回答"));
        var direct = evaluation.execute(sample.getId(), "DIRECT", 1);
        assertEquals(0, evaluation.metrics(71L, 1).getFirst().pairedSamples());
        var rag = evaluation.execute(sample.getId(), "RAG", 1);
        assertTrue(rag.getQualityJson().contains("有证据的回答"));
        assertTrue(rag.getQualityJson().contains("C04-04"));
        verify(ai, times(2)).generate(eq(71L), anyString(),
                argThat(prompt -> !prompt.contains("PRIVATE REFERENCE")), anyList());
        evaluation.review(rag.getId(), new EvaluationService.Review(
                2, 3, 1, 2, "reviewer", "可定位", "一处漏项", "证据不全", "补证", "小样本"));
        var metrics = evaluation.metrics(71L, 1);
        assertEquals(1, metrics.getFirst().pairedSamples());
        assertNull(metrics.getFirst().evidenceSupportRate());
        assertEquals(2.0 / 3, metrics.get(1).evidenceSupportRate(), 0.00001);
        assertEquals(0.5, metrics.get(1).accuracy(), 0.00001);
        assertThrows(ResponseStatusException.class, () -> evaluation.execute(sample.getId(), "DIRECT", 1));
        assertEquals(91L, direct.getCallId());
    }
    @Test
    void missingEvidenceOrFailedCallNeverCreatesSuccessResults() {
        var sample = evaluation.create(72L, new EvaluationService.SampleInput(
                "Q-NEED", "未见问题", "仅供评估", null));
        when(materials.search(72L, "未见问题", 6)).thenReturn(List.of());
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> evaluation.execute(sample.getId(), "RAG", 1)).getStatusCode().value());
        verifyNoInteractions(ai);
        assertTrue(evaluation.list(72L).getFirst().results().isEmpty());
        when(ai.generate(eq(72L), eq("evaluation-DIRECT"), anyString(), eq(List.of())))
                .thenThrow(new ResponseStatusException(org.springframework.http.HttpStatus.BAD_GATEWAY, "模型失败"));
        assertThrows(ResponseStatusException.class, () -> evaluation.execute(sample.getId(), "DIRECT", 1));
        assertTrue(evaluation.list(72L).getFirst().results().isEmpty());
        assertEquals(0, evaluation.metrics(72L, 1).getFirst().pairedSamples());
    }

    @Test
    void httpRoundTripKeepsIdentifiersAsStringsAndExposesMetricInputRecords() throws Exception {
        var sample = evaluation.create(74L, new EvaluationService.SampleInput(
                "HTTP-74", "颜色图规则", "人工答案", null));
        var evidence = new Evidence(9223372036854775806L, 1L, "C04", "v1", "C04-04", "排除主图", 1.0);
        when(materials.search(74L, "颜色图规则", 6)).thenReturn(List.of(evidence));
        when(ai.generate(eq(74L), anyString(), anyString(), anyList())).thenReturn(new ModelResult(94L, "排除主图"));
        for (String strategy : List.of("DIRECT", "RAG")) {
            mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                    .post("/api/evaluation/samples/" + sample.getId() + "/execute")
                    .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsString(java.util.Map.of("strategy", strategy, "roundNo", 1))))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.callId").value("94"));
        }
        var metricResponse = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .get("/api/runs/74/evaluation/metrics").param("roundNo", "1"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andReturn().getResponse().getContentAsString();
        var metric = json.readTree(metricResponse).get("data").get(0);
        assertTrue(metric.get("includedResultIds").get(0).isString());
        var saved = evaluation.list(74L).getFirst().results().stream()
                .filter(r -> "RAG".equals(r.getStrategy())).findFirst().orElseThrow();
        var data = json.readTree(saved.getQualityJson());
        if (data.isString()) data = json.readTree(data.asString());
        assertEquals("9223372036854775806", data.get("evidence").get(0).get("chunkId").asString());
    }

}

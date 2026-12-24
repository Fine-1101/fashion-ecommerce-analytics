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

@SpringBootTest
@Sql("/document/verification-schema.sql")
class EvaluationFlowTest {
    @MockitoBean AiService ai;
    @MockitoBean org.example.fashion.material.KnowledgeService materials;
    @Autowired EvaluationService evaluation;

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
}

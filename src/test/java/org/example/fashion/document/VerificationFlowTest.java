package org.example.fashion.document;

import java.util.List;
import org.example.fashion.requirement.RequirementService;
import org.example.fashion.requirement.dto.*;
import org.example.fashion.verification.*;
import org.example.fashion.verification.dto.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
@SpringBootTest(properties = "fashion.document.output-dir=target/test-reports")
@Sql({"/document/report-schema.sql", "/document/verification-schema.sql"})
class VerificationFlowTest {
    @MockitoBean RequirementService requirements;
    @Autowired VerificationServiceImpl verification;
    @Autowired TraceService trace;
    @Autowired org.example.fashion.verification.FeedbackService feedback;
    @Autowired org.example.fashion.document.DocumentService documents;
    @Autowired DocumentController controller;
    @Autowired org.springframework.test.web.servlet.MockMvc mvc;

    private VersionView version(long id) {
        var item = new RequirementView(id + 100, id, "FR-01", "FUNCTIONAL", "运营", "保留原行",
                null, null, null, null, null, null, null, null, null, "原行不丢失",
                "CONFIRMED", List.of(new SourceView(id + 200, "原文-" + id, "C02-01")));
        return new VersionView(id, 1L, "v" + id, null, "APPROVED", null, "reviewer", null,
                List.of(item), List.of(), List.of(), List.of());
    }

    @Test
    void tracesFromTestToOriginalWithinVersionAndKeepsExecutions() throws Exception {
        when(requirements.getApprovedVersion(31L)).thenReturn(version(31));
        when(requirements.getApprovedVersion(32L)).thenReturn(version(32));
        var test = verification.createCase(31L, new VerificationServiceImpl.CaseInput(
                "TC-31", null, "30 rows", "import", "30 rows retained",
                List.of(new AcceptanceMapping(131L, "AC-1", "原行不丢失"))));
        assertFalse(verification.status(31L).complete());
        verification.record(31L, test.caseId(), new VerificationServiceImpl.ResultInput(
                "角色评审", "30 rows retained", "PASS", "review/31"));
        assertFalse(verification.status(31L).complete());
        verification.record(31L, test.caseId(), new VerificationServiceImpl.ResultInput(
                "原型测试", "30 rows retained", "PASS", "prototype/31"));
        assertTrue(verification.status(31L).complete());
        var rows = trace.find(31L, null, test.caseId(), null);
        assertEquals("原文-31", rows.getFirst().sources().getFirst().quoteText());
        assertEquals(2, rows.getFirst().tests().getFirst().results().size());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .get("/api/versions/31/trace").param("caseId", test.caseId().toString()))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data[0].requirementId").value("131"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data[0].sources[0].quoteText").value("原文-31"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .get("/api/versions/31/trace"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.code").value(400));
        assertTrue(trace.find(32L, null, test.caseId(), null).isEmpty());
        assertThrows(ResponseStatusException.class, () -> verification.record(32L, test.caseId(),
                new VerificationServiceImpl.ResultInput("原型测试", "pass", "PASS", "wrong/version")));
        assertThrows(ResponseStatusException.class, () -> trace.find(31L, 131L, test.caseId(), null));
        verification.record(31L, test.caseId(), new VerificationServiceImpl.ResultInput(
                "原型测试", "第22行缺失", "FAIL", "prototype/31-failed"));
        assertFalse(verification.status(31L).complete());
        verification.record(31L, test.caseId(), new VerificationServiceImpl.ResultInput(
                "原型测试", "复测30行", "PASS", "prototype/31-retest"));
        assertTrue(verification.status(31L).complete());
        assertEquals(4, verification.getResults(31L).size());
    }
    @Test
    void feedbackRequiresApprovedChildAndRegeneratesAllSevenFiles() throws Exception {
        var old = version(51);
        var base = version(52);
        var newer = new VersionView(52L, 1L, "v52", 51L, "APPROVED", null, "reviewer", null,
                base.requirements(), List.of(), List.of(), List.of());
        when(requirements.getApprovedVersion(51L)).thenReturn(old);
        when(requirements.getApprovedVersion(52L)).thenReturn(newer);
        var row = feedback.create(51L, new FeedbackService.Input(
                "观察到丢行", "第22行缺失", "可能错误去重", "保留所有行", List.of(151L)));
        assertThrows(ResponseStatusException.class,
                () -> feedback.regenerate(row.getId(), List.of("PRD")));
        feedback.decide(row.getId(), new FeedbackService.Decision("业务代表", true, 52L));
        var files = feedback.regenerate(row.getId(), List.of(
                "ANALYSIS_REPORT", "PRD", "SRS", "REQUIREMENTS", "TEST_CASES", "TRACE_MATRIX", "CHANGE_LOG"));
        assertEquals(7, files.size());
        for (var file : files) {
            assertEquals(52L, file.versionId());
            assertTrue(controller.download(file.documentId()).getBody().contentLength() > 0);
            var preview = controller.preview(file.documentId());
            if (List.of("ANALYSIS_REPORT", "PRD", "SRS", "REQUIREMENTS", "TRACE_MATRIX").contains(file.docType())) {
                assertTrue(preview.contains("原文-52"));
                assertFalse(preview.contains("原文-51"));
            }
        }
        var impact = feedback.impact(row.getId());
        assertEquals("第22行缺失", impact.feedback().getFacts());
        assertFalse(impact.regression().complete());
        assertEquals("原文-51", impact.affected().getFirst().sources().getFirst().quoteText());
    }

    @Test
    void untestedConfirmedRequirementKeepsVerificationIncomplete() {
        var base = version(61);
        var first = base.requirements().getFirst();
        var second = new RequirementView(162L, 61L, "FR-02", "FUNCTIONAL", "运营", "缺图提示",
                null, null, null, null, null, null, null, null, null, "列出缺口",
                "CONFIRMED", first.sources());
        when(requirements.getApprovedVersion(61L)).thenReturn(new VersionView(61L, 1L, "v61", null,
                "APPROVED", null, "reviewer", null, List.of(first, second), List.of(), List.of(), List.of()));
        var test = verification.createCase(61L, new VerificationServiceImpl.CaseInput("TC-61", null,
                "样表", "执行", "完整", List.of(new AcceptanceMapping(161L, "AC-61", "完整"))));
        for (String method : List.of("角色评审", "原型测试")) {
            verification.record(61L, test.caseId(),
                    new VerificationServiceImpl.ResultInput(method, "完整", "PASS", "evidence/61"));
        }
        var status = verification.status(61L);
        assertFalse(status.complete());
        assertEquals(2, status.confirmedRequirements());
        assertEquals(1, status.tracedRequirements());
        assertEquals(0.5, status.traceCoverage());
        assertTrue(status.unresolved().contains("FR-02 缺测试映射"));
    }

    @Test
    void approvalCanPrecedeTheNewVersionAndKeepsTheOriginalReviewer() {
        when(requirements.getApprovedVersion(94L)).thenReturn(version(94));
        var base = version(95);
        var child = new VersionView(95L, 1L, "v95", 94L, "APPROVED", null, "B审核员", null,
                base.requirements(), List.of(), List.of(), List.of());
        when(requirements.getApprovedVersion(95L)).thenReturn(child);
        when(requirements.getApprovedVersion(96L)).thenReturn(version(96));
        var feedbackRow = feedback.create(94L, new FeedbackService.Input(
                "建议补充缺图提示", null, "可能有缺图未提示", "核对缺图提示", List.of(194L)));
        var approved = feedback.decide(feedbackRow.getId(), new FeedbackService.Decision("业务代表", true, null));
        assertEquals("APPROVED", approved.getState());
        assertNull(approved.getNewVersionId());
        assertFalse(verification.status(94L).complete());
        assertThrows(ResponseStatusException.class, () -> feedback.regenerate(feedbackRow.getId(), List.of("PRD")));
        assertThrows(ResponseStatusException.class, () -> feedback.associateVersion(feedbackRow.getId(), 96L));
        var linked = feedback.associateVersion(feedbackRow.getId(), 95L);
        assertEquals(95L, linked.getNewVersionId());
        assertEquals("业务代表", linked.getApprovedBy());
        assertEquals(approved.getApprovedAt(), linked.getApprovedAt());
        assertEquals(95L, feedback.associateVersion(feedbackRow.getId(), 95L).getNewVersionId());
        assertThrows(ResponseStatusException.class, () -> feedback.associateVersion(feedbackRow.getId(), 96L));
    }

}

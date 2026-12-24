package org.example.fashion.document;

import java.time.LocalDateTime;
import java.util.List;
import org.example.fashion.document.entity.DocumentRequirement;
import org.example.fashion.document.mapper.DocumentRequirementMapper;
import org.example.fashion.requirement.RequirementService;
import org.example.fashion.requirement.dto.RequirementView;
import org.example.fashion.requirement.dto.SourceView;
import org.example.fashion.requirement.dto.VersionView;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.web.server.ResponseStatusException;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest(properties = "fashion.document.output-dir=target/test-reports")
@Sql({"/document/report-schema.sql", "/document/verification-schema.sql"})
class AnalysisReportVersionTest {
    @MockitoBean RequirementService requirements;
    @Autowired DocumentService documents;
    @Autowired DocumentController controller;
    @Autowired DocumentRequirementMapper mappings;

    @Test
    void exportingAnOlderVersionKeepsItsVersionId() throws Exception {
        var newer = approvedVersion(13L, "v2", 12L);
        var older = approvedVersion(12L, "v1", null);
        when(requirements.getApprovedVersion(13L)).thenReturn(newer);
        when(requirements.getApprovedVersion(12L)).thenReturn(older);
        for (var version : List.of(newer, older)) {
            var export = documents.generate(version.versionId(), List.of("ANALYSIS_REPORT")).getFirst();
            assertEquals(version.versionId(), export.versionId());
            var preview = controller.preview(export.documentId());
            assertTrue(preview.contains("原文-" + version.versionNo()));
            assertFalse(preview.contains(version == newer ? "原文-v1" : "原文-v2"));
            var mapping = mappings.selectOne(Wrappers.<DocumentRequirement>lambdaQuery()
                    .eq(DocumentRequirement::getDocumentId, export.documentId()));
            assertEquals(version.requirements().getFirst().requirementId(), mapping.getRequirementId());
            assertTrue(preview.contains(mapping.getSectionRef()));
            assertTrue(controller.download(export.documentId()).getBody().contentLength() > 0);
            verify(requirements).getApprovedVersion(version.versionId());
        }
    }

    @Test
    void rejectsMismatchedSnapshot() {
        when(requirements.getApprovedVersion(12L)).thenReturn(approvedVersion(13L, "v2", 12L));
        var error = assertThrows(ResponseStatusException.class,
                () -> documents.generate(12L, List.of("ANALYSIS_REPORT")));
        assertEquals(409, error.getStatusCode().value());
    }

    private VersionView approvedVersion(Long id, String number, Long parentId) {
        var source = new SourceView(id + 200, "原文-" + number, "C02-01");
        var item = new RequirementView(id + 100, id, "FR-01", "FUNCTIONAL", "编辑", "保留原行",
                null, null, null, null, null, null, null, null, null, null, "CONFIRMED", List.of(source));
        return new VersionView(id, 1L, number, parentId, "APPROVED", "Scope " + number,
                "reviewer", LocalDateTime.of(2026, 12, 1, 9, 0),
                List.of(item), List.of(), List.of(), List.of());
    }
}

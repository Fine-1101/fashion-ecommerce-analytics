package org.example.fashion.document;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.example.fashion.document.entity.DocumentExport;
import org.example.fashion.document.entity.DocumentRequirement;
import org.example.fashion.document.mapper.DocumentExportMapper;
import org.example.fashion.document.mapper.DocumentRequirementMapper;
import org.example.fashion.requirement.RequirementService;
import org.example.fashion.requirement.dto.*;
import org.example.fashion.verification.VerificationServiceImpl;
import org.example.fashion.verification.dto.AcceptanceMapping;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.web.server.ResponseStatusException;
import static com.baomidou.mybatisplus.core.toolkit.Wrappers.lambdaQuery;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest(properties = "fashion.document.output-dir=target/test-reports")
@Sql({"/document/report-schema.sql", "/document/verification-schema.sql"})
class DocumentArtifactTest {
    @MockitoBean RequirementService requirements;
    @Autowired DocumentService documents;
    @Autowired DocumentController controller;
    @Autowired DocumentExportMapper exports;
    @Autowired DocumentRequirementMapper mappings;
    @Autowired VerificationServiceImpl verification;

    private RequirementView item(Long versionId, Long id, String code, String state, String description) {
        String kind = code.startsWith("NFR") ? "NON_FUNCTIONAL" : "FUNCTIONAL";
        return new RequirementView(id, versionId, code, kind, "运营", description, "按原行交付",
                "上新", null, "只使用原始事实",
                Map.of("input", "30行", "output", "30份文案", "mainFlow", List.of("读取", "审核", "填报"),
                        "pages", List.of("逐行对照"), "buttons", List.of("审核", "授权"),
                        "exceptions", List.of("缺资料时暂停")),
                Map.of("attribute", "准确性"), null, "MUST", "客户确认", "原行不丢失", state,
                List.of(new SourceView(901L, "证据 <script>alert(1)</script>", "C02-01")));
    }

    private VersionView snapshot(Long id, List<RequirementView> items) {
        var review = new ReviewView(1L, id, null, "审核员", "APPROVE", "确认范围", "保留原行",
                LocalDateTime.of(2026, 12, 20, 9, 0));
        return new VersionView(id, 1L, "v" + id, null, "APPROVED", "文案与图片上新",
                "审核员", review.createdAt(), items, List.of(), List.of(), List.of(review));
    }

    @Test
    void mainTemplatesAreDistinctAndEverySavedLocationExistsInTheActualFile() throws Exception {
        var functional = item(81L, 8101L, "FR-01", "CONFIRMED", "保留原行");
        var quality = item(81L, 8102L, "NFR-01", "CONFIRMED", "事实准确");
        var pending = item(81L, 8103L, "FR-02", "PENDING", "待确认的新功能");
        var version = snapshot(81L, List.of(functional, quality, pending));
        when(requirements.getApprovedVersion(81L)).thenReturn(version);
        verification.createCase(81L, new VerificationServiceImpl.CaseInput(
                "TC-81", "已加载样表", "30行", "读取后比对", "30行不丢失",
                List.of(new AcceptanceMapping(8101L, "AC-1", "保留原行"))));
        var generated = documents.generate(81L, DocumentServiceImpl.TYPES);
        assertEquals(7, generated.size());
        for (var file : generated) {
            var saved = exports.selectById(file.documentId());
            var locations = mappings.selectList(lambdaQuery(DocumentRequirement.class)
                    .eq(DocumentRequirement::getDocumentId, file.documentId()));
            String html = controller.preview(file.documentId());
            assertFalse(html.contains("<script>alert(1)</script>"));
            try (var input = Files.newInputStream(Path.of(saved.getFilePath()))) {
                if (DocumentServiceImpl.mainDocument(file.docType())) {
                    try (var word = new XWPFDocument(input)) {
                        String text = String.join("\n", word.getParagraphs().stream().map(p -> p.getText()).toList());
                        assertTrue(text.indexOf("待确认的新功能") > text.indexOf("待确认与退回事项"));
                        for (var link : locations) {
                            assertTrue(word.getParagraphs().stream().anyMatch(p ->
                                    link.getSectionRef().equals(p.getText()) && p.getStyle().startsWith("Heading")));
                        }
                        if ("PRD".equals(file.docType())) {
                            assertTrue(text.contains("用户故事与业务交互"));
                            assertFalse(text.contains("功能需求规格"));
                        }
                        if ("SRS".equals(file.docType())) {
                            assertTrue(text.contains("非功能需求与测量方法"));
                            assertFalse(text.contains("用户故事与业务交互"));
                        }
                    }
                } else {
                    try (var workbook = new XSSFWorkbook(input)) {
                        for (var link : locations) {
                            String[] ref = link.getSectionRef().split("!A");
                            var row = workbook.getSheet(ref[0]).getRow(Integer.parseInt(ref[1]) - 1);
                            assertNotNull(row);
                            assertEquals(link.getSectionRef(), row.getCell(0).getStringCellValue());
                        }
                        assertNotNull(workbook.getSheet("生成约束与工具说明"));
                        if ("TEST_CASES".equals(file.docType())) {
                            assertEquals(List.of(8101L), locations.stream().map(DocumentRequirement::getRequirementId).toList());
                        }
                    }
                }
            }
        }
        var audit = DocumentChecks.inspect(version, verification.getCases(81L));
        assertEquals(2, audit.confirmed());
        assertTrue(audit.findings().stream().anyMatch(f -> f.contains("qualityJson.threshold")));
        assertEquals(0.5, audit.traceCoverage());
    }

    @Test
    void failedBatchRollsBackRowsMappingsAndPhysicalFiles() throws Exception {
        var large = item(86L, 8601L, "FR-86", "CONFIRMED", "x".repeat(33000));
        when(requirements.getApprovedVersion(86L)).thenReturn(snapshot(86L, List.of(large)));
        var failure = assertThrows(ResponseStatusException.class, () ->
                documents.generate(86L, List.of("ANALYSIS_REPORT", "REQUIREMENTS")));
        assertEquals(400, failure.getStatusCode().value());
        assertEquals(0, exports.selectCount(lambdaQuery(DocumentExport.class).eq(DocumentExport::getVersionId, 86L)));
        try (var paths = Files.list(Path.of("target/test-reports"))) {
            assertEquals(0, paths.filter(path -> path.getFileName().toString().contains("-86-")).count());
        }
    }

    @Test
    void matrixRequiresMainDocumentsAndDraftCannotExport() {
        when(requirements.getApprovedVersion(85L)).thenReturn(snapshot(85L,
                List.of(item(85L, 8501L, "FR-85", "CONFIRMED", "原行交付"))));
        var missing = assertThrows(ResponseStatusException.class,
                () -> documents.generate(85L, List.of("TRACE_MATRIX")));
        assertEquals(409, missing.getStatusCode().value());
        var original = snapshot(87L, List.of());
        var draft = new VersionView(87L, 1L, "v87", null, "DRAFT", null, null, null,
                original.requirements(), List.of(), List.of(), List.of());
        when(requirements.getApprovedVersion(87L)).thenReturn(draft);
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> documents.generate(87L, List.of("PRD"))).getStatusCode().value());
    }
}

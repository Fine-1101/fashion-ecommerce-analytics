package org.example.fashion.document;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.example.fashion.document.dto.ExportView;
import org.example.fashion.document.entity.DocumentExport;
import org.example.fashion.document.entity.DocumentRequirement;
import org.example.fashion.document.mapper.DocumentExportMapper;
import org.example.fashion.document.mapper.DocumentRequirementMapper;
import org.example.fashion.requirement.dto.VersionView;
import org.example.fashion.verification.VerificationService;
import org.example.fashion.verification.dto.CaseView;
import org.example.fashion.verification.dto.ResultView;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;
import static com.baomidou.mybatisplus.core.toolkit.Wrappers.lambdaQuery;

@Service
public class DocumentServiceImpl implements DocumentService {
    static final String REPORT = "ANALYSIS_REPORT";
    static final List<String> TYPES = List.of(REPORT, "PRD", "SRS", "REQUIREMENTS",
            "TEST_CASES", "TRACE_MATRIX", "CHANGE_LOG");
    private final ApprovedSnapshots snapshots;
    private final DocumentExportMapper exports;
    private final DocumentRequirementMapper mappings;
    private final Path directory;
    private final VerificationService verification;
    private final DocumentQueryService query;

    public DocumentServiceImpl(ApprovedSnapshots snapshots,
            DocumentExportMapper exports, DocumentRequirementMapper mappings,
            VerificationService verification, DocumentQueryService query,
            @Value("${fashion.document.output-dir:./data/documents}") String directory) {
        this.verification = verification;
        this.query = query;
        this.snapshots = snapshots;
        this.exports = exports;
        this.mappings = mappings;
        this.directory = Path.of(directory).toAbsolutePath().normalize();
    }

    @Override
    @Transactional
    public List<ExportView> generate(Long versionId, List<String> types) {
        if (types == null || types.isEmpty() || types.stream().anyMatch(t -> t == null || !TYPES.contains(t))
                || types.stream().distinct().count() != types.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请选择有效且不重复的文档类型");
        }
        var version = snapshots.get(versionId);
        var cases = verification.getCases(versionId);
        var results = verification.getResults(versionId);
        validateTests(version, cases, results);
        var outputs = new ArrayList<ExportView>();
        for (String type : TYPES.stream().filter(types::contains).toList()) {
            if ("TRACE_MATRIX".equals(type)) requireMainDocuments(version);
            Path file = createFile(versionId, type);
            Map<Long, List<String>> locations;
            try (var output = Files.newOutputStream(file)) {
                locations = mainDocument(type)
                        ? SpecificationDocument.write(version, type, cases, output)
                        : WorkbookExport.write(version, type, cases, results, query, output);
            } catch (IOException ex) {
                throw new IllegalStateException("无法保存成果文件", ex);
            }
            var export = new DocumentExport();
            export.setVersionId(versionId);
            export.setDocType(type);
            export.setFilePath(file.toString());
            exports.insert(export);
            for (var entry : locations.entrySet()) {
                for (String section : entry.getValue().stream().distinct().toList()) {
                    var link = new DocumentRequirement();
                    link.setDocumentId(export.getId());
                    link.setRequirementId(entry.getKey());
                    link.setSectionRef(section);
                    mappings.insert(link);
                }
            }
            String url = "/api/documents/" + export.getId();
            outputs.add(new ExportView(export.getId(), versionId, type, url + "/preview", url + "/download"));
        }
        return outputs;
    }

    private void validateTests(VersionView version, List<CaseView> cases, List<ResultView> results) {
        var requirementIds = version.requirements().stream().map(r -> r.requirementId()).toList();
        var caseIds = cases.stream().map(CaseView::caseId).toList();
        if (cases.stream().anyMatch(c -> !version.versionId().equals(c.versionId())
                || c.mappings().stream().anyMatch(m -> !requirementIds.contains(m.requirementId())))
                || results.stream().anyMatch(r -> !caseIds.contains(r.caseId()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "测试或执行结果不属于指定版本");
        }
    }

    private void requireMainDocuments(VersionView version) {
        Long versionId = version.versionId();
        var types = exports.selectList(lambdaQuery(DocumentExport.class)
                .eq(DocumentExport::getVersionId, versionId)).stream()
                .filter(row -> mainDocument(row.getDocType()) && Files.isRegularFile(Path.of(row.getFilePath())))
                .map(DocumentExport::getDocType).distinct().toList();
        if (!types.containsAll(List.of(REPORT, "PRD", "SRS"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "请先生成同版本三份主文档，再导出追踪矩阵");
        }
        for (var item : version.requirements()) {
            var mapped = query.locate(versionId, item.requirementId()).stream()
                    .map(section -> section.docType()).toList();
            if (!mapped.containsAll(List.of(REPORT, "PRD", "SRS"))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "主文档缺章节映射，请重新生成后导出");
            }
        }
    }

    private Path createFile(Long versionId, String type) {
        try {
            Files.createDirectories(directory);
            Path file = Files.createTempFile(directory, type.toLowerCase() + "-" + versionId + "-",
                    mainDocument(type) ? ".docx" : ".xlsx");
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status != STATUS_COMMITTED) {
                        try {
                            Files.deleteIfExists(file);
                        } catch (IOException ex) {
                            org.slf4j.LoggerFactory.getLogger(DocumentServiceImpl.class)
                                    .warn("清理未提交成果失败 {}", file, ex);
                        }
                    }
                }
            });
            return file;
        } catch (IOException ex) {
            throw new IllegalStateException("无法创建成果文件", ex);
        }
    }

    static boolean mainDocument(String type) {
        return List.of(REPORT, "PRD", "SRS").contains(type);
    }
}

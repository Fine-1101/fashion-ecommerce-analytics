package org.example.fashion.document;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.example.fashion.document.dto.ExportView;
import org.example.fashion.document.entity.DocumentExport;
import org.example.fashion.document.entity.DocumentRequirement;
import org.example.fashion.document.mapper.DocumentExportMapper;
import org.example.fashion.document.mapper.DocumentRequirementMapper;
import org.example.fashion.requirement.RequirementService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

@Service
public class DocumentServiceImpl implements DocumentService {
    static final String REPORT = "ANALYSIS_REPORT";
    static final List<String> TYPES = List.of(REPORT, "PRD", "SRS", "REQUIREMENTS",
            "TEST_CASES", "TRACE_MATRIX", "CHANGE_LOG");
    private final ObjectProvider<RequirementService> requirements;
    private final DocumentExportMapper exports;
    private final DocumentRequirementMapper mappings;
    private final Path directory;
    private final org.example.fashion.verification.VerificationService verification;
    private final DocumentQueryService query;

    public DocumentServiceImpl(ObjectProvider<RequirementService> requirements,
            DocumentExportMapper exports, DocumentRequirementMapper mappings,
            org.example.fashion.verification.VerificationService verification, DocumentQueryService query,
            @Value("${fashion.document.output-dir:./data/documents}") String directory) {
        this.verification = verification;
        this.query = query;
        this.requirements = requirements;
        this.exports = exports;
        this.mappings = mappings;
        this.directory = Path.of(directory).toAbsolutePath().normalize();
    }

    @Override
    @Transactional
    public List<ExportView> generate(Long versionId, List<String> types) {
        if (types == null || types.isEmpty() || !TYPES.containsAll(types) || types.stream().distinct().count() != types.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请选择有效且不重复的文档类型");
        }
        if (versionId == null || versionId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请选择有效版本");
        }
        var service = requirements.getIfAvailable();
        if (service == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "批准版本服务尚未接入");
        }
        var version = service.getApprovedVersion(versionId);
        if (version == null || !versionId.equals(version.versionId()) || !"APPROVED".equals(version.state())
                || version.requirements().stream().anyMatch(r -> !versionId.equals(r.versionId()))
                || version.issues().stream().anyMatch(i -> !versionId.equals(i.versionId()))
                || version.reviews().stream().anyMatch(r -> !versionId.equals(r.versionId()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "请提供指定版本的完整批准快照");
        }

        var outputViews = new java.util.ArrayList<ExportView>();
        for (String type : TYPES.stream().filter(types::contains).toList()) {
        Path file;
        try {
            Files.createDirectories(directory);
            file = Files.createTempFile(directory, type.toLowerCase() + "-" + versionId + "-", mainDocument(type) ? ".docx" : ".xlsx");
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status == STATUS_ROLLED_BACK) {
                        try {
                            Files.deleteIfExists(file);
                        } catch (IOException ex) {
                            org.slf4j.LoggerFactory.getLogger(DocumentServiceImpl.class)
                                    .warn("清理未提交报告失败 {}", file, ex);
                        }
                    }
                }
            });
            try (var output = Files.newOutputStream(file)) {
                if (REPORT.equals(type)) AnalysisReport.write(version, output);
                else if (mainDocument(type)) SpecificationDocument.write(version, type, verification.getCases(versionId), output);
                else WorkbookExport.write(version, type, verification, query, output);
            }
        } catch (IOException ex) {
            throw new IllegalStateException("无法保存报告", ex);
        }
        var export = new DocumentExport();
        export.setVersionId(versionId);
        export.setDocType(type);
        export.setFilePath(file.toString());
        exports.insert(export);
        for (var item : version.requirements()) {
            var link = new DocumentRequirement();
            link.setDocumentId(export.getId());
            link.setRequirementId(item.requirementId());
            link.setSectionRef(AnalysisReport.section(item));
            mappings.insert(link);
        }
        String url = "/api/documents/" + export.getId();
        outputViews.add(new ExportView(export.getId(), versionId, type, url + "/preview", url + "/download"));
        }
        return outputViews;
    }

    static boolean mainDocument(String type) {
        return List.of(REPORT, "PRD", "SRS").contains(type);
    }
}

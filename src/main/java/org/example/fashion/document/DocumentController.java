package org.example.fashion.document;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.example.fashion.common.ApiResponse;
import org.example.fashion.document.dto.ExportView;
import org.example.fashion.document.mapper.DocumentExportMapper;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
public class DocumentController {
    private final DocumentService documents;
    private final DocumentExportMapper exports;

    public DocumentController(DocumentService documents, DocumentExportMapper exports) {
        this.documents = documents;
        this.exports = exports;
    }

    public record GenerateInput(List<String> types) {}

    @GetMapping("/versions/{versionId}/documents")
    public ApiResponse<List<ExportView>> list(@PathVariable Long versionId) {
        return ApiResponse.ok(exports.selectList(com.baomidou.mybatisplus.core.toolkit.Wrappers
                .<org.example.fashion.document.entity.DocumentExport>lambdaQuery()
                .eq(org.example.fashion.document.entity.DocumentExport::getVersionId, versionId)
                .orderByAsc(org.example.fashion.document.entity.DocumentExport::getId))
                .stream().map(row -> new ExportView(row.getId(), row.getVersionId(), row.getDocType(),
                        "/api/documents/" + row.getId() + "/preview",
                        "/api/documents/" + row.getId() + "/download")).toList());
    }


    @PostMapping("/versions/{versionId}/documents")
    public ApiResponse<List<ExportView>> generate(@PathVariable Long versionId, @RequestBody GenerateInput input) {
        return ApiResponse.ok(documents.generate(versionId, input.types()));
    }

    @GetMapping(value = "/documents/{documentId}/preview", produces = "text/plain;charset=UTF-8")
    public String preview(@PathVariable Long documentId) throws IOException {
        var path = report(documentId);
        if (path.toString().endsWith(".xlsx")) {
            try (var input = Files.newInputStream(path); var book = new org.apache.poi.xssf.usermodel.XSSFWorkbook(input)) {
                var text = new StringBuilder();
                for (var sheet : book) {
                    text.append(sheet.getSheetName()).append("\n");
                    for (var row : sheet) {
                        for (var cell : row) text.append(cell.toString()).append("\t");
                        text.append("\n");
                    }
                }
                return text.toString();
            }
        }
        try (var input = Files.newInputStream(path); var doc = new XWPFDocument(input)) {
            return String.join("\n", doc.getParagraphs().stream().map(p -> p.getText()).toList());
        }
    }

    @GetMapping("/documents/{documentId}/download")
    public ResponseEntity<FileSystemResource> download(@PathVariable Long documentId) {
        var file = new FileSystemResource(report(documentId));
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.getPath().endsWith(".xlsx") ? "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" : "application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"document-" + documentId + (file.getPath().endsWith(".xlsx") ? ".xlsx" : ".docx") + "\"")
                .body(file);
    }

    private Path report(Long id) {
        var row = exports.selectById(id);
        if (row == null || !DocumentServiceImpl.TYPES.contains(row.getDocType())
                || !Files.isRegularFile(Path.of(row.getFilePath()))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "未找到报告");
        }
        return Path.of(row.getFilePath());
    }
}

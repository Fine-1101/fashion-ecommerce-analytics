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

    @GetMapping(value = "/documents/{documentId}/preview", produces = "text/html;charset=UTF-8")
    public String preview(@PathVariable Long documentId) throws IOException {
        var path = report(documentId);
        var saved = exports.selectById(documentId);
        var html = new StringBuilder("<!doctype html><html lang=\"zh-CN\"><meta charset=\"utf-8\">");
        html.append("<title>").append(saved.getDocType()).append(" 版本 ").append(saved.getVersionId()).append("</title>");
        html.append("<style>body{font:16px/1.6 sans-serif;max-width:1100px;margin:32px auto;padding:0 20px}");
        html.append("table{border-collapse:collapse;width:100%;margin-bottom:24px}td,th{border:1px solid #ddd;padding:8px;white-space:pre-wrap;vertical-align:top}");
        html.append("th{background:#eee}h1,h2,h3,p{overflow-wrap:anywhere}p{white-space:pre-wrap}:target{background:#fff3bf}</style>");
        html.append("<h1>").append(saved.getDocType()).append("，版本 ").append(saved.getVersionId()).append("</h1>");
        if (path.toString().endsWith(".xlsx")) {
            try (var input = Files.newInputStream(path); var book = new org.apache.poi.xssf.usermodel.XSSFWorkbook(input)) {
                for (var sheet : book) {
                    html.append("<h2>").append(escape(sheet.getSheetName())).append("</h2><table>");
                    for (var row : sheet) {
                        String location = sheet.getSheetName() + "!A" + (row.getRowNum() + 1);
                        html.append("<tr id=\"").append(escape(location)).append("\">");
                        for (var cell : row) {
                            String tag = row.getRowNum() == 0 ? "th" : "td";
                            html.append("<").append(tag).append(">").append(escape(cell.toString()))
                                    .append("</").append(tag).append(">");
                        }
                        html.append("</tr>");
                    }
                    html.append("</table>");
                }
            }
        } else {
            try (var input = Files.newInputStream(path); var doc = new XWPFDocument(input)) {
                for (var paragraph : doc.getParagraphs()) {
                    String text = paragraph.getText();
                    String style = paragraph.getStyle();
                    String tag = style != null && style.startsWith("Heading") ? "h2" : "p";
                    html.append("<").append(tag).append(" id=\"").append(escape(text)).append("\">")
                            .append(escape(text)).append("</").append(tag).append(">");
                }
            }
        }
        return html.append("</html>").toString();
    }

    private String escape(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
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

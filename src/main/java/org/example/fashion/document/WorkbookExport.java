package org.example.fashion.document;

import java.io.OutputStream;
import java.io.IOException;
import java.util.List;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.ss.usermodel.Sheet;
import org.example.fashion.requirement.dto.VersionView;
import org.example.fashion.verification.VerificationService;

final class WorkbookExport {
    static void write(VersionView version, String type, VerificationService verification,
                      DocumentQueryService query, OutputStream output) throws IOException {
        try (var book = new XSSFWorkbook()) {
            var sheet = book.createSheet(type);
            switch (type) {
                case "REQUIREMENTS" -> {
                    row(sheet, "版本", "需求ID", "编号", "类型", "角色", "描述", "约束", "优先级", "验收", "状态", "原文");
                    for (var r : version.requirements()) row(sheet, version.versionId(), r.requirementId(),
                            r.code(), r.kind(), r.actor(), r.description(), r.constraintsText(), r.priority(),
                            r.acceptance(), r.reviewState(), r.sources());
                }
                case "TEST_CASES" -> {
                    row(sheet, "版本", "测试ID", "编号", "前置条件", "输入", "步骤", "预期", "验收映射", "历次实测");
                    var results = verification.getResults(version.versionId());
                    for (var test : verification.getCases(version.versionId())) row(sheet, version.versionId(),
                            test.caseId(), test.code(), test.preconditionText(), test.inputText(), test.steps(),
                            test.expected(), test.mappings(),
                            results.stream().filter(r -> r.caseId().equals(test.caseId())).toList());
                }
                case "TRACE_MATRIX" -> {
                    row(sheet, "版本", "需求ID", "编号", "来源", "文档章节", "测试与标准", "实测结果");
                    var tests = verification.getCases(version.versionId());
                    for (var r : version.requirements()) row(sheet, version.versionId(), r.requirementId(),
                            r.code(), r.sources(), query.locate(version.versionId(), r.requirementId()),
                            tests.stream().filter(t -> t.mappings().stream()
                                    .anyMatch(m -> r.requirementId().equals(m.requirementId()))).toList(),
                            verification.getResults(version.versionId()).stream().filter(result ->
                                    tests.stream().anyMatch(t -> t.caseId().equals(result.caseId())
                                            && t.mappings().stream().anyMatch(m -> r.requirementId().equals(m.requirementId())))).toList());
                }
                case "CHANGE_LOG" -> {
                    row(sheet, "版本", "父版本", "评审ID", "需求ID", "审核人", "决定", "意见", "修订差异");
                    for (var review : version.reviews()) row(sheet, version.versionId(), version.parentId(),
                            review.reviewId(), review.requirementId(), review.reviewer(), review.decision(),
                            review.note(), review.changesJson());
                }
                default -> throw new IllegalArgumentException("Unsupported workbook");
            }
            var guide = book.createSheet("生成约束与工具说明");
            row(guide, "工具", "生成约束", "提示词模板");
            row(guide, "POI 版本快照导出", "只读取指定批准快照；未执行测试留空；待确认项单列；缺失信息不补造",
                    "请依据证据回答问题，缺少证据时明确说明。问题={{question}}");
            for (var tab : book) {
                tab.createFreezePane(0, 1);
                for (int col = 0; col < tab.getRow(0).getLastCellNum(); col++) tab.setColumnWidth(col, 32 * 256);
            }
            book.write(output);
        }
    }

    private static void row(Sheet sheet, Object... values) {
        var row = sheet.createRow(sheet.getPhysicalNumberOfRows());
        for (int i = 0; i < values.length; i++) {
            String text = values[i] == null ? "" : values[i].toString();
            if (text.length() > 32767) {
                throw new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.BAD_REQUEST,
                        "附件字段超过 Excel 单元格容量，请缩小导出内容后重试");
            }
            row.createCell(i).setCellValue(text);
        }
    }
}

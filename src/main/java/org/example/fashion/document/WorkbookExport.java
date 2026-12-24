package org.example.fashion.document;

import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.ss.usermodel.Sheet;
import org.example.fashion.requirement.dto.RequirementView;
import org.example.fashion.requirement.dto.VersionView;
import org.example.fashion.verification.dto.CaseView;
import org.example.fashion.verification.dto.ResultView;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

final class WorkbookExport {
    private final XSSFWorkbook book = new XSSFWorkbook();
    private final Map<Long, List<String>> locations = new LinkedHashMap<>();
    private final VersionView version;
    private final List<CaseView> cases;
    private final List<ResultView> results;
    private final DocumentQueryService query;

    private WorkbookExport(VersionView version, List<CaseView> cases, List<ResultView> results,
                           DocumentQueryService query) {
        this.version = version;
        this.cases = cases;
        this.results = results;
        this.query = query;
    }

    static Map<Long, List<String>> write(VersionView version, String type, List<CaseView> cases,
            List<ResultView> results, DocumentQueryService query, OutputStream output) throws IOException {
        var writer = new WorkbookExport(version, cases, results, query);
        try (var book = writer.book) {
            writer.metadata();
            switch (type) {
                case "REQUIREMENTS" -> writer.requirements();
                case "TEST_CASES" -> writer.testCases();
                case "TRACE_MATRIX" -> writer.trace();
                case "CHANGE_LOG" -> writer.changes();
                default -> throw new IllegalArgumentException("未知附件类型");
            }
            writer.guide();
            for (var sheet : book) {
                sheet.createFreezePane(0, 1);
                sheet.setAutoFilter(new org.apache.poi.ss.util.CellRangeAddress(
                        0, sheet.getLastRowNum(), 0, sheet.getRow(0).getLastCellNum() - 1));
                for (int column = 0; column < sheet.getRow(0).getLastCellNum(); column++) {
                    sheet.setColumnWidth(column, 28 * 256);
                }
            }
            book.write(output);
            return writer.locations;
        }
    }

    private void metadata() {
        var sheet = sheet("VERSION", "定位", "字段", "值");
        entry(sheet, "版本 ID", version.versionId());
        entry(sheet, "版本号", version.versionNo());
        entry(sheet, "父版本 ID", version.parentId());
        entry(sheet, "批准人", version.approvedBy());
        entry(sheet, "批准时间", version.approvedAt());
        entry(sheet, "范围", version.scopeNote());
    }

    private void requirements() {
        var sheet = sheet("REQUIREMENTS", "定位", "版本 ID", "需求 ID", "编号", "类型", "角色",
                "描述", "目标", "场景", "约束", "优先级", "理由", "验收", "状态");
        var sources = sheet("SOURCES", "定位", "版本 ID", "需求 ID", "编号", "片段 ID", "原文引用", "来源定位");
        for (var item : version.requirements()) {
            locate(item.requirementId(), entry(sheet, version.versionId(), item.requirementId(), item.code(),
                    item.kind(), item.actor(), item.description(), item.goal(), item.scenario(),
                    item.constraintsText(), item.priority(), item.priorityReason(), item.acceptance(), item.reviewState()));
            for (var source : item.sources()) {
                entry(sources, version.versionId(), item.requirementId(), item.code(),
                        source.chunkId(), source.quoteText(), source.locator());
            }
        }
    }

    private void testCases() {
        var sheet = sheet("TEST_CASES", "定位", "版本 ID", "测试 ID", "编号", "前置条件", "输入",
                "步骤", "预期", "需求 ID", "验收编号", "验收标准");
        for (var test : cases) {
            if (test.mappings().isEmpty()) {
                entry(sheet, version.versionId(), test.caseId(), test.code(), test.preconditionText(),
                        test.inputText(), test.steps(), test.expected(), "", "", "缺需求映射");
            }
            for (var mapping : test.mappings()) {
                locate(mapping.requirementId(), entry(sheet, version.versionId(), test.caseId(),
                        test.code(), test.preconditionText(), test.inputText(), test.steps(), test.expected(),
                        mapping.requirementId(), mapping.acceptanceCode(), mapping.criterion()));
            }
        }
        var executed = sheet("RESULTS", "定位", "版本 ID", "测试 ID", "实测 ID", "验证方法",
                "实际观察", "判定", "证据位置", "执行时间");
        for (var result : results) {
            entry(executed, version.versionId(), result.caseId(), result.resultId(), result.methodName(),
                    result.actual(), result.outcome(), result.evidencePath(), result.createdAt());
        }
    }

    private void trace() {
        var sheet = sheet("TRACE_MATRIX", "定位", "版本 ID", "需求 ID", "编号", "原文与定位",
                "主文档章节", "验收标准", "测试输入与预期", "历次实测");
        for (var item : version.requirements()) {
            String sections = query.locate(version.versionId(), item.requirementId()).stream()
                    .filter(s -> DocumentServiceImpl.mainDocument(s.docType()))
                    .map(s -> s.docType() + " / 文档 " + s.documentId() + " / " + s.sectionRef())
                    .collect(Collectors.joining("\n"));
            var tests = cases.stream().filter(t -> t.mappings().stream()
                    .anyMatch(m -> item.requirementId().equals(m.requirementId()))).toList();
            String mapped = tests.stream().map(t -> t.code() + "（" + t.caseId()
                    + "） 输入 " + t.inputText() + "；步骤 " + t.steps() + "；预期 " + t.expected()
                    + "；验收 " + t.mappings().stream().filter(m -> item.requirementId().equals(m.requirementId()))
                            .map(m -> m.acceptanceCode() + " " + m.criterion()).collect(Collectors.joining("、")))
                    .collect(Collectors.joining("\n"));
            String observations = results.stream().filter(r -> tests.stream().anyMatch(t -> t.caseId().equals(r.caseId())))
                    .map(r -> "测试 " + r.caseId() + " / 实测 " + r.resultId() + " / " + r.methodName()
                            + " / " + r.actual() + " / " + r.outcome() + " / " + r.evidencePath())
                    .collect(Collectors.joining("\n"));
            locate(item.requirementId(), entry(sheet, version.versionId(), item.requirementId(), item.code(),
                    sources(item), sections.isBlank() ? "缺文档映射" : sections, item.acceptance(),
                    mapped.isBlank() ? "缺测试" : mapped, observations.isBlank() ? "尚未执行" : observations));
        }
    }

    private void changes() {
        var sheet = sheet("CHANGE_LOG", "定位", "版本 ID", "父版本 ID", "评审 ID", "需求 ID",
                "审核人", "动作", "意见", "修订差异", "时间");
        for (var review : version.reviews()) {
            String location = entry(sheet, version.versionId(), version.parentId(), review.reviewId(),
                    review.requirementId(), review.reviewer(), review.decision(), review.note(),
                    review.changesJson(), review.createdAt());
            if (review.requirementId() == null) {
                for (var item : version.requirements()) locate(item.requirementId(), location);
            } else {
                locate(review.requirementId(), location);
            }
        }
    }

    private void guide() {
        var sheet = sheet("生成约束与工具说明", "定位", "项目", "内容");
        entry(sheet, "主文档工具", "Apache POI XWPF，依据指定批准快照按模板写入可编辑 DOCX");
        entry(sheet, "附件工具", "Apache POI XSSF，按需求、来源、测试、结果与评审记录分别写入 XLSX");
        entry(sheet, "追踪查询工具", "DocumentQueryService.locate 和 TraceService.find，仅查询指定版本保存的映射");
        entry(sheet, "模型提示词模板", "根据可用事实回答问题，缺少证据时明确说明。问题：{{question}}");
        entry(sheet, "模型工具", "DIRECT 传空证据；RAG 使用 MaterialService.search，证据不足暂停。响应和 callId 由 AiService 返回");
        entry(sheet, "生成约束", "读取指定批准版本，待确认项单列，原文逐项定位。预期与实测独立，未执行结果留空。人工参照仅用于评估");
        var audit = DocumentChecks.inspect(version, cases);
        entry(sheet, "确认项与来源测试覆盖率", audit.traceCoverage() == null ? "不适用" : audit.traceCoverage());
        for (String finding : audit.findings()) entry(sheet, "发布校验缺口", finding);
    }

    private String sources(RequirementView item) {
        return item.sources().isEmpty() ? "缺来源" : item.sources().stream()
                .map(s -> "片段 " + s.chunkId() + " / " + s.locator() + " / " + s.quoteText())
                .collect(Collectors.joining("\n"));
    }

    private Sheet sheet(String name, Object... labels) {
        var sheet = book.createSheet(name);
        row(sheet, labels);
        return sheet;
    }

    private String entry(Sheet sheet, Object... values) {
        String location = sheet.getSheetName() + "!A" + (sheet.getPhysicalNumberOfRows() + 1);
        var cells = new Object[values.length + 1];
        cells[0] = location;
        System.arraycopy(values, 0, cells, 1, values.length);
        row(sheet, cells);
        return location;
    }

    private void locate(Long requirementId, String location) {
        locations.computeIfAbsent(requirementId, key -> new ArrayList<>()).add(location);
    }

    private void row(Sheet sheet, Object... values) {
        var row = sheet.createRow(sheet.getPhysicalNumberOfRows());
        for (int i = 0; i < values.length; i++) {
            String text = values[i] == null ? "" : values[i].toString();
            if (text.length() > 32767) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "附件字段超过 Excel 单元格容量，请缩小导出内容后重试");
            }
            row.createCell(i).setCellValue(text);
        }
    }
}

package org.example.fashion.copywriting;

import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;

@RestController
class CopywritingExport {
    private static final Map<String, String> CHECK = Map.of("PENDING", "待校验", "PASS", "通过",
            "NEED_INFO", "待补充资料", "FAIL", "未通过");
    private static final Map<String, String> SUBMIT = Map.of("PENDING", "未提交", "SUCCESS", "提交成功", "FAILED", "提交失败");
    private static final String[] HEADERS = {"Excel 原行号", "面料特点", "补充事实", "补充来源", "候选文案", "字数",
            "核验结果", "核验说明", "授权人", "授权时间", "提交状态", "失败原因", "回执 ID",
            "提交时间", "实际提交文案", "记录 ID", "计数口径", "任务 ID", "批次 ID", "批次来源及使用授权"};
    private final CopywritingBatches batches;

    CopywritingExport(CopywritingBatches batches) {
        this.batches = batches;
    }

    @GetMapping(value = "/api/runs/{run}/copywriting/batches/{batch}/export",
            produces = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    ResponseEntity<byte[]> export(@PathVariable long run, @PathVariable long batch) throws IOException {
        var lines = batches.lines(run, batch);
        String source = batches.requireBatch(run, batch).getSourceRef();
        try (var book = new XSSFWorkbook(); var output = new ByteArrayOutputStream()) {
            var sheet = book.createSheet("文案核验与填报");
            var heading = book.createCellStyle();
            heading.setFillForegroundColor(IndexedColors.LIGHT_CORNFLOWER_BLUE.getIndex());
            heading.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            var wrapped = book.createCellStyle();
            wrapped.setWrapText(true);
            var header = sheet.createRow(0);
            for (int i = 0; i < HEADERS.length; i++) {
                var cell = header.createCell(i);
                cell.setCellValue(HEADERS[i]);
                cell.setCellStyle(heading);
                sheet.setColumnWidth(i, 256 * switch (i) {
                    case 1, 2, 3, 11, 16, 19 -> 30;
                    case 4, 7, 14 -> 52;
                    case 9, 13 -> 23;
                    default -> 16;
                });
            }
            for (var line : lines) {
                var row = sheet.createRow(sheet.getLastRowNum() + 1);
                row.setHeightInPoints(56);
                var extra = line.supplement();
                String[] values = {null, line.originalText(), extra == null ? null : extra.facts(),
                        extra == null ? null : extra.source(), line.generatedText(), null,
                        CHECK.get(line.checkState()), line.checkNote(), line.authorizedBy(), time(line.authorizedAt()),
                        SUBMIT.get(line.submitState()), line.failureReason(), line.receiptId(), time(line.submittedAt()),
                        line.submittedText(), line.id(), line.countRule(), Long.toString(run), Long.toString(batch), source};
                for (int i = 0; i < values.length; i++) {
                    var cell = row.createCell(i);
                    cell.setCellStyle(wrapped);
                    cell.setCellValue(values[i]);
                }
                row.getCell(0).setCellValue(line.rowNo());
                if (line.charCount() != null) row.getCell(5).setCellValue(line.charCount());
            }
            sheet.createFreezePane(2, 1);
            sheet.setAutoFilter(new org.apache.poi.ss.util.CellRangeAddress(0, lines.size(), 0, HEADERS.length - 1));
            book.write(output);
            var disposition = ContentDisposition.attachment().filename("copywriting-" + run + "-" + batch + ".xlsx").build();
            return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString()).body(output.toByteArray());
        }
    }

    private String time(LocalDateTime time) {
        return time == null ? null : time.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
    }
}

package org.example.fashion.copywriting;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.example.fashion.ai.AiService;
import org.example.fashion.ai.dto.ModelResult;
import org.example.fashion.workflow.WorkflowService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@SpringBootTest
@Sql("/copywriting/schema.sql")
class CopywritingFlowTest {
    @Autowired CopywritingBatches batches;
    @Autowired CopywritingRows rows;
    @Autowired WorkflowService workflow;
    @Autowired JdbcTemplate db;
    @MockitoBean AiService ai;

    private static final String MATERIAL = "170克坑条纹针织";
    private static final String CANDIDATE = "这款面料的资料标注为一百七十克，采用针织结构，纹理为坑条纹。查看面料信息时，可以将克重、纹理和结构三项逐一对照。";

    MockMultipartFile workbook() throws Exception {
        try (var book = new XSSFWorkbook(); var output = new ByteArrayOutputStream()) {
            var sheet = book.createSheet("Sheet1");
            sheet.createRow(0).createCell(2).setCellValue("面料特点");
            for (int i = 1; i <= 30; i++) {
                sheet.createRow(i).createCell(2).setCellValue(i == 1 ? "coolmax" : MATERIAL);
            }
            book.write(output);
            return new MockMultipartFile("file", "面料.xlsx", null, output.toByteArray());
        }
    }

    @Test
    void supplementsKeepTheOriginalAndExportAllRows(@Autowired CopywritingExport export) throws Exception {
        long run = workflow.create().getId();
        long batch = Long.parseLong(batches.create(run, workbook(), "课程测试").id());
        var line = batches.lines(run, batch).getFirst();
        long id = Long.parseLong(line.id());
        assertTrue(line.supplementAvailable());
        assertThrows(ResponseStatusException.class, () -> rows.supplement(run, batch, id, "COOLMAX", "样品单"));
        rows.supplement(run, batch, id, "170克坑条纹针织", "样品单");
        when(ai.generate(eq(run), eq("商品文案生成"), contains("客户补充：170克"), anyList()))
                .thenReturn(new ModelResult(12L, CANDIDATE));
        rows.generate(run, batch, id);
        var draft = batches.lines(run, batch).getFirst();
        assertEquals("coolmax", draft.originalText());
        assertEquals("样品单", draft.supplement().source());
        assertEquals(CANDIDATE, draft.generatedText());
        assertThrows(ResponseStatusException.class, () -> rows.supplement(run, batch, id, "其他特点", "资料"));
        var bytes = export.export(run, batch).getBody();
        try (var book = new XSSFWorkbook(new java.io.ByteArrayInputStream(bytes))) {
            var sheet = book.getSheetAt(0);
            assertEquals(30, sheet.getLastRowNum());
            assertEquals("coolmax", sheet.getRow(1).getCell(1).getStringCellValue());
            assertEquals(CANDIDATE, sheet.getRow(1).getCell(4).getStringCellValue());
            assertEquals(31, sheet.getRow(30).getCell(0).getNumericCellValue());
        }
    }

    @Test
    void catchesUnfoundedClaimsEvenWhenModelPasses(@Autowired CopywritingRules rules) {
        when(ai.generate(eq(1L), eq("商品文案生成"), anyString(), anyList()))
                .thenReturn(new ModelResult(6L, "过短稿|||"+ CANDIDATE + "|||"+ CANDIDATE + "最"));
        assertEquals(CANDIDATE, rules.generate(1L, MATERIAL, 3, 1L, null, null));
        assertTrue(CopywritingRules.needsInfo(" CoolMax® "));
        assertTrue(CopywritingRules.needsInfo("暂无资料"));
        assertEquals(4, CopywritingRules.count("文 \nA　😀。"));
        when(ai.generate(anyLong(), anyString(), anyString(), anyList()))
                .thenReturn(new ModelResult(3L, "{\"pass\":true,\"reason\":\"测试\"}"));
        var verdict = rules.check(1L, MATERIAL, CANDIDATE + " 99%棉");
        assertEquals("FAIL", verdict.state());
        assertTrue(verdict.note().contains("99%"));
        var unit = rules.check(1L, MATERIAL, CANDIDATE + "170克/平方米");
        assertTrue(unit.note().contains("原资料缺少数值依据：170克/平方米"));
        assertEquals("FAIL", rules.check(1L, MATERIAL, CANDIDATE + "限 时").state());
        assertEquals("FAIL", rules.check(1L, MATERIAL, "短文案").state());
    }

    @Test
    void preservesSourceRowsAndScopesBatches() throws Exception {
        long run = workflow.create().getId();
        long batch = Long.parseLong(batches.create(run, workbook(), "课程测试").id());
        var lines = batches.lines(run, batch);
        assertEquals(30, lines.size());
        assertEquals(31, lines.getLast().rowNo());
        var repeats = lines.stream().filter(r -> List.of(12,13,22).contains(r.rowNo())).toList();
        assertEquals(3, repeats.stream().map(CopywritingBatches.Line::id).distinct().count());
        assertTrue(repeats.stream().allMatch(r -> MATERIAL.equals(r.originalText())));
        rows.generate(run, batch, Long.parseLong(lines.getFirst().id()));
        assertEquals("NEED_INFO", lines.getFirst().checkState());
        verifyNoInteractions(ai);
        assertThrows(ResponseStatusException.class, () -> batches.lines(workflow.create().getId(), batch));
        db.update("UPDATE business_batch SET batch_type='IMAGE' WHERE id=?", batch);
        assertTrue(batches.list(run).isEmpty());
        assertThrows(ResponseStatusException.class, () -> batches.lines(run, batch));
    }

    @Test
    void checksAuthorizationAndReturnsOneReceiptEvenForConcurrentRequests() throws Exception {
        long run = workflow.create().getId();
        long batch = Long.parseLong(batches.create(run, workbook(), "课程测试").id());
        long id = Long.parseLong(batches.lines(run, batch).get(1).id());
        when(ai.generate(eq(run), eq("商品文案生成"), contains(MATERIAL), anyList())).thenReturn(new ModelResult(1L, CANDIDATE));
        when(ai.generate(eq(run), eq("商品文案核验"), contains(CANDIDATE), anyList()))
                .thenReturn(new ModelResult(2L, "{\"pass\":true,\"reason\":\"克重、纹理和针织结构来自原值\"}"));
        rows.generate(run, batch, id);
        rows.check(run, batch, id);
        assertEquals("PASS", batches.lines(run, batch).get(1).checkState());
        assertThrows(ResponseStatusException.class, () -> rows.receive(run, batch, id, CANDIDATE));
        rows.authorize(run, batch, "审核员", Map.of(id, CANDIDATE));
        rows.edit(run, batch, id, CANDIDATE + "最", CANDIDATE);
        var edited = batches.lines(run, batch).get(1);
        assertNull(edited.authorizedBy());
        assertEquals("PENDING", edited.checkState());
        rows.check(run, batch, id);
        assertEquals("FAIL", batches.lines(run, batch).get(1).checkState());
        assertThrows(ResponseStatusException.class, () -> rows.authorize(run, batch, "审核员", Map.of(id, CANDIDATE)));
        rows.edit(run, batch, id, CANDIDATE, CANDIDATE + "最");
        rows.check(run, batch, id);
        rows.authorize(run, batch, "审核员", Map.of(id, CANDIDATE));
        assertThrows(ResponseStatusException.class, () -> rows.receive(run, batch, id, "另一条文案"));
        assertThrows(ResponseStatusException.class, () -> rows.check(run, batch, id));
        assertThrows(ResponseStatusException.class, () -> rows.authorize(run, batch, "其他人", Map.of(id, CANDIDATE)));
        var approved = batches.lines(run, batch).get(1);
        rows.recordFailure(run, batch, approved, "测试页暂时离线");
        assertEquals("FAILED", batches.lines(run, batch).get(1).submitState());
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> rows.receive(run, batch, id, CANDIDATE));
            var second = pool.submit(() -> rows.receive(run, batch, id, CANDIDATE));
            assertEquals(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
        }
        rows.recordFailure(run, batch, approved, "迟到的失败");
        var submitted = batches.lines(run, batch).get(1);
        assertEquals("SUCCESS", submitted.submitState());
        assertNull(submitted.failureReason());
        assertNotNull(submitted.receiptId());
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM submission_receipt WHERE row_id=?", Integer.class, id));
    }

    @Test
    void invalidOrUnsupportedModelAnswersFailClosed() throws Exception {
        long run = workflow.create().getId();
        long batch = Long.parseLong(batches.create(run, workbook(), "课程测试").id());
        long id = Long.parseLong(batches.lines(run, batch).get(1).id());
        rows.edit(run, batch, id, CANDIDATE, null);
        when(ai.generate(anyLong(), anyString(), anyString(), anyList()))
                .thenReturn(new ModelResult(3L, "无法判断"), new ModelResult(4L, "{\"pass\":false,\"reason\":\"文案包含无依据的性能\"}"));
        rows.check(run, batch, id);
        assertEquals("FAIL", batches.lines(run, batch).get(1).checkState());
        rows.check(run, batch, id);
        assertTrue(batches.lines(run, batch).get(1).checkNote().contains("无依据"));
        when(ai.generate(eq(run), eq("商品文案修订"), contains("无依据"), anyList()))
                .thenReturn(new ModelResult(5L, "人工确认前保留原稿"));
        assertEquals("人工确认前保留原稿", rows.revise(run, batch, id, CANDIDATE));
        assertEquals(CANDIDATE, batches.lines(run, batch).get(1).generatedText());
        assertThrows(ResponseStatusException.class, () -> rows.authorize(run, batch, "审核员", Map.of(id, CANDIDATE)));
    }
}

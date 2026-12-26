package org.example.fashion.copywriting;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.example.fashion.common.entity.BusinessBatch;
import org.example.fashion.common.mapper.BusinessBatchMapper;
import org.example.fashion.copywriting.entity.*;
import org.example.fashion.copywriting.mapper.*;
import org.example.fashion.workflow.WorkflowService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.springframework.http.HttpStatus.*;

@Service
@RequiredArgsConstructor
class CopywritingBatches {
    private final BusinessBatchMapper batches;
    private final CopywritingRowMapper rows;
    private final SubmissionReceiptMapper receipts;
    private final WorkflowService workflow;
    private final CopywritingSupplements supplements;

    record Batch(String id, String sourceRef) {
        static Batch of(BusinessBatch batch) {
            return new Batch(batch.getId().toString(), batch.getSourceRef());
        }
    }

    record Line(String id, int rowNo, String originalText, String generatedText, Integer charCount,
                String countRule, String checkState, String checkNote, String authorizedBy,
                LocalDateTime authorizedAt, String submitState, String failureReason, String receiptId,
                LocalDateTime submittedAt, String submittedText, boolean supplementAvailable,
                CopywritingSupplements.Supplement supplement) {}

    List<Batch> list(long run) {
        return batches.selectList(Wrappers.<BusinessBatch>lambdaQuery()
                .eq(BusinessBatch::getRunId, run).eq(BusinessBatch::getBatchType, "COPYWRITING")
                .orderByDesc(BusinessBatch::getId)).stream().map(Batch::of).toList();
    }

    BusinessBatch requireBatch(long run, long id) {
        BusinessBatch batch = batches.selectById(id);
        if (batch == null || batch.getRunId() != run || !"COPYWRITING".equals(batch.getBatchType())) {
            throw new ResponseStatusException(NOT_FOUND, "当前任务中未找到该文案批次");
        }
        return batch;
    }

    @Transactional
    public Batch create(long run, MultipartFile file, String source) {
        workflow.get(run);
        if (source.isBlank() || source.length() > 500) throw new ResponseStatusException(BAD_REQUEST, "请填写来源及使用授权说明（限 500 字）");
        var fabrics = FabricWorkbook.read(file);
        var batch = new BusinessBatch();
        batch.setRunId(run);
        batch.setBatchType("COPYWRITING");
        batch.setSourceRef(file.getOriginalFilename() + " · " + source.strip());
        batches.insert(batch);
        for (var fabric : fabrics) {
            var row = new CopywritingRow();
            row.setBatchId(batch.getId());
            row.setRowNo(fabric.number());
            row.setOriginalText(fabric.original());
            row.setCountRule(CopywritingRules.COUNT_RULE);
            if (CopywritingRules.needsInfo(fabric.original())) {
                row.setCheckState("NEED_INFO");
                row.setCheckNote(CopywritingRules.NEED_INFO);
            } else {
                row.setCheckState("PENDING");
            }
            row.setSubmitState("PENDING");
            rows.insert(row);
        }
        return Batch.of(batch);
    }

    @Transactional(readOnly = true)
    public List<Line> lines(long run, long batch) {
        requireBatch(run, batch);
        var records = rows.selectList(Wrappers.<CopywritingRow>lambdaQuery()
                .eq(CopywritingRow::getBatchId, batch).orderByAsc(CopywritingRow::getRowNo));
        if (records.isEmpty()) return List.of();
        boolean available = supplements.available();
        Map<Long, CopywritingSupplements.Supplement> facts = available ? supplements.forBatch(batch) : Map.of();
        Map<Long, SubmissionReceipt> byRow = receipts.selectList(Wrappers.<SubmissionReceipt>lambdaQuery()
                .in(SubmissionReceipt::getRowId, records.stream().map(CopywritingRow::getId).toList()))
                .stream().collect(Collectors.toMap(SubmissionReceipt::getRowId, r -> r));
        return records.stream().map(r -> {
            var receipt = byRow.get(r.getId());
            return new Line(r.getId().toString(), r.getRowNo(), r.getOriginalText(),
                r.getGeneratedText(), r.getCharCount(), r.getCountRule(), r.getCheckState(), r.getCheckNote(),
                r.getAuthorizedBy(), r.getAuthorizedAt(), r.getSubmitState(), r.getFailureReason(), receipt == null ? null : receipt.getId().toString(),
                receipt == null ? null : receipt.getCreatedAt(), receipt == null ? null : receipt.getSubmittedText(),
                available, facts.get(r.getId()));
        }).toList();
    }
}

package org.example.fashion.copywriting;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.example.fashion.copywriting.entity.*;
import org.example.fashion.copywriting.mapper.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Objects;

import static org.springframework.http.HttpStatus.*;

@Service
@RequiredArgsConstructor
@Transactional
class CopywritingRows {
    private final CopywritingBatches batches;
    private final CopywritingRowMapper rows;
    private final SubmissionReceiptMapper receipts;
    private final CopywritingRules rules;
    private final CopywritingSupplements supplements;

    private CopywritingRow lock(long run, long batch, long id) {
        batches.requireBatch(run, batch);
        var row = rows.selectOne(Wrappers.<CopywritingRow>lambdaQuery()
                .eq(CopywritingRow::getBatchId, batch).eq(CopywritingRow::getId, id).last("FOR UPDATE"));
        if (row == null) throw new ResponseStatusException(NOT_FOUND, "该批次中未找到原行");
        return row;
    }

    private void editable(CopywritingRow row) {
        if ("SUCCESS".equals(row.getSubmitState())) throw new ResponseStatusException(CONFLICT, "已提交的行已归档");
    }

    private void saveDraft(CopywritingRow row, String text, String state, String note) {
        rows.update(Wrappers.<CopywritingRow>lambdaUpdate().eq(CopywritingRow::getId, row.getId())
                .set(CopywritingRow::getGeneratedText, text)
                .set(CopywritingRow::getCharCount, text == null ? null : CopywritingRules.count(text))
                .set(CopywritingRow::getCheckState, state).set(CopywritingRow::getCheckNote, note)
                .set(CopywritingRow::getAuthorizedBy, null).set(CopywritingRow::getAuthorizedAt, null)
                .set(CopywritingRow::getSubmitState, "PENDING").set(CopywritingRow::getFailureReason, null));
    }

    public void edit(long run, long batch, long id, String text, String previous) {
        var row = lock(run, batch, id);
        editable(row);
        if (text == null || text.isBlank() || text.length() > 4000) throw new ResponseStatusException(BAD_REQUEST, "请填写 1–4000 字的文案");
        if (!Objects.equals(previous, row.getGeneratedText())) throw new ResponseStatusException(CONFLICT, "文案已更新，请刷新后编辑");
        if ("NEED_INFO".equals(row.getCheckState())) throw new ResponseStatusException(CONFLICT, CopywritingRules.NEED_INFO);
        saveDraft(row, text.strip(), "PENDING", null);
    }

    public void supplement(long run, long batch, long id, String facts, String source) {
        var row = lock(run, batch, id);
        editable(row);
        if (!"NEED_INFO".equals(row.getCheckState()) || row.getGeneratedText() != null) {
            throw new ResponseStatusException(CONFLICT, "仅可补充待提供资料的原行，请刷新状态");
        }
        if (facts == null || facts.length() > 1000 || CopywritingRules.needsInfo(facts)
                || source == null || source.isBlank() || source.length() > 500) {
            throw new ResponseStatusException(BAD_REQUEST, "请填写具体的面料事实和资料来源");
        }
        supplements.add(id, facts.strip(), source.strip());
        saveDraft(row, null, "PENDING", "已补充客户资料，请生成或填写文案");
    }

    public void generate(long run, long batch, long id) {
        var row = lock(run, batch, id);
        editable(row);
        if (row.getGeneratedText() != null || "NEED_INFO".equals(row.getCheckState())) return;
        String evidence = supplements.evidence(id, row.getOriginalText());
        String candidate;
        try {
            candidate = rules.generate(run, evidence, row.getRowNo(), batch, null, null);
        } catch (RuntimeException e) {
            saveDraft(row, null, "FAIL", CopywritingRules.modelFailure(e));
            return;
        }
        if ("NEED_INFO".equalsIgnoreCase(candidate)) {
            saveDraft(row, null, "NEED_INFO", CopywritingRules.NEED_INFO);
            return;
        }
        saveDraft(row, candidate, "PENDING", null);
    }

    public String revise(long run, long batch, long id, String previous) {
        var row = lock(run, batch, id);
        editable(row);
        if (!"FAIL".equals(row.getCheckState()) || previous == null || !previous.equals(row.getGeneratedText())) {
            throw new ResponseStatusException(CONFLICT, "仅可修订当前未通过的文案，请刷新状态");
        }
        String evidence = supplements.evidence(id, row.getOriginalText());
        String suggestion;
        try {
            suggestion = rules.generate(run, evidence, row.getRowNo(), batch, previous, Objects.toString(row.getCheckNote(), ""));
        } catch (RuntimeException e) {
            throw new ResponseStatusException(BAD_GATEWAY, CopywritingRules.modelFailure(e));
        }
        if ("NEED_INFO".equalsIgnoreCase(suggestion)) throw new ResponseStatusException(CONFLICT, CopywritingRules.NEED_INFO);
        return suggestion;
    }

    public void check(long run, long batch, long id) {
        var row = lock(run, batch, id);
        editable(row);
        if ("NEED_INFO".equals(row.getCheckState())) return;
        if (row.getAuthorizedAt() != null) throw new ResponseStatusException(CONFLICT, "文案已授权，请刷新状态");
        var verdict = rules.check(run, supplements.evidence(id, row.getOriginalText()), row.getGeneratedText());
        saveDraft(row, row.getGeneratedText(), verdict.state(), verdict.note());
    }

    public void authorize(long run, long batch, String reviewer, Map<Long,String> selection) {
        if (reviewer == null || reviewer.isBlank() || reviewer.length() > 100 || selection == null || selection.isEmpty()) {
            throw new ResponseStatusException(BAD_REQUEST, "请选择已校验的行并填写授权人");
        }
        for (Long id : selection.keySet().stream().sorted().toList()) {
            var row = lock(run, batch, id);
            editable(row);
            if (row.getAuthorizedAt() != null || !"PASS".equals(row.getCheckState()) || !Objects.equals(row.getGeneratedText(), selection.get(id))) {
                throw new ResponseStatusException(CONFLICT, "第 " + row.getRowNo() + " 行已变更或尚未通过校验");
            }
            rows.update(Wrappers.<CopywritingRow>lambdaUpdate().eq(CopywritingRow::getId, id)
                    .set(CopywritingRow::getAuthorizedBy, reviewer.strip()).set(CopywritingRow::getAuthorizedAt, LocalDateTime.now()));
        }
    }

    public String receive(long run, long batch, long id, String text) {
        var row = lock(run, batch, id);
        if (!"PASS".equals(row.getCheckState()) || row.getAuthorizedAt() == null || row.getAuthorizedBy() == null) {
            throw new ResponseStatusException(FORBIDDEN, "仅可提交校验通过且获授权的文案");
        }
        if (!Objects.equals(text, row.getGeneratedText())) throw new ResponseStatusException(CONFLICT, "填报内容与授权文案不符");
        var receipt = receipts.selectOne(Wrappers.<SubmissionReceipt>lambdaQuery().eq(SubmissionReceipt::getRowId, id).last("FOR UPDATE"));
        if (receipt != null) return receipt.getId().toString();
        receipt = new SubmissionReceipt();
        receipt.setRowId(id);
        receipt.setSubmittedText(text);
        receipts.insert(receipt);
        rows.update(Wrappers.<CopywritingRow>lambdaUpdate().eq(CopywritingRow::getId, id)
                .set(CopywritingRow::getSubmitState, "SUCCESS").set(CopywritingRow::getFailureReason, null));
        return receipt.getId().toString();
    }

    public void recordFailure(long run, long batch, CopywritingBatches.Line attempted, String reason) {
        var row = lock(run, batch, Long.parseLong(attempted.id()));
        if (row.getAuthorizedAt() != null && Objects.equals(row.getAuthorizedAt(), attempted.authorizedAt())
                && Objects.equals(row.getGeneratedText(), attempted.generatedText()) && !"SUCCESS".equals(row.getSubmitState())) {
            rows.update(Wrappers.<CopywritingRow>lambdaUpdate().eq(CopywritingRow::getId, row.getId())
                    .set(CopywritingRow::getSubmitState, "FAILED").set(CopywritingRow::getFailureReason, reason));
        }
    }
}

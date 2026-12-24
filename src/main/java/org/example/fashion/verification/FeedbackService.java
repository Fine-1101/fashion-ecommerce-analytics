package org.example.fashion.verification;

import java.time.LocalDateTime;
import java.util.List;
import org.example.fashion.document.DocumentService;
import org.example.fashion.verification.entity.*;
import org.example.fashion.verification.mapper.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static com.baomidou.mybatisplus.core.toolkit.Wrappers.lambdaQuery;
import static org.example.fashion.verification.VerificationServiceImpl.*;

@Service
public class FeedbackService {
    private final FeedbackMapper feedback;
    private final FeedbackRequirementMapper links;
    private final VerificationServiceImpl verification;
    private final DocumentService documents;
    private final TraceService trace;

    public FeedbackService(FeedbackMapper feedback, FeedbackRequirementMapper links,
            VerificationServiceImpl verification, DocumentService documents, TraceService trace) {
        this.feedback = feedback;
        this.links = links;
        this.verification = verification;
        this.documents = documents;
        this.trace = trace;
    }

    public record Input(String rawFeedback, String facts, String hypothesis, String changeNote,
                        List<Long> requirementIds) {}

    public List<Feedback> list(Long versionId) {
        return feedback.selectList(lambdaQuery(Feedback.class).eq(Feedback::getVersionId, versionId)
                .orderByAsc(Feedback::getId));
    }

    @Transactional
    public Feedback create(Long versionId, Input input) {
        var original = verification.approved(versionId);
        var ids = original.requirements().stream().map(r -> r.requirementId()).toList();
        if (input.requirementIds() == null || input.requirementIds().isEmpty()
                || !ids.containsAll(input.requirementIds())) throw error(400, "请关联原版本的受影响需求");
        var row = new Feedback();
        row.setVersionId(versionId);
        row.setRawFeedback(required(input.rawFeedback(), "原始反馈"));
        row.setFacts(input.facts());
        row.setHypothesis(input.hypothesis());
        row.setChangeNote(required(input.changeNote(), "变更建议"));
        row.setState("PENDING_REVIEW");
        feedback.insert(row);
        for (Long id : input.requirementIds().stream().distinct().toList()) {
            var link = new FeedbackRequirement();
            link.setFeedbackId(row.getId());
            link.setRequirementId(id);
            links.insert(link);
        }
        return row;
    }

    public record Decision(String reviewer, boolean approved, Long newVersionId) {}

    @Transactional
    public Feedback decide(Long id, Decision input) {
        var row = feedback.selectById(id);
        if (row == null) throw error(404, "反馈不存在");
        if (!"PENDING_REVIEW".equals(row.getState())) throw error(409, "反馈已处理");
        row.setApprovedBy(required(input.reviewer(), "审核人"));
        if (input.approved()) {
            if (input.newVersionId() != null) {
                row.setNewVersionId(approvedChild(row, input.newVersionId()));
            }
            row.setState("APPROVED");
        } else {
            row.setState("RETURNED");
        }
        row.setApprovedAt(LocalDateTime.now(java.time.ZoneId.of("Asia/Shanghai"))
                .truncatedTo(java.time.temporal.ChronoUnit.MILLIS));
        int updated = feedback.update(row, lambdaQuery(Feedback.class).eq(Feedback::getId, id)
                .eq(Feedback::getState, "PENDING_REVIEW"));
        if (updated != 1) throw error(409, "反馈已由其他操作处理");
        return row;
    }

    @Transactional
    public Feedback associateVersion(Long id, Long newVersionId) {
        var row = feedback.selectById(id);
        if (row == null) throw error(404, "反馈不存在");
        if (!"APPROVED".equals(row.getState())) throw error(409, "请先由人工批准变更");
        if (row.getNewVersionId() != null) {
            if (row.getNewVersionId().equals(newVersionId)) return row;
            throw error(409, "本反馈已经关联其他新版本");
        }
        row.setNewVersionId(approvedChild(row, newVersionId));
        int updated = feedback.update(row, lambdaQuery(Feedback.class).eq(Feedback::getId, id)
                .eq(Feedback::getState, "APPROVED").isNull(Feedback::getNewVersionId));
        if (updated != 1) throw error(409, "反馈已由其他操作关联版本，请刷新");
        return row;
    }

    private Long approvedChild(Feedback original, Long newVersionId) {
        var newer = verification.approved(newVersionId);
        var older = verification.approved(original.getVersionId());
        if (!original.getVersionId().equals(newer.parentId()) || !older.runId().equals(newer.runId())) {
            throw error(409, "新版本必须由 B 提供，属于同一任务且基于原版本批准");
        }
        return newer.versionId();
    }

    public record RequirementChange(String code,
            org.example.fashion.requirement.dto.RequirementView before,
            org.example.fashion.requirement.dto.RequirementView after) {}

    public record Impact(Feedback feedback, List<org.example.fashion.verification.dto.TraceRow> affected,
                         List<String> differences, VerificationServiceImpl.Status regression,
                         List<RequirementChange> comparison) {}

    public Impact impact(Long id) {
        var row = feedback.selectById(id);
        if (row == null) throw error(404, "反馈不存在");
        var affected = links.selectList(lambdaQuery(FeedbackRequirement.class)
                .eq(FeedbackRequirement::getFeedbackId, id)).stream()
                .flatMap(l -> trace.find(row.getVersionId(), l.getRequirementId(), null, null).stream()).toList();
        var differences = new java.util.ArrayList<String>();
        var comparison = new java.util.ArrayList<RequirementChange>();
        if (row.getNewVersionId() != null) {
            var older = verification.approved(row.getVersionId());
            var newer = verification.approved(row.getNewVersionId());
            for (var item : older.requirements()) {
                var changed = newer.requirements().stream().filter(r -> item.code().equals(r.code())).findFirst();
                if (changed.isEmpty()) {
                    differences.add("删除 " + item.code());
                    comparison.add(new RequirementChange(item.code(), item, null));
                }
                else if (!meaning(item).equals(meaning(changed.get()))) {
                    differences.add("修改 " + item.code() + "，请重新验证验收标准");
                    comparison.add(new RequirementChange(item.code(), item, changed.get()));
                }
            }
            for (var item : newer.requirements()) {
                if (older.requirements().stream().noneMatch(r -> item.code().equals(r.code()))) {
                    differences.add("新增 " + item.code());
                    comparison.add(new RequirementChange(item.code(), null, item));
                }
            }
        }
        return new Impact(row, affected, differences,
                row.getNewVersionId() == null ? null : verification.status(row.getNewVersionId()), comparison);
    }

    @Transactional
    public List<org.example.fashion.document.dto.ExportView> regenerate(Long id, List<String> types) {
        var row = feedback.selectById(id);
        if (row == null) throw error(404, "反馈不存在");
        if (!"APPROVED".equals(row.getState()) || row.getNewVersionId() == null) {
            throw error(409, "请先批准反馈并关联新批准版本");
        }
        return documents.generate(row.getNewVersionId(), types);
    }
    private List<Object> meaning(org.example.fashion.requirement.dto.RequirementView item) {
        return java.util.Arrays.asList(item.code(), item.kind(), item.actor(), item.description(),
                item.goal(), item.scenario(), item.modelExplanation(), item.constraintsText(),
                item.flowJson(), item.qualityJson(), item.impact(), item.priority(), item.priorityReason(),
                item.acceptance(), item.reviewState(), item.sources());
    }

}

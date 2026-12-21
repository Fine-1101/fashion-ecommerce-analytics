package org.example.fashion.requirement;

import java.util.List;
import java.util.Map;

/**
 * W04–W06 中由模型返回、经校验后的结构。供 RequirementService 和解析器共用。
 * chunkIds 引用本次提示中出现的片段编号，入库时映射为实际 chunkId。
 */
public final class DraftModel {
    private DraftModel() {}

    public record Source(List<Long> chunkIds, String quote) {}

    public record RequirementDraft(
            String code,
            String kind,
            String actor,
            String description,
            String goal,
            String scenario,
            String modelExplanation,
            String constraintsText,
            Map<String, Object> flow,
            Map<String, Object> quality,
            String impact,
            String acceptance,
            List<Source> sources) {}

    public record Extraction(
            String scopeNote,
            List<RequirementDraft> requirements,
            List<RelationDraft> relations,
            List<IssueDraft> issues) {}

    public record RelationDraft(String fromCode, String toCode, String relationType) {}

    public record IssueDraft(
            String issueType,
            String description,
            String evidence,
            String confidenceBasis,
            String impact,
            String optionsText,
            List<Integer> indexes) {}

    public record IssueReply(String state, String reply, List<String> requirementCodes, String optionsText) {}

    public record Priority(String code, String priority, String reason) {}

    public record Plan(
            List<Priority> priorities,
            String scopeNote,
            String actor,
            String goal,
            String scenario,
            String constraintsText,
            String impact,
            String acceptance) {}
}

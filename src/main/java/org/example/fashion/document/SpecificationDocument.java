package org.example.fashion.document;

import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.example.fashion.requirement.dto.RequirementView;
import org.example.fashion.requirement.dto.VersionView;
import org.example.fashion.verification.dto.CaseView;

final class SpecificationDocument {
    private final XWPFDocument document;
    private final VersionView version;
    private final List<CaseView> cases;
    private final Map<Long, List<String>> locations = new LinkedHashMap<>();

    private SpecificationDocument(XWPFDocument document, VersionView version, List<CaseView> cases) {
        this.document = document;
        this.version = version;
        this.cases = cases;
    }

    static Map<Long, List<String>> write(VersionView version, String type, List<CaseView> cases,
                                         OutputStream output) throws IOException {
        try (var document = new XWPFDocument()) {
            var report = new SpecificationDocument(document, version, cases);
            report.metadata(type);
            switch (type) {
                case "ANALYSIS_REPORT" -> report.analysis();
                case "PRD" -> report.product();
                case "SRS" -> report.specification();
                default -> throw new IllegalArgumentException("未知主文档类型");
            }
            report.pending();
            document.write(output);
            return report.locations;
        }
    }

    private void metadata(String type) {
        String title = switch (type) {
            case "ANALYSIS_REPORT" -> "需求分析报告";
            case "PRD" -> "产品需求文档 PRD";
            default -> "软件需求规格说明书 SRS";
        };
        var paragraph = document.createParagraph();
        paragraph.setStyle("Title");
        paragraph.createRun().setText(title);
        field("版本号", version.versionNo());
        field("版本 ID", version.versionId());
        field("任务 ID", version.runId());
        field("父版本 ID", version.parentId());
        field("批准人", version.approvedBy());
        field("批准时间", version.approvedAt());
        field("批准范围", version.scopeNote());
        heading("发布校验", 1);
        var audit = DocumentChecks.inspect(version, cases);
        field("已确认需求数", audit.confirmed());
        field("功能需求数", audit.functional());
        field("非功能需求数", audit.nonFunctional());
        field("质量属性类别数", audit.qualityCategories());
        field("来源与测试追踪覆盖率", audit.traceCoverage() == null ? "不适用" : audit.traceCoverage());
        if (audit.findings().isEmpty()) field("检查结果", "未发现本检查范围内的缺口");
        for (String finding : audit.findings()) field("待补充", finding);
    }

    private List<RequirementView> confirmed() {
        return version.requirements().stream().filter(r -> "CONFIRMED".equals(r.reviewState())).toList();
    }

    private void analysis() {
        heading("业务问题、目标与涉众", 1);
        for (var item : confirmed()) {
            field(item.code() + " 业务问题", item.description());
            field("涉众", item.actor());
            field("目标", item.goal());
        }
        heading("来源与治理依据", 1);
        field("引用原则", "以下引用和定位来自本批准快照。资料权限、来源版本及治理记录按片段 ID 回查资料模块。");
        for (var item : confirmed()) {
            heading(AnalysisReport.section(item), 2);
            locate(item);
            field("需求分类", item.kind());
            field("角色", item.actor());
            field("业务描述", item.description());
            field("场景", item.scenario());
            field("业务约束", item.constraintsText());
            field("质量要求", item.qualityJson());
            sources(item);
        }
        heading("冲突、遗漏、风险与澄清记录", 1);
        if (version.issues().isEmpty()) field("问题记录", "本快照未提供问题记录");
        for (var issue : version.issues()) {
            heading(issue.issueType() + "（问题 " + issue.issueId() + "）", 2);
            field("问题", issue.description());
            field("证据", issue.evidence());
            field("置信依据", issue.confidenceBasis());
            field("受影响需求 ID", issue.requirementIds());
            field("影响", issue.impact());
            field("可选处理", issue.optionsText());
            field("人工答复", issue.reply());
            field("处理状态", issue.state());
        }
        heading("优先级与取舍依据", 1);
        for (var item : confirmed()) {
            field(item.code(), item.priority());
            field("取舍理由", item.priorityReason());
            field("影响范围", item.impact());
        }
        reviews();
    }

    private void product() {
        heading("产品目标与验收指标", 1);
        for (var item : confirmed()) {
            field(item.code() + " 用户目标", item.goal());
            field("验收指标", item.acceptance());
        }
        heading("首版范围与后续版本", 1);
        for (var item : confirmed()) {
            field(item.code() + " 范围", item.priority());
            field("规划依据", item.priorityReason());
        }
        heading("用户故事与业务交互", 1);
        for (var item : confirmed()) {
            heading(AnalysisReport.section(item), 2);
            locate(item);
            field("用户角色", item.actor());
            field("用户故事", item.description());
            field("用户价值", item.goal());
            field("使用场景", item.scenario());
            heading("业务流程、页面按钮与交互异常", 3);
            field("批准流程", item.flowJson());
            field("约束与限制", item.constraintsText());
            field("验收标准", item.acceptance());
            tests(item);
            sources(item);
        }
        heading("依赖与业务关系", 1);
        relations();
    }

    private void specification() {
        for (String kind : List.of("FUNCTIONAL", "NON_FUNCTIONAL", "BUSINESS_RULE", "OTHER")) {
            heading(switch (kind) {
                case "FUNCTIONAL" -> "功能需求规格";
                case "NON_FUNCTIONAL" -> "非功能需求与测量方法";
                case "BUSINESS_RULE" -> "业务规则";
                default -> "其他需求";
            }, 1);
            for (var item : confirmed()) {
                if (!kind.equals(item.kind())) continue;
                heading(AnalysisReport.section(item), 2);
                locate(item);
                field("角色与权限", item.actor());
                field("需求陈述", item.description());
                field("适用场景", item.scenario());
                heading("输入输出、前后置条件与异常处理", 3);
                field("流程与接口数据", item.flowJson());
                field("业务规则和权限约束", item.constraintsText());
                field("质量条件、指标、阈值及测法", item.qualityJson());
                field("优先级", item.priority());
                field("验收条件", item.acceptance());
                tests(item);
                sources(item);
            }
        }
        heading("接口、数据与依赖关系", 1);
        relations();
    }

    private void pending() {
        heading("待确认与退回事项", 1);
        var pending = version.requirements().stream()
                .filter(r -> !"CONFIRMED".equals(r.reviewState())).toList();
        if (pending.isEmpty()) field("需求状态", "本快照没有待确认或退回的需求");
        for (var item : pending) {
            heading(AnalysisReport.section(item), 2);
            locate(item);
            field("状态", item.reviewState());
            field("候选内容", item.description());
            field("模型解释", item.modelExplanation());
            sources(item);
        }
        field("未提供信息", "正文中标为待补充的信息需由业务审核确认。新增或修改需求应建立新的批准版本。");
    }

    private void sources(RequirementView item) {
        if (item.sources().isEmpty()) field("证据", "缺来源");
        for (var source : item.sources()) {
            field("原文片段 ID", source.chunkId());
            field("原文引用", source.quoteText());
            field("来源定位", source.locator());
        }
    }

    private void tests(RequirementView item) {
        boolean found = false;
        for (var test : cases) {
            for (var mapping : test.mappings()) {
                if (!item.requirementId().equals(mapping.requirementId())) continue;
                found = true;
                field("测试编号与 ID", test.code() + "（" + test.caseId() + "）");
                field("验收编号", mapping.acceptanceCode());
                field("对应标准", mapping.criterion());
                field("前置条件", test.preconditionText());
                field("测试输入", test.inputText());
                field("执行步骤", test.steps());
                field("预期结果", test.expected());
            }
        }
        if (!found) field("测试映射", "缺测试");
    }

    private void relations() {
        if (version.relations().isEmpty()) field("关系", "本快照未提供关系记录");
        for (var relation : version.relations()) {
            field("关系", code(relation.fromId()) + " → " + code(relation.toId()));
            field("关系类型", relation.relationType());
        }
    }

    private String code(Long id) {
        return version.requirements().stream().filter(r -> id.equals(r.requirementId()))
                .map(r -> r.code() + "（记录 " + id + "）").findFirst().orElse("缺失记录 " + id);
    }

    private void reviews() {
        heading("人工审核记录", 1);
        if (version.reviews().isEmpty()) field("审核明细", "本快照未提供逐次审核记录");
        for (var review : version.reviews()) {
            field("审核人", review.reviewer());
            field("审核决定", review.decision());
            field("意见", review.note());
            field("修订差异", review.changesJson());
        }
    }

    private void locate(RequirementView item) {
        locations.computeIfAbsent(item.requirementId(), key -> new ArrayList<>()).add(AnalysisReport.section(item));
    }

    private void heading(String text, int level) {
        var paragraph = document.createParagraph();
        paragraph.setStyle("Heading" + level);
        var run = paragraph.createRun();
        run.setFontFamily("宋体");
        run.setBold(true);
        run.setFontSize(level == 1 ? 15 : 12);
        run.setText(text);
    }

    private void field(String label, Object value) {
        if (value instanceof Map<?, ?> map) {
            heading(label, 3);
            if (map.isEmpty()) field("内容", "待补充");
            map.forEach((key, child) -> field(String.valueOf(key), child));
        } else if (value instanceof Iterable<?> list) {
            heading(label, 3);
            boolean any = false;
            for (Object child : list) {
                any = true;
                field("条目", child);
            }
            if (!any) field("内容", "待补充");
        } else {
            String text = value == null || value.toString().isBlank() ? "待补充" : value.toString();
            var paragraph = document.createParagraph();
            var run = paragraph.createRun();
            run.setFontFamily("宋体");
            run.setFontSize(11);
            run.setText(label + "：" + text);
        }
    }
}

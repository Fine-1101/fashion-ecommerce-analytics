package org.example.fashion.document;

import java.io.OutputStream;
import java.io.IOException;
import java.util.List;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.example.fashion.requirement.dto.VersionView;
import org.example.fashion.verification.dto.CaseView;

final class SpecificationDocument {
    static void write(VersionView version, String type, List<CaseView> cases, OutputStream output) throws IOException {
        try (var doc = new XWPFDocument()) {
            title(doc, "PRD".equals(type) ? "产品需求文档 PRD" : "软件需求规格说明书 SRS");
            line(doc, "版本", version.versionNo() + " / " + version.versionId());
            line(doc, "批准", version.approvedBy() + " / " + version.approvedAt());
            line(doc, "产品范围", version.scopeNote());
            var audit = DocumentChecks.inspect(version, cases);
            line(doc, "发布校验", audit);
            title(doc, "业务目标与范围");
            line(doc, "目标", "服务服装电商内容生产，具体业务目标、流程和验收以本批准快照为准。");
            for (var r : version.requirements()) {
                title(doc, AnalysisReport.section(r));
                line(doc, "确认状态", r.reviewState());
                line(doc, "类型", r.kind());
                line(doc, "用户角色", r.actor());
                line(doc, "需求", r.description());
                line(doc, "用户目标与指标", r.goal());
                line(doc, "用户场景", r.scenario());
                line(doc, "输入输出、前后置与异常流程", r.flowJson());
                line(doc, "质量条件、指标、阈值及测法", r.qualityJson());
                line(doc, "业务规则、权限与约束", r.constraintsText());
                line(doc, "首版及后续范围", r.priority());
                line(doc, "取舍依据", r.priorityReason());
                line(doc, "验收标准", r.acceptance());
                for (var source : r.sources()) {
                    line(doc, "原文", source.quoteText());
                    line(doc, "定位", source.locator());
                }
                for (var test : cases) {
                    for (var mapping : test.mappings()) {
                        if (r.requirementId().equals(mapping.requirementId())) {
                            line(doc, "测试映射", test.code() + " / " + mapping.acceptanceCode() + " / " + mapping.criterion());
                            line(doc, "测试输入", test.inputText());
                            line(doc, "测试预期", test.expected());
                        }
                    }
                }
            }
            title(doc, "依赖与接口关系");
            for (var relation : version.relations()) line(doc, "关系", relation);
            title(doc, "未确认及待补充信息");
            line(doc, "说明", "未提供的页面按钮、接口、数据权限或质量阈值需由业务审核确认，空字段不推定为已有约束。");
            for (var issue : version.issues()) line(doc, issue.issueType(), issue.description() + " / " + issue.state());
            doc.write(output);
        }
    }

    private static void title(XWPFDocument doc, String text) {
        var run = doc.createParagraph().createRun();
        run.setBold(true);
        run.setFontSize(15);
        run.setText(text);
    }

    private static void line(XWPFDocument doc, String label, Object value) {
        if (value != null && !value.toString().isBlank()) {
            doc.createParagraph().createRun().setText(label + "：" + value);
        }
    }
}

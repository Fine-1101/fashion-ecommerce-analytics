package org.example.fashion.document;

import java.io.IOException;
import java.io.OutputStream;
import java.util.List;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.example.fashion.requirement.dto.RequirementView;
import org.example.fashion.requirement.dto.VersionView;

final class AnalysisReport {
    static String section(RequirementView item) {
        return "需求 " + item.code() + "（记录 " + item.requirementId() + "）";
    }

    static void write(VersionView version, OutputStream output) throws IOException {
        try (var doc = new XWPFDocument()) {
            heading(doc, "需求分析报告");
            field(doc, "批准版本", version.versionNo() + "（ID " + version.versionId() + "）");
            field(doc, "审核人", version.approvedBy());
            field(doc, "批准时间", version.approvedAt());
            field(doc, "业务范围", version.scopeNote());
            field(doc, "来源与治理", "本报告保留批准快照中的原文引用和定位。资料授权及治理过程请按片段定位查阅原资料记录。");
            for (boolean confirmed : List.of(true, false)) {
                heading(doc, confirmed ? "已确认需求" : "待确认及退回事项");
                for (var item : version.requirements()) {
                    if (confirmed != "CONFIRMED".equals(item.reviewState())) continue;
                    heading(doc, section(item));
                    field(doc, "分类", item.kind());
                    field(doc, "涉众", item.actor());
                    field(doc, "业务问题与需求", item.description());
                    field(doc, "目标", item.goal());
                    field(doc, "场景", item.scenario());
                    field(doc, "约束", item.constraintsText());
                    field(doc, "影响", item.impact());
                    field(doc, "优先级", item.priority());
                    field(doc, "取舍依据", item.priorityReason());
                    field(doc, "验收标准", item.acceptance());
                    field(doc, "审核状态", item.reviewState());
                    if (item.sources().isEmpty()) field(doc, "证据", "缺来源");
                    for (var source : item.sources()) {
                        field(doc, "原文片段 " + source.chunkId(), source.quoteText());
                        field(doc, "来源定位", source.locator());
                    }
                }
            }
            heading(doc, "冲突、遗漏、风险与澄清记录");
            if (version.issues().isEmpty()) field(doc, "问题记录", "快照未提供");
            for (var issue : version.issues()) {
                field(doc, issue.issueType(), issue.description());
                field(doc, "证据", issue.evidence());
                field(doc, "影响", issue.impact());
                field(doc, "选项", issue.optionsText());
                field(doc, "澄清回复", issue.reply());
                field(doc, "处理状态", issue.state());
            }
            heading(doc, "审核与取舍记录");
            if (version.reviews().isEmpty()) field(doc, "审核记录", "快照未提供");
            for (var review : version.reviews()) {
                field(doc, "审核人", review.reviewer());
                field(doc, "决定", review.decision());
                field(doc, "意见", review.note());
                field(doc, "变更", review.changesJson());
            }
            doc.write(output);
        }
    }

    private static void heading(XWPFDocument doc, String value) {
        var run = doc.createParagraph().createRun();
        run.setBold(true);
        run.setFontSize(15);
        run.setText(value);
    }

    private static void field(XWPFDocument doc, String label, Object value) {
        if (value != null && !value.toString().isBlank()) {
            doc.createParagraph().createRun().setText(label + "：" + value);
        }
    }
}

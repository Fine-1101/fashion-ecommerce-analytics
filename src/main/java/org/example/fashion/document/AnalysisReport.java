package org.example.fashion.document;

import org.example.fashion.requirement.dto.RequirementView;

final class AnalysisReport {
    private AnalysisReport() {}

    static String section(RequirementView item) {
        return "需求 " + item.code() + "（记录 " + item.requirementId() + "）";
    }
}

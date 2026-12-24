package org.example.fashion.document;

import java.util.List;
import java.util.ArrayList;
import org.example.fashion.requirement.dto.VersionView;
import org.example.fashion.verification.dto.CaseView;

final class DocumentChecks {
    record Audit(long confirmed, long functional, long nonFunctional, long qualityCategories,
                 Double traceCoverage, List<String> findings) {}

    static Audit inspect(VersionView version, List<CaseView> tests) {
        var confirmed = version.requirements().stream().filter(r -> "CONFIRMED".equals(r.reviewState())).toList();
        long functional = confirmed.stream().filter(r -> "FUNCTIONAL".equals(r.kind())).count();
        var quality = confirmed.stream().filter(r -> "NON_FUNCTIONAL".equals(r.kind())).toList();
        long categories = quality.stream().filter(r -> r.qualityJson() != null)
                 .map(r -> r.qualityJson().get("attribute")).filter(java.util.Objects::nonNull)
                .map(value -> value.toString().trim()).filter(value -> !value.isEmpty()).distinct().count();
        var findings = new ArrayList<String>();
        if (confirmed.size() < 20) findings.add("已确认需求少于20条");
        if (functional < 10) findings.add("功能需求少于10条");
        if (quality.size() < 5) findings.add("非功能需求少于5条");
        if (categories < 3) findings.add("质量属性类别少于3类，请核对 qualityJson.attribute");
        long covered = 0;
        for (var r : confirmed) {
            boolean mapped = tests.stream().anyMatch(t -> t.mappings().stream()
                    .anyMatch(m -> r.requirementId().equals(m.requirementId())));
            if (r.sources().isEmpty()) findings.add(r.code() + " 缺来源");
            if (!mapped) findings.add(r.code() + " 缺测试映射");
            if (r.acceptance() == null || r.acceptance().isBlank()) findings.add(r.code() + " 缺验收标准");
            if (mapped && !r.sources().isEmpty()) covered++;
        }
        for (var r : quality) {
            for (String key : List.of("condition", "metric", "threshold", "method")) {
                Object value = r.qualityJson() == null ? null : r.qualityJson().get(key);
                if (value == null || value.toString().isBlank()) {
                    findings.add(r.code() + " 缺质量字段 qualityJson." + key);
                }
            }
        }
        return new Audit(confirmed.size(), functional, quality.size(), categories,
                confirmed.isEmpty() ? null : (double) covered / confirmed.size(), findings);
    }
}

package org.example.fashion.verification;

import java.util.List;
import java.util.HashSet;
import org.example.fashion.document.ApprovedSnapshots;
import org.example.fashion.requirement.dto.VersionView;
import org.example.fashion.verification.dto.*;
import org.example.fashion.verification.entity.*;
import org.example.fashion.verification.mapper.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import static com.baomidou.mybatisplus.core.toolkit.Wrappers.lambdaQuery;

@Service
public class VerificationServiceImpl {
    private final TestCaseMapper cases;
    private final RequirementTestMapper mappings;
    private final TestResultMapper results;
    private final ApprovedSnapshots snapshots;
    private final FeedbackMapper feedback;

    public VerificationServiceImpl(TestCaseMapper cases, RequirementTestMapper mappings,
            TestResultMapper results, ApprovedSnapshots snapshots, FeedbackMapper feedback) {
        this.cases = cases;
        this.mappings = mappings;
        this.results = results;
        this.snapshots = snapshots;
        this.feedback = feedback;
    }

    public VersionView approved(Long versionId) {
        return snapshots.get(versionId);
    }

    public static ResponseStatusException error(int code, String message) {
        return new ResponseStatusException(HttpStatus.valueOf(code), message);
    }

    public static String required(String value, String name) {
        if (value == null || value.isBlank()) throw error(400, name + "不能为空");
        return value.trim();
    }

    public List<CaseView> getCases(Long versionId) {
        return cases.selectList(lambdaQuery(TestCase.class).eq(TestCase::getVersionId, versionId)
                .orderByAsc(TestCase::getId)).stream().map(c -> new CaseView(c.getId(), c.getVersionId(),
                c.getCode(), c.getPreconditionText(), c.getInputText(), c.getSteps(), c.getExpected(),
                mappings.selectList(lambdaQuery(RequirementTest.class).eq(RequirementTest::getCaseId, c.getId()))
                        .stream().map(m -> new AcceptanceMapping(m.getRequirementId(),
                                m.getAcceptanceCode(), m.getCriterion())).toList())).toList();
    }

    public List<ResultView> getResults(Long versionId) {
        var ids = cases.selectList(lambdaQuery(TestCase.class).eq(TestCase::getVersionId, versionId))
                .stream().map(TestCase::getId).toList();
        if (ids.isEmpty()) return List.of();
        return results.selectList(lambdaQuery(TestResult.class).in(TestResult::getCaseId, ids)
                .orderByAsc(TestResult::getId)).stream().map(this::view).toList();
    }

    private ResultView view(TestResult result) {
        return new ResultView(result.getId(), result.getCaseId(), result.getMethodName(),
                result.getActual(), result.getOutcome(), result.getEvidencePath(), result.getCreatedAt());
    }

    public record CaseInput(String code, String preconditionText, String inputText, String steps,
                            String expected, List<AcceptanceMapping> mappings) {}

    @Transactional
    public CaseView createCase(Long versionId, CaseInput input) {
        var version = approved(versionId);
        if (input.mappings() == null || input.mappings().isEmpty()) throw error(400, "请关联验收标准");
        var allowed = version.requirements().stream().map(r -> r.requirementId()).toList();
        var unique = new HashSet<String>();
        for (var m : input.mappings()) {
            if (m == null || m.requirementId() == null) throw error(400, "请提供有效的需求映射");
            if (!allowed.contains(m.requirementId())) throw error(409, "需求不属于指定版本");
            String key = m.requirementId() + "/" + required(m.acceptanceCode(), "验收编号");
            if (!unique.add(key)) throw error(400, "验收映射重复");
            required(m.criterion(), "验收标准");
        }
        var row = new TestCase();
        row.setVersionId(versionId);
        row.setCode(required(input.code(), "测试编号"));
        row.setPreconditionText(input.preconditionText());
        row.setInputText(required(input.inputText(), "测试输入"));
        row.setSteps(required(input.steps(), "测试步骤"));
        row.setExpected(required(input.expected(), "预期结果"));
        if (cases.selectCount(lambdaQuery(TestCase.class).eq(TestCase::getVersionId, versionId)
                .eq(TestCase::getCode, row.getCode())) > 0) throw error(409, "测试编号已存在");
        cases.insert(row);
        for (var m : input.mappings()) {
            var link = new RequirementTest();
            link.setCaseId(row.getId());
            link.setRequirementId(m.requirementId());
            link.setAcceptanceCode(m.acceptanceCode().trim());
            link.setCriterion(m.criterion().trim());
            mappings.insert(link);
        }
        return getCases(versionId).stream().filter(c -> c.caseId().equals(row.getId())).findFirst().orElseThrow();
    }

    public record ResultInput(String methodName, String actual, String outcome, String evidencePath) {}

    @Transactional
    public ResultView record(Long versionId, Long caseId, ResultInput input) {
        approved(versionId);
        var test = cases.selectById(caseId);
        if (test == null || !versionId.equals(test.getVersionId())) throw error(404, "本版本没有该用例");
        if (input.outcome() == null || !List.of("PASS", "FAIL").contains(input.outcome())) throw error(400, "判定必须为 PASS 或 FAIL");
        var row = new TestResult();
        row.setCaseId(caseId);
        row.setMethodName(required(input.methodName(), "验证方法"));
        row.setActual(required(input.actual(), "实际结果"));
        row.setEvidencePath(required(input.evidencePath(), "执行证据位置"));
        row.setOutcome(input.outcome());
        results.insert(row);
        return view(results.selectById(row.getId()));
    }

    public record Status(List<CaseView> cases, List<ResultView> results, int methodCount,
                         boolean complete, List<String> unresolved, int confirmedRequirements,
                         int tracedRequirements, Double traceCoverage) {}

    public Status status(Long versionId) {
        var version = approved(versionId);
        var tests = getCases(versionId);
        var records = getResults(versionId);
        var missing = new java.util.ArrayList<String>();
        for (var test : tests) {
            var latest = new java.util.LinkedHashMap<String, ResultView>();
            records.stream().filter(r -> r.caseId().equals(test.caseId()))
                    .forEach(r -> latest.put(r.methodName(), r));
            if (latest.isEmpty() || latest.values().stream().anyMatch(r -> !"PASS".equals(r.outcome()))) {
                missing.add(test.code());
            }
        }
        var confirmed = version.requirements().stream()
                .filter(r -> "CONFIRMED".equals(r.reviewState())).toList();
        int covered = 0;
        for (var item : confirmed) {
            boolean mapped = tests.stream().anyMatch(t -> t.mappings().stream()
                    .anyMatch(m -> item.requirementId().equals(m.requirementId())));
            if (!mapped) missing.add(item.code() + " 缺测试映射");
            if (item.sources().isEmpty()) missing.add(item.code() + " 缺来源");
            if (mapped && !item.sources().isEmpty()) covered++;
        }
        version.issues().stream().filter(i -> "OPEN".equals(i.state()))
                .forEach(i -> missing.add("未解决问题 " + i.issueId()));
        feedback.selectList(lambdaQuery(org.example.fashion.verification.entity.Feedback.class)
                .eq(org.example.fashion.verification.entity.Feedback::getVersionId, versionId)
                .in(org.example.fashion.verification.entity.Feedback::getState, List.of("OPEN", "PENDING_REVIEW", "APPROVED")))
                .stream().filter(f -> !"APPROVED".equals(f.getState()) || f.getNewVersionId() == null)
                .forEach(f -> missing.add("待处理反馈 " + f.getId()));
        int methods = (int) records.stream().map(ResultView::methodName).distinct().count();
        return new Status(tests, records, methods,
                !confirmed.isEmpty() && !tests.isEmpty() && methods >= 2 && missing.isEmpty(), missing,
                confirmed.size(), covered, confirmed.isEmpty() ? null : (double) covered / confirmed.size());
    }
}

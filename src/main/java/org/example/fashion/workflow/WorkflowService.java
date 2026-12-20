package org.example.fashion.workflow;

import java.util.List;
import java.util.Map;
import org.example.fashion.material.*;
import org.example.fashion.document.DocumentService;
import org.example.fashion.requirement.RequirementService;
import org.example.fashion.verification.VerificationService;
import org.springframework.beans.factory.ObjectProvider;
import lombok.RequiredArgsConstructor;
import org.example.fashion.common.States;
import org.example.fashion.workflow.entity.WorkflowRun;
import org.example.fashion.workflow.mapper.WorkflowRunMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class WorkflowService {
    private final WorkflowRunMapper runs;
    private final KnowledgeService knowledge;
    private final EvidenceAnswer answers;
    private final ObjectProvider<RequirementSteps> analysis;
    private final ObjectProvider<RequirementService> requirements;
    private final ObjectProvider<DocumentService> documents;
    private final ObjectProvider<VerificationService> verification;
    private static final List<String> TYPES = List.of("ANALYSIS_REPORT","PRD","SRS","REQUIREMENTS",
            "TEST_CASES","TRACE_MATRIX","CHANGE_LOG");

    public WorkflowRun create() {
        var run = new WorkflowRun();
        run.setCurrentStep("W01");
        run.setState(States.Run.READY.name());
        runs.insert(run);
        return run;
    }

    public WorkflowRun get(Long runId) {
        var run = runs.selectById(runId);
        if (run == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "分析任务不存在");
        }
        return run;
    }

    public record StepInput(List<Long> materialIds, String question, Long versionId) {}
    public record Progress(String runId, String currentStep, String state, String versionId, String reason, Object result) {}

    private void save(WorkflowRun run, String step, String state) {
        run.setCurrentStep(step);
        run.setState(state);
        runs.updateById(run);
    }

    public synchronized Progress execute(Long id, String requested, StepInput input) {
        var run = get(id);
        String step = requested == null ? run.getCurrentStep() : requested;
        if (!step.matches("W0[1-8]") || "COMPLETED".equals(run.getState())
                || (!step.equals(run.getCurrentStep()) && (step.compareTo("W03")>0 || run.getCurrentStep().compareTo("W04")>0)))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"请从当前步骤继续");
        Long version = input.versionId();
        Object result = null;
        String reason = null;
        do {
            save(run,step,"RUNNING");
            try {
                switch (step) {
                    case "W01" -> {
                        var rows = knowledge.load(id,input.materialIds());
                        result = rows;
                        if (rows.stream().anyMatch(r -> r.failureReason()!=null)) reason = "请检查导入失败的资料";
                    }
                    case "W02" -> result = knowledge.index(id,input.materialIds());
                    case "W03" -> {
                        if (input.question()==null || input.question().isBlank()) reason = "请输入检索问题";
                        else {
                            var answer = answers.ask(id,input.question());
                            result = answer;
                            if (answer.citations().isEmpty()) reason = answer.answer();
                        }
                    }
                    case "W04","W05","W06" -> {
                        var service = analysis.getIfAvailable();
                        if (service==null) reason = "等待需求模块接入"+step;
                        else if (!step.equals("W04") && version==null) reason = "请提供原草稿版本";
                        else {
                            var draft = service.execute(id,step,version,input.question());
                            if (!id.equals(draft.runId()) || version!=null && !version.equals(draft.versionId()))
                                throw new ResponseStatusException(HttpStatus.CONFLICT,"草稿版本与任务不符");
                            version = draft.versionId();
                            var open = draft.issues().stream().filter(i -> "OPEN".equals(i.state())).toList();
                            result = Map.of("issueIds",open.stream().map(i -> i.issueId().toString()).toList());
                            if ("W05".equals(step) && !open.isEmpty()) reason = open.getFirst().description();
                        }
                    }
                    case "W07","W08" -> {
                        var service = requirements.getIfAvailable();
                        if (service==null || version==null) reason = "等待指定版本批准";
                        else {
                            try {
                                var approved = service.getApprovedVersion(version);
                                if (!id.equals(approved.runId()) || !version.equals(approved.versionId()))
                                    throw new ResponseStatusException(HttpStatus.NOT_FOUND,"版本不属于当前任务");
                            } catch (ResponseStatusException ex) {
                                if (ex.getStatusCode().value()!=409) throw ex;
                                reason = "等待指定版本批准";
                                break;
                            }
                            if ("W07".equals(step)) {
                                var publisher = documents.getIfAvailable();
                                if (publisher==null) reason = "等待文档发布服务接入";
                                else {
                                    var exports = publisher.generate(version,TYPES);
                                    for (var export : exports) {
                                        if (!version.equals(export.versionId()))
                                            throw new ResponseStatusException(HttpStatus.CONFLICT,"发布结果与批准版本不符");
                                    }
                                    result = exports.stream().map(e -> Map.of(
                                            "documentId",e.documentId().toString(),"versionId",e.versionId().toString(),
                                            "docType",e.docType(),"previewUrl",e.previewUrl(),"downloadUrl",e.downloadUrl())).toList();
                                    if (!exports.stream().map(e -> e.docType()).toList().containsAll(TYPES))
                                        reason = "等待全部文档发布";
                                }
                            } else {
                                var tests = verification.getIfAvailable();
                                if (tests==null) reason = "等待验证服务接入";
                                else {
                                    var results = tests.getResults(version);
                                    result = results.stream().map(r -> Map.of(
                                            "resultId",r.resultId().toString(),"caseId",r.caseId().toString(),
                                            "outcome",r.outcome())).toList();
                                    if (results.isEmpty()) reason = "待执行实测";
                                }
                            }
                        }
                    }
                }
            } catch (RuntimeException e) {
                save(run,step,"FAILED");
                throw e;
            }
            if (reason!=null) save(run,step,"WAITING_CONFIRMATION");
            else if ("W08".equals(step)) save(run,step,"COMPLETED");
            else {
                step = "W0"+(step.charAt(2)-'0'+1);
                save(run,step,"READY");
            }
        } while (requested==null && "READY".equals(run.getState()));
        return new Progress(id.toString(),step,run.getState(),version==null ? null : version.toString(),reason,result);
    }
}

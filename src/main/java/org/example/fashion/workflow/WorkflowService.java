package org.example.fashion.workflow;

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
}

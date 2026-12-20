package org.example.fashion.workflow;

import lombok.RequiredArgsConstructor;
import org.example.fashion.common.ApiResponse;
import org.example.fashion.workflow.entity.WorkflowRun;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/runs")
@RequiredArgsConstructor
public class WorkflowController {
    private final WorkflowService workflow;

    public record RunView(String runId, String currentStep, String state) {
        static RunView of(WorkflowRun run) {
            return new RunView(run.getId().toString(), run.getCurrentStep(), run.getState());
        }
    }

    @PostMapping
    public ApiResponse<RunView> create() {
        return ApiResponse.ok(RunView.of(workflow.create()));
    }

    @GetMapping("/{runId}")
    public ApiResponse<RunView> get(@PathVariable Long runId) {
        return ApiResponse.ok(RunView.of(workflow.get(runId)));
    }
}

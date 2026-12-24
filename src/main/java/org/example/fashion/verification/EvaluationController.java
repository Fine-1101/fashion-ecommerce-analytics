package org.example.fashion.verification;

import java.util.List;
import org.example.fashion.common.ApiResponse;
import org.example.fashion.verification.entity.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class EvaluationController {
    private final EvaluationService evaluation;

    public EvaluationController(EvaluationService evaluation) {
        this.evaluation = evaluation;
    }

    @GetMapping("/runs/{runId}/evaluation")
    public ApiResponse<List<EvaluationService.SampleView>> list(@PathVariable Long runId) {
        return ApiResponse.ok(evaluation.list(runId));
    }

    @PostMapping("/runs/{runId}/evaluation")
    public ApiResponse<EvaluationSample> create(@PathVariable Long runId,
            @RequestBody EvaluationService.SampleInput input) {
        return ApiResponse.ok(evaluation.create(runId, input));
    }

    public record ExecuteInput(String strategy, int roundNo) {}

    @PostMapping("/evaluation/samples/{id}/execute")
    public ApiResponse<EvaluationResult> execute(@PathVariable Long id, @RequestBody ExecuteInput input) {
        return ApiResponse.ok(evaluation.execute(id, input.strategy(), input.roundNo()));
    }

    @PostMapping("/evaluation/results/{id}/review")
    public ApiResponse<EvaluationResult> review(@PathVariable Long id, @RequestBody EvaluationService.Review input) {
        return ApiResponse.ok(evaluation.review(id, input));
    }

    @GetMapping("/runs/{runId}/evaluation/metrics")
    public ApiResponse<List<EvaluationService.Metric>> metrics(@PathVariable Long runId, @RequestParam int roundNo) {
        return ApiResponse.ok(evaluation.metrics(runId, roundNo));
    }
}

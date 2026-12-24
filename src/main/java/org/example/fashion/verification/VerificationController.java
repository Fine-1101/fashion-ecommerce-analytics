package org.example.fashion.verification;

import java.util.List;
import org.example.fashion.common.ApiResponse;
import org.example.fashion.verification.dto.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/versions/{versionId}")
public class VerificationController {
    private final VerificationServiceImpl verification;
    private final TraceService trace;

    public VerificationController(VerificationServiceImpl verification, TraceService trace) {
        this.verification = verification;
        this.trace = trace;
    }

    @GetMapping("/trace")
    public ApiResponse<List<TraceRow>> trace(@PathVariable Long versionId,
            @RequestParam(required = false) Long requirementId,
            @RequestParam(required = false) Long caseId, @RequestParam(required = false) Long chunkId) {
        return ApiResponse.ok(trace.find(versionId, requirementId, caseId, chunkId));
    }

    @GetMapping("/verification")
    public ApiResponse<VerificationServiceImpl.Status> status(@PathVariable Long versionId) {
        return ApiResponse.ok(verification.status(versionId));
    }

    @PostMapping("/cases")
    public ApiResponse<CaseView> create(@PathVariable Long versionId,
            @RequestBody VerificationServiceImpl.CaseInput input) {
        return ApiResponse.ok(verification.createCase(versionId, input));
    }

    @PostMapping("/cases/{caseId}/results")
    public ApiResponse<ResultView> record(@PathVariable Long versionId, @PathVariable Long caseId,
            @RequestBody VerificationServiceImpl.ResultInput input) {
        return ApiResponse.ok(verification.record(versionId, caseId, input));
    }
}

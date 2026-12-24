package org.example.fashion.verification;

import java.util.List;
import org.example.fashion.common.ApiResponse;
import org.example.fashion.document.dto.ExportView;
import org.example.fashion.verification.entity.Feedback;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class FeedbackController {
    private final FeedbackService feedback;

    public FeedbackController(FeedbackService feedback) {
        this.feedback = feedback;
    }

    @GetMapping("/versions/{versionId}/feedback")
    public ApiResponse<List<Feedback>> list(@PathVariable Long versionId) {
        return ApiResponse.ok(feedback.list(versionId));
    }

    @PostMapping("/versions/{versionId}/feedback")
    public ApiResponse<Feedback> create(@PathVariable Long versionId, @RequestBody FeedbackService.Input input) {
        return ApiResponse.ok(feedback.create(versionId, input));
    }

    @PostMapping("/feedback/{id}/decision")
    public ApiResponse<Feedback> decide(@PathVariable Long id, @RequestBody FeedbackService.Decision input) {
        return ApiResponse.ok(feedback.decide(id, input));
    }

    public record VersionInput(Long newVersionId) {}

    @PostMapping("/feedback/{id}/version")
    public ApiResponse<Feedback> associateVersion(@PathVariable Long id, @RequestBody VersionInput input) {
        return ApiResponse.ok(feedback.associateVersion(id, input.newVersionId()));
    }

    @GetMapping("/feedback/{id}/impact")
    public ApiResponse<FeedbackService.Impact> impact(@PathVariable Long id) {
        return ApiResponse.ok(feedback.impact(id));
    }

    public record GenerateInput(List<String> types) {}

    @PostMapping("/feedback/{id}/documents")
    public ApiResponse<List<ExportView>> regenerate(@PathVariable Long id, @RequestBody GenerateInput input) {
        return ApiResponse.ok(feedback.regenerate(id, input.types()));
    }
}

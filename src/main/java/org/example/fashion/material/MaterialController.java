package org.example.fashion.material;

import lombok.RequiredArgsConstructor;
import org.example.fashion.common.ApiResponse;
import org.example.fashion.common.PageResult;
import org.example.fashion.material.dto.MaterialView;
import org.example.fashion.material.dto.TextMaterial;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/runs/{runId}/materials")
@RequiredArgsConstructor
public class MaterialController {
    private final MaterialRegistrationService service;
    private final KnowledgeService knowledge;

    @PostMapping("/{materialId}/withdraw")
    public ApiResponse<Void> withdraw(@PathVariable Long runId, @PathVariable Long materialId) {
        knowledge.withdraw(runId, materialId);
        return ApiResponse.ok(null);
    }

    @PostMapping
    public ApiResponse<MaterialView> register(@PathVariable Long runId, @RequestBody TextMaterial input) {
        return ApiResponse.ok(service.register(runId, input));
    }

    @PostMapping("/files")
    public ApiResponse<MaterialView> upload(@PathVariable Long runId, @ModelAttribute TextMaterial input,
            @RequestParam org.springframework.web.multipart.MultipartFile file) {
        return ApiResponse.ok(service.upload(runId, input, file));
    }

    @GetMapping
    public ApiResponse<PageResult<MaterialView>> list(@PathVariable Long runId,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int pageSize) {
        return ApiResponse.ok(service.list(runId, page, pageSize));
    }

    @GetMapping("/{materialId}")
    public ApiResponse<MaterialView> detail(@PathVariable Long runId, @PathVariable Long materialId) {
        return ApiResponse.ok(service.detail(runId, materialId));
    }
}

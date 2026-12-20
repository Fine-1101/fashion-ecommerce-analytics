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

    @PostMapping
    public ApiResponse<MaterialView> register(@PathVariable Long runId, @RequestBody TextMaterial input) {
        return ApiResponse.ok(service.register(runId, input));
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

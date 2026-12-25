package org.example.fashion.requirement;

import lombok.RequiredArgsConstructor;
import org.example.fashion.common.ApiResponse;
import org.example.fashion.common.PageResult;
import org.example.fashion.requirement.dto.IssueView;
import org.example.fashion.requirement.dto.RequirementView;
import org.example.fashion.requirement.dto.VersionView;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * B 模块接口，路径沿用 docs/05；全部主键在 HTTP 中以十进制字符串返回（由 Spring 序列化 Long 为数字，
 * 页面按字符串比较，不参与任何算术后端 Long 主键不会丢失精度，05 约定字符串形式，见前端处理）。
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class RequirementController {
    private final org.example.fashion.workflow.RequirementSteps steps;
    private final RequirementService service;

    public record StepRequest(Long versionId, String question) {}

    public record PlanRequest(String scopeNote) {}

    // ---- 版本

    @GetMapping("/runs/{runId}/versions")
    public ApiResponse<List<VersionView>> versions(@PathVariable Long runId) {
        return ApiResponse.ok(service.versions(runId));
    }

    @GetMapping("/runs/{runId}/versions/{versionId}")
    public ApiResponse<VersionView> version(@PathVariable Long runId, @PathVariable Long versionId) {
        return ApiResponse.ok(service.getVersion(runId, versionId));
    }

    @GetMapping("/runs/{runId}/version-detail/{versionId}")
    public ApiResponse<VersionView> versionDetail(@PathVariable Long runId, @PathVariable Long versionId) {
        return ApiResponse.ok(service.getVersion(runId, versionId));
    }

    @PostMapping("/versions/{versionId}/new")
    public ApiResponse<VersionView> newVersion(@PathVariable Long versionId,
                                               @RequestBody RequirementServiceImpl.ReleaseInput input) {
        return ApiResponse.ok(service.newVersion(versionId, input));
    }

    @DeleteMapping("/runs/{runId}/versions/{versionId}")
    public ApiResponse<Void> discard(@PathVariable Long runId, @PathVariable Long versionId) {
        service.discardDraft(runId, versionId);
        return ApiResponse.ok(null);
    }

    // ---- W04–W06 供页面直接点击（与工作台单步执行同一实现；重复点击沿用草稿）

    @PostMapping("/runs/{runId}/version-steps/{stepCode}")
    public ApiResponse<VersionView> step(@PathVariable Long runId, @PathVariable String stepCode,
                                         @RequestBody(required = false) StepRequest input) {
        Long versionId = input == null ? null : input.versionId();
        String question = input == null ? null : input.question();
        if (versionId != null && versionId <= 0) versionId = null;
        String code = stepCode == null ? "" : stepCode.toUpperCase();
        if (!"W04".equals(code) && !"W05".equals(code) && !"W06".equals(code))
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "需求模块只提供 W04、W05、W06");
        // 与工作台单步执行（workflow.RequirementSteps）共用同一实现与暂停/沿用规则
        return ApiResponse.ok(steps.execute(runId, code, versionId, question));
    }

    // ---- 需求查询与 D01 统一需求表

    @GetMapping("/versions/{versionId}/requirements")
    public ApiResponse<PageResult<RequirementView>> requirements(
            @PathVariable Long versionId,
            @RequestParam(required = false) String reviewState,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        return ApiResponse.ok(service.requirements(versionId, reviewState, page, pageSize));
    }

    @GetMapping("/versions/{versionId}/requirements/{requirementId}")
    public ApiResponse<RequirementView> requirement(@PathVariable Long versionId, @PathVariable Long requirementId) {
        return ApiResponse.ok(service.requirement(versionId, requirementId));
    }

    // ---- W05 澄清

    @PostMapping("/issues/{issueId}/reply")
    public ApiResponse<IssueView> reply(@PathVariable Long issueId,
                                        @RequestBody RequirementServiceImpl.IssueReplyInput input) {
        return ApiResponse.ok(service.reply(issueId, input));
    }

    public record EvaluateRequest(String reply) {}

    @PostMapping("/issues/{issueId}/evaluate")
    public ApiResponse<IssueView> evaluate(@PathVariable Long issueId, @RequestBody EvaluateRequest input) {
        return ApiResponse.ok(service.evaluateReply(issueId, input == null ? null : input.reply()));
    }

    // ---- W06 澄清范围备注

    @PatchMapping("/versions/{versionId}/scope")
    public ApiResponse<VersionView> scope(@PathVariable Long versionId, @RequestBody PlanRequest input) {
        return ApiResponse.ok(service.updateScope(versionId, input == null ? null : input.scopeNote()));
    }

    // ---- W07 审核

    @PostMapping("/versions/{versionId}/review")
    public ApiResponse<VersionView> review(@PathVariable Long versionId,
                                           @RequestBody RequirementServiceImpl.ReviewInput input) {
        return ApiResponse.ok(service.changeState(versionId, input));
    }

    @PostMapping("/versions/{versionId}/requirements/{requirementId}/review")
    public ApiResponse<RequirementView> editRequirement(@PathVariable Long versionId,
                                                        @PathVariable Long requirementId,
                                                        @RequestBody RequirementServiceImpl.RequirementEditInput input) {
        return ApiResponse.ok(service.edit(versionId, requirementId, input));
    }

    // ---- W04 手工补充遗漏需求（工作台「补充需求」）

    public record NewRequirement(RequirementServiceImpl.RequirementEditInput fields, String reviewer) {}

    @PostMapping("/versions/{versionId}/requirements")
    public ApiResponse<RequirementView> addRequirement(@PathVariable Long versionId, @RequestBody NewRequirement input) {
        return ApiResponse.ok(service.addRequirement(versionId, input.fields(), input.reviewer()));
    }

    @GetMapping("/versions/{versionId}/summary")
    public ApiResponse<Map<String, Object>> summary(@PathVariable Long versionId) {
        return ApiResponse.ok(service.summary(versionId));
    }
}

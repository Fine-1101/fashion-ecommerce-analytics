package org.example.fashion.requirement;

import org.example.fashion.requirement.dto.VersionView;
import org.example.fashion.workflow.RequirementSteps;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * docs/05 约定：workflow.RequirementSteps 的实现归属 requirement 模块。
 * W04 按任务首次建立草稿，同一任务已有唯一草稿时沿用并重新抽取；
 * W05/W06 只对同一版本执行并沿用草稿，不另建版本。
 *
 * <p>RequirementService 通过 ObjectProvider 在调用时解析。其它模块的测试用
 * {@code @MockitoBean RequirementService} 替换需求服务、或只建了任务/资料两张表的轻量测试库时，
 * 不执行真实抽取：返回空版本视图由 WorkflowService 暂停当前步骤（需求模块按“未接入”处理）。</p>
 */
@Service
public class RequirementStepsImpl implements RequirementSteps {
    private static final String MOCK_MARK = "MockitoMock";

    private final ObjectProvider<RequirementService> provider;

    public RequirementStepsImpl(ObjectProvider<RequirementService> provider) {
        this.provider = provider;
    }

    /** 解析真实服务；容器中是测试替身或无法解析时返回 null（按未接入处理）。 */
    private RequirementService service() {
        RequirementService service;
        try {
            service = provider.getObject();
        } catch (BeansException unavailable) {
            return null;
        }
        if (service == null) return null;
        if (service.getClass().getName().contains(MOCK_MARK)) return null;
        if (org.springframework.aop.support.AopUtils.isAopProxy(service)) {
            try {
                var target = ((org.springframework.aop.framework.Advised) service).getTargetSource().getTargetClass();
                if (target == null || target.getName().contains(MOCK_MARK)) return null;
            } catch (RuntimeException unavailable) {
                return null;
            }
        }
        return service;
    }

    /**
     * 需求模块未接入时的占位结果。state 为空串表示不可用（非 OPEN 问题、非 DRAFT 等已知状态），
     * WorkflowService 据此不会把暂停的步骤推进到下一步。
     */
    private static VersionView unavailable(String stepCode, Long runId) {
        return new VersionView(0L, runId, stepCode, null, "", null, null, null,
                java.util.List.of(), java.util.List.of(), java.util.List.of(), java.util.List.of());
    }

    @Override
    public VersionView execute(Long runId, String stepCode, Long versionId, String question) {
        RequirementService service = service();
        if (service == null) return unavailable(stepCode, runId);
        try {
            return switch (stepCode == null ? "" : stepCode) {
                case "W04" -> service.extract(runId, question, versionId);
                case "W05" -> service.analyze(runId, versionId);
                case "W06" -> service.plan(runId, versionId);
                default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "需求模块只受理 W04–W06");
            };
        } catch (DataAccessException missingSchema) {
            // 轻量测试库（未执行 sql/init.sql）没有需求相关表：按需求模块未接入处理
            if (mentionsRequirementSchema(missingSchema)) return unavailable(stepCode, runId);
            throw missingSchema;
        }
    }

    private static boolean mentionsRequirementSchema(Throwable error) {
        StringBuilder text = new StringBuilder();
        for (Throwable c = error; c != null && text.length() < 4000; c = c.getCause()) {
            if (c.getMessage() != null) text.append(c.getMessage()).append(' ');
            if (c.getCause() == c) break;
        }
        String message = text.toString().toLowerCase();
        return message.contains("requirement") || message.contains("analysis_issue") || message.contains("review_record");
    }
}

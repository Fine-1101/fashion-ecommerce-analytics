package org.example.fashion.requirement;

import org.example.fashion.common.PageResult;
import org.example.fashion.requirement.dto.IssueView;
import org.example.fashion.requirement.dto.RequirementView;
import org.example.fashion.requirement.dto.VersionView;

import java.util.List;
import java.util.Map;

/**
 * requirement 模块对外接口。docs/05 约定的 getApprovedVersion 供 document、verification 调用；
 * 其余方法供 workflow.RequirementSteps 与本模块 Controller 使用（均为代码内签名，HTTP 路径另见 Controller）。
 */
public interface RequirementService {
    /** docs/05：仅返回已批准版本，未批准返回 409。E 的文档与验证调用此方法，禁止自动改取最新版本。 */
    VersionView getApprovedVersion(Long versionId);

    VersionView getVersion(Long runId, Long versionId);

    List<VersionView> versions(Long runId);

    PageResult<RequirementView> requirements(Long versionId, String reviewState, int page, int pageSize);

    RequirementView requirement(Long versionId, Long requirementId);

    /** W04：versionId 为空时新建草稿；指定时仅对草稿/退回版本沿用重写。 */
    VersionView extract(Long runId, String question, Long versionId);

    VersionView analyze(Long runId, Long versionId);

    VersionView plan(Long runId, Long versionId);

    IssueView reply(Long issueId, RequirementServiceImpl.IssueReplyInput input);

    IssueView evaluateReply(Long issueId, String reply);

    VersionView changeState(Long versionId, RequirementServiceImpl.ReviewInput input);

    RequirementView edit(Long versionId, Long requirementId, RequirementServiceImpl.RequirementEditInput input);

    VersionView newVersion(Long versionId, RequirementServiceImpl.ReleaseInput input);

    RequirementView addRequirement(Long versionId, RequirementServiceImpl.RequirementEditInput fields, String reviewer);

    VersionView updateScope(Long versionId, String scopeNote);

    void discardDraft(Long runId, Long versionId);

    Map<String, Object> summary(Long versionId);
}
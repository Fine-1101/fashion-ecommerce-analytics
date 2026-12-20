package org.example.fashion.workflow;

import org.example.fashion.document.DocumentService;
import org.example.fashion.document.dto.ExportView;
import org.example.fashion.requirement.RequirementService;
import org.example.fashion.requirement.dto.*;
import org.example.fashion.verification.VerificationService;
import org.example.fashion.verification.dto.ResultView;
import org.example.fashion.workflow.mapper.WorkflowRunMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import java.util.List;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class PublicationTest {
    @MockitoBean RequirementSteps steps;
    @MockitoBean RequirementService requirements;
    @MockitoBean DocumentService documents;
    @MockitoBean VerificationService verification;

    @Test
    void clarificationAndPublication(@Autowired WorkflowService flow, @Autowired WorkflowRunMapper runs) {
        var task = flow.create();
        task.setCurrentStep("W04");
        runs.updateById(task);
        Long run = task.getId();
        var issue = new IssueView(2L,7L,"AMBIGUITY","哪个角度？","","","","",null,"OPEN",List.of());
        var draft = new VersionView(7L,run,"v1",null,"DRAFT",null,null,null,List.of(),List.of(),List.of(issue),List.of());
        var approved = new VersionView(7L,run,"v1",null,"APPROVED",null,"审核员",null,List.of(),List.of(),List.of(),List.of());
        when(steps.execute(run,"W04",null,"问题")).thenReturn(draft);
        when(steps.execute(run,"W05",7L,"问题")).thenReturn(draft,approved);
        when(steps.execute(run,"W06",7L,"问题")).thenReturn(approved);
        var paused = flow.execute(run,null,new WorkflowService.StepInput(null,"问题",null));
        assertEquals("W05",paused.currentStep());
        assertEquals("哪个角度？",paused.reason());
        verifyNoInteractions(documents);
        when(requirements.getApprovedVersion(7L)).thenReturn(approved);
        when(documents.generate(eq(7L),anyList())).thenAnswer(call -> call.<List<String>>getArgument(1)
                .stream().map(type -> new ExportView(1L,7L,type,"preview","download")).toList());
        var input = new WorkflowService.StepInput(null,"问题",7L);
        assertEquals("待执行实测",flow.execute(run,null,input).reason());
        when(verification.getResults(7L)).thenReturn(List.of(new ResultView(1L,1L,"手工","通过","PASS",null,null)));
        assertEquals("COMPLETED",flow.execute(run,null,input).state());
        verify(documents,times(1)).generate(eq(7L),anyList());
    }
}

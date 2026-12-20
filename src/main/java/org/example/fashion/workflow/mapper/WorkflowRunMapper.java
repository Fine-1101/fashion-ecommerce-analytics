package org.example.fashion.workflow.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.example.fashion.workflow.entity.WorkflowRun;

@Mapper
public interface WorkflowRunMapper extends BaseMapper<WorkflowRun> {
}

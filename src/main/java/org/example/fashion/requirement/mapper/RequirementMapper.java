package org.example.fashion.requirement.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.example.fashion.requirement.entity.Requirement;

@Mapper
public interface RequirementMapper extends BaseMapper<Requirement> {
}

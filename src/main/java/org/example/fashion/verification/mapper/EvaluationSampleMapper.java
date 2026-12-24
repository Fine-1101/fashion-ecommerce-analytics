package org.example.fashion.verification.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.example.fashion.verification.entity.EvaluationSample;

@Mapper
public interface EvaluationSampleMapper extends BaseMapper<EvaluationSample> {
    @org.apache.ibatis.annotations.Select("SELECT id FROM evaluation_sample WHERE id = #{id} FOR UPDATE")
    Long lockSample(@org.apache.ibatis.annotations.Param("id") Long id);
}

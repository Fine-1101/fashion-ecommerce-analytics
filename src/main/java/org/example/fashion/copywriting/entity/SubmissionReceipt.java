package org.example.fashion.copywriting.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("submission_receipt")
public class SubmissionReceipt {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long rowId;
    private String submittedText;
    private LocalDateTime createdAt;
}

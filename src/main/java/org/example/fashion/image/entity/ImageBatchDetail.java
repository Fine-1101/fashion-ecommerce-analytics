package org.example.fashion.image.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@TableName("image_batch_detail")
public class ImageBatchDetail {
    @TableId(type = IdType.INPUT)
    private Long batchId;
    private String stage;
    private String optionsJson;
    private String previewToken;
}

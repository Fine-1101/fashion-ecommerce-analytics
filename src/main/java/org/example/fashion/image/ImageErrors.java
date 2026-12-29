package org.example.fashion.image;

import org.example.fashion.common.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

@RestControllerAdvice(assignableTypes = ImageController.class)
public class ImageErrors {
    @ExceptionHandler({MissingServletRequestParameterException.class,MissingServletRequestPartException.class})
    ResponseEntity<ApiResponse<Void>> missing(Exception error) {
        return ResponseEntity.badRequest().body(new ApiResponse<>(400,"请填写完整的图片导入或执行参数",null));
    }
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<ApiResponse<Void>> tooLarge() {
        return ResponseEntity.status(413).body(new ApiResponse<>(413,"图片上传超过服务大小限制，请分批导入",null));
    }
}

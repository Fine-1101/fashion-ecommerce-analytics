package org.example.fashion.image;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.example.fashion.common.ApiResponse;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.ModelAndView;
import tools.jackson.databind.ObjectMapper;

/** Multipart parsing can fail before a controller is selected. Handle only image URLs. */
@Component
public class ImageUploadErrors implements HandlerExceptionResolver, Ordered {
    private final ObjectMapper json;

    public ImageUploadErrors(ObjectMapper json) { this.json=json; }

    @Override public int getOrder() { return Ordered.HIGHEST_PRECEDENCE; }

    @Override public ModelAndView resolveException(HttpServletRequest request,HttpServletResponse response,
            Object handler,Exception error) {
        String path=request.getRequestURI().substring(request.getContextPath().length());
        if(!(error instanceof MaxUploadSizeExceededException)
                || !path.matches("/api/runs/[^/]+/image-batches(?:/.*)?")) return null;
        try {
            byte[] body=json.writeValueAsBytes(new ApiResponse<>(413,"图片上传超过服务大小限制，请分批导入",null));
            response.setStatus(413);
            response.setContentType("application/json");
            response.setCharacterEncoding("UTF-8");
            response.getOutputStream().write(body);
            return new ModelAndView();
        } catch(IOException failure) {
            return null;
        }
    }
}

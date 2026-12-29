package org.example.fashion.image;

import lombok.RequiredArgsConstructor;
import org.example.fashion.common.ApiResponse;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.nio.charset.StandardCharsets;
import java.util.List;
import static org.example.fashion.image.ImageModels.*;

@RestController
@RequestMapping("/api/runs/{runId}/image-batches")
@RequiredArgsConstructor
public class ImageController {
    private final ImageService service;

    @PostMapping(consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<BatchView> upload(@PathVariable Long runId,@RequestParam List<MultipartFile> files,
            @RequestParam List<String> relativePaths,@RequestParam String sourceRef,@RequestParam String authorizedBy,
            @RequestParam boolean authorized,@RequestParam(required=false) String outputFolder) {
        return ApiResponse.ok(service.upload(runId,files,relativePaths,sourceRef,authorizedBy,authorized,outputFolder));
    }
    @GetMapping
    public ApiResponse<List<BatchSummary>> list(@PathVariable Long runId) { return ApiResponse.ok(service.list(runId)); }
    @GetMapping("/{batchId}")
    public ApiResponse<BatchView> get(@PathVariable Long runId,@PathVariable Long batchId) { return ApiResponse.ok(service.get(runId,batchId)); }
    @PostMapping("/{batchId}/recognize")
    public ApiResponse<RecognitionResult> recognize(@PathVariable Long runId,@PathVariable Long batchId) { return ApiResponse.ok(service.recognize(runId,batchId)); }
    @PutMapping("/{batchId}/clarifications/{code}")
    public ApiResponse<BatchView> confirm(@PathVariable Long runId,@PathVariable Long batchId,@PathVariable String code,
            @RequestBody ConfirmInput request) { return ApiResponse.ok(service.confirm(runId,batchId,code,request)); }
    @PostMapping("/{batchId}/preview")
    public ApiResponse<BatchView> preview(@PathVariable Long runId,@PathVariable Long batchId) { return ApiResponse.ok(service.preview(runId,batchId)); }
    @PutMapping("/{batchId}/images/{imageId}/review")
    public ApiResponse<BatchView> review(@PathVariable Long runId,@PathVariable Long batchId,@PathVariable Long imageId,
            @RequestBody ReviewInput request) { return ApiResponse.ok(service.review(runId,batchId,imageId,request)); }
    @PostMapping("/{batchId}/execute")
    public ApiResponse<ExecutionResult> execute(@PathVariable Long runId,@PathVariable Long batchId,
            @RequestBody ExecuteInput request) { return ApiResponse.ok(service.execute(runId,batchId,request)); }
    @GetMapping("/{batchId}/images/{imageId}/content")
    public ResponseEntity<FileSystemResource> content(@PathVariable Long runId,@PathVariable Long batchId,@PathVariable Long imageId) {
        var path=service.content(runId,batchId,imageId);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(service.contentType(imageId)))
                .header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.inline().filename(path.getFileName().toString(),StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options","nosniff").cacheControl(CacheControl.noStore()).body(new FileSystemResource(path));
    }
}

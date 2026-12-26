package org.example.fashion.copywriting;

import lombok.RequiredArgsConstructor;
import org.example.fashion.common.ApiResponse;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.util.Map;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/runs/{run}/copywriting/batches")
class CopywritingController {
    private final CopywritingBatches batches;
    private final CopywritingRows rows;
    private final FormSubmission form;

    record SupplementInput(String facts, String source) {}
    record Draft(String text, String previous) {}
    record Authorization(String reviewer, Map<Long,String> selection) {}

    @GetMapping
    ApiResponse<?> list(@PathVariable long run) {
        return ApiResponse.ok(batches.list(run));
    }

    @PostMapping
    ApiResponse<?> create(@PathVariable long run, @RequestParam MultipartFile file, @RequestParam String source) {
        return ApiResponse.ok(batches.create(run, file, source));
    }

    @GetMapping("/{batch}/rows")
    ApiResponse<?> lines(@PathVariable long run, @PathVariable long batch) {
        return ApiResponse.ok(batches.lines(run, batch));
    }

    @PutMapping("/{batch}/rows/{id}")
    ApiResponse<?> edit(@PathVariable long run, @PathVariable long batch, @PathVariable long id, @RequestBody Draft draft) {
        rows.edit(run, batch, id, draft.text(), draft.previous());
        return ApiResponse.ok(null);
    }

    @PostMapping("/{batch}/rows/{id}/supplement")
    ApiResponse<?> supplement(@PathVariable long run, @PathVariable long batch, @PathVariable long id,
                              @RequestBody SupplementInput input) {
        rows.supplement(run, batch, id, input.facts(), input.source());
        return ApiResponse.ok(null);
    }

    @PostMapping("/{batch}/rows/{id}/generate")
    ApiResponse<?> generate(@PathVariable long run, @PathVariable long batch, @PathVariable long id) {
        rows.generate(run, batch, id);
        return ApiResponse.ok(null);
    }

    @PostMapping("/{batch}/rows/{id}/revise")
    ApiResponse<?> revise(@PathVariable long run, @PathVariable long batch, @PathVariable long id, @RequestBody Draft draft) {
        return ApiResponse.ok(Map.of("text", rows.revise(run, batch, id, draft.previous())));
    }

    @PostMapping("/{batch}/rows/{id}/check")
    ApiResponse<?> check(@PathVariable long run, @PathVariable long batch, @PathVariable long id) {
        rows.check(run, batch, id);
        return ApiResponse.ok(null);
    }

    @PostMapping("/{batch}/authorize")
    ApiResponse<?> authorize(@PathVariable long run, @PathVariable long batch, @RequestBody Authorization input) {
        rows.authorize(run, batch, input.reviewer(), input.selection());
        return ApiResponse.ok(null);
    }

    @PostMapping("/{batch}/submit")
    ApiResponse<?> submit(@PathVariable long run, @PathVariable long batch, @RequestParam(defaultValue="false") boolean retry) {
        form.submit(run, batch, retry);
        return ApiResponse.ok(null);
    }

    @PostMapping("/{batch}/rows/{id}/receipt")
    ApiResponse<?> receive(@PathVariable long run, @PathVariable long batch, @PathVariable long id, @RequestBody Draft input) {
        return ApiResponse.ok(Map.of("receiptId", rows.receive(run, batch, id, input.text())));
    }
}

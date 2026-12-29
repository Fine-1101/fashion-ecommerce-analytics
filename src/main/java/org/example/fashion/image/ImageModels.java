package org.example.fashion.image;

import org.example.fashion.ai.dto.ImageFeatures;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public final class ImageModels {
    private ImageModels() {}

    public record Features(String recognitionState, String failureReason, String sha256,
            String mediaType, long size, String callId, boolean hasPerson, String direction,
            String shotType, boolean isFlatLay, boolean isFabricDetail, List<String> accessories,
            List<FeatureReview> reviews) {
        public Features { reviews=reviews==null ? List.of() : List.copyOf(reviews); }
        public static Features pending(String hash, String type, long size, boolean named) {
            return new Features(named ? "SKIPPED" : "PENDING", null, hash, type, size,
                    null, false, "UNKNOWN", "OTHER", false, false, List.of(),List.of());
        }
        public Features success(ImageFeatures value) {
            return new Features("SUCCESS", null, sha256, mediaType, size, value.callId().toString(),
                    value.hasPerson(), value.direction(), value.shotType(), value.isFlatLay(),
                    value.isFabricDetail(), List.copyOf(value.accessories()),reviews);
        }
        public Features failed(String reason) {
            return new Features("FAILED", reason, sha256, mediaType, size, null,
                    false, "UNKNOWN", "OTHER", false, false, List.of(),reviews);
        }
        public FeatureValues values() { return new FeatureValues(hasPerson,direction,shotType,isFlatLay,isFabricDetail,accessories); }
        public Features reviewed(ReviewInput input,LocalDateTime time) {
            var history=new java.util.ArrayList<>(reviews);
            history.add(new FeatureReview(values(),input.values(),input.reviewedBy().strip(),input.reason().strip(),time));
            var v=input.values();
            return new Features(recognitionState,failureReason,sha256,mediaType,size,callId,v.hasPerson(),v.direction(),
                    v.shotType(),v.isFlatLay(),v.isFabricDetail(),List.copyOf(v.accessories()),List.copyOf(history));
        }
    }

    public record FeatureValues(boolean hasPerson,String direction,String shotType,boolean isFlatLay,
            boolean isFabricDetail,List<String> accessories) {}
    public record FeatureReview(FeatureValues before,FeatureValues after,String reviewedBy,String reason,LocalDateTime reviewedAt) {}
    public record ReviewInput(FeatureValues values,String reviewedBy,String reason) {}

    public record Clarification(String code, String question, String answer, String confirmedBy,
            LocalDateTime confirmedAt, List<String> directions, List<String> shotTypes) {}
    public record Options(String authorizedBy, LocalDateTime authorizedAt, List<Clarification> clarifications) {
        public Clarification latest(String code) {
            return clarifications.stream().filter(c -> code.equals(c.code())).reduce((a,b) -> b).orElse(null);
        }
    }
    public record ConfirmInput(String answer, String confirmedBy, List<String> directions, List<String> shotTypes) {}
    public record ExecuteInput(String previewToken, Boolean confirmed) {}
    public record ImageView(String imageId, String relativePath, String previewUrl, Features features) {}
    public record MappingView(String mappingId, String imageId, String relativePath, String previewUrl,
            String targetName, String category, String state, String reason) {}
    public record CategorySummary(String code, String label, int requiredMin, int requiredMax,
            long selected, long missing, long skipped, long conflicts, long completed) {}
    public record BatchView(String batchId, String runId, String sourceRef, String outputDir,
            String stage, String previewToken, Options options, List<ImageView> images,
            List<MappingView> mappings, List<CategorySummary> categories, Map<String,Long> counts,
            List<String> notices) {}
    public record BatchSummary(String batchId, String sourceRef, String stage, String createdAt) {}
    public record RecognitionResult(BatchView batch, int newlyRecognized, int failed, int reused) {}
    public record ExecutionResult(BatchView batch, int copied, int alreadyCompleted,
            int conflicts, List<String> failures) {}
}

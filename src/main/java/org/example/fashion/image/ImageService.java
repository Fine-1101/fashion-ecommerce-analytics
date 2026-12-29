package org.example.fashion.image;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.example.fashion.ai.AiService;
import org.example.fashion.ai.dto.ImageFeatures;
import org.example.fashion.common.entity.BusinessBatch;
import org.example.fashion.common.mapper.BusinessBatchMapper;
import org.example.fashion.image.entity.*;
import org.example.fashion.image.mapper.*;
import org.example.fashion.workflow.WorkflowService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.unit.DataSize;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import static org.example.fashion.image.ImageModels.*;

@Service
@RequiredArgsConstructor
public class ImageService {
    private final BusinessBatchMapper batches;
    private final ImageBatchDetailMapper details;
    private final ClothingImageMapper images;
    private final ImageMappingMapper mappings;
    private final WorkflowService workflow;
    private final AiService ai;
    private final ObjectMapper json;
    private final PlatformTransactionManager transactions;
    private final Map<Long,ReentrantLock> locks=new ConcurrentHashMap<>();
    @Value("${fashion.image.storage-root:../image-workspace}") private String storageRoot;
    @Value("${fashion.image.max-files:200}") private int maxFiles;
    @Value("${fashion.image.max-file-size:20MB}") private DataSize maxFileSize;
    @Value("${fashion.image.max-request-size:512MB}") private DataSize maxRequestSize;
    private static final Set<String> DIRECTIONS=Set.of("FRONT","SIDE","BACK","OBLIQUE","UNKNOWN");
    private static final Set<String> SHOTS=Set.of("UPPER","FULL","LOWER","DETAIL","OTHER");

    private Path root() { return Path.of(storageRoot).toAbsolutePath().normalize(); }
    private Path input(Long id) { return root().resolve("inputs").resolve(id.toString()); }
    private LocalDateTime now() { return LocalDateTime.now(ZoneId.of("Asia/Shanghai")); }
    private <T> T transaction(Supplier<T> action) { return new TransactionTemplate(transactions).execute(status -> action.get()); }
    private <T> T exclusive(Long id,Supplier<T> action) {
        ReentrantLock lock=locks.computeIfAbsent(id,key -> new ReentrantLock());
        if (!lock.tryLock()) throw conflict("该批次正在处理，请等待当前操作完成");
        try { return action.get(); } finally { lock.unlock(); }
    }

    public BatchView upload(Long runId,List<MultipartFile> files,List<String> paths,
            String sourceRef,String authorizedBy,boolean authorized,String outputFolder) {
        workflow.get(runId);
        if (!authorized) throw new ResponseStatusException(HttpStatus.FORBIDDEN,"请先确认有权使用并向视觉模型发送这些图片");
        requireText(sourceRef,"请填写图片来源和使用许可说明",8000);
        requireText(authorizedBy,"请填写授权确认人",200);
        if (files==null || paths==null || files.isEmpty() || files.size()!=paths.size() || files.size()>maxFiles)
            throw ImageFiles.bad("图片及相对路径须一一对应，每批最多 "+maxFiles+" 张");
        List<String> safePaths=paths.stream().map(ImageFiles::relative).toList();
        Set<String> unique=new HashSet<>();
        long size=0;
        for (int i=0;i<files.size();i++) {
            if (!unique.add(safePaths.get(i).toLowerCase(Locale.ROOT))) throw ImageFiles.bad("目录中存在重复或仅大小写不同的图片路径");
            MultipartFile file=files.get(i);
            if (file.isEmpty() || file.getSize()>maxFileSize.toBytes()) throw ImageFiles.bad("图片为空或超过单文件大小限制");
            size+=file.getSize();
        }
        if (size>maxRequestSize.toBytes()) throw ImageFiles.bad("图片总大小超过批次限制");
        String folder=outputFolder==null || outputFolder.isBlank() ? null : ImageFiles.relative(outputFolder.strip());
        Path staged=root().resolve("staging").resolve(UUID.randomUUID().toString());
        final Path[] moved={null};
        boolean committed=false;
        try {
            ImageFiles.directories(root(),staged);
            List<Features> metadata=new ArrayList<>();
            for (int i=0;i<files.size();i++) {
                String relative=safePaths.get(i);
                String type;
                try (var stream=files.get(i).getInputStream()) { type=ImageFiles.mediaType(relative,stream.readNBytes(12)); }
                Path path=staged.resolve(relative);
                ImageFiles.directories(staged,path.getParent());
                files.get(i).transferTo(path);
                metadata.add(Features.pending(ImageFiles.hash(path),type,Files.size(path),
                        ImageFiles.NAMED.matcher(ImageFiles.fileName(relative)).matches()));
            }
            Long batchId=transaction(() -> {
                BusinessBatch batch=new BusinessBatch();
                batch.setRunId(runId);
                batch.setBatchType("IMAGE");
                batch.setSourceRef(sourceRef.strip());
                batches.insert(batch);
                Path output=root().resolve("outputs").resolve(folder==null ? "batch-"+batch.getId() : folder).normalize();
                batch.setOutputDir(output.toString());
                batches.updateById(batch);
                ImageBatchDetail detail=new ImageBatchDetail();
                detail.setBatchId(batch.getId());
                detail.setStage("IMPORTED");
                detail.setOptionsJson(json.writeValueAsString(new Options(authorizedBy.strip(),now(),List.of())));
                details.insert(detail);
                for (int i=0;i<safePaths.size();i++) {
                    ClothingImage image=new ClothingImage();
                    image.setBatchId(batch.getId());
                    image.setRelativePath(safePaths.get(i));
                    image.setFeatures(json.writeValueAsString(metadata.get(i)));
                    images.insert(image);
                }
                try {
                    ImageFiles.directories(root(),input(batch.getId()).getParent());
                    Files.move(staged,input(batch.getId()));
                    moved[0]=input(batch.getId());
                } catch (IOException e) { throw new UncheckedIOException(e); }
                return batch.getId();
            });
            committed=true;
            return get(runId,batchId);
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,"图片导入失败，未创建可执行批次");
        } catch (RuntimeException e) {
            if (!committed && moved[0]!=null) cleanup(moved[0]);
            throw e;
        } finally { cleanup(staged); }
    }

    public List<BatchSummary> list(Long runId) {
        workflow.get(runId);
        return batches.selectList(Wrappers.lambdaQuery(BusinessBatch.class).eq(BusinessBatch::getRunId,runId)
                .eq(BusinessBatch::getBatchType,"IMAGE").orderByDesc(BusinessBatch::getId)).stream().map(batch -> {
                    var detail=details.selectById(batch.getId());
                    return new BatchSummary(batch.getId().toString(),batch.getSourceRef(),
                            detail==null ? "UNAVAILABLE" : detail.getStage(),String.valueOf(batch.getCreatedAt()));
                }).toList();
    }

    private BusinessBatch batch(Long runId,Long batchId) {
        BusinessBatch batch=batches.selectById(batchId);
        if (batch==null || !runId.equals(batch.getRunId()) || !"IMAGE".equals(batch.getBatchType()))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,"当前任务中未找到该图片批次");
        if(details.selectById(batchId)==null) throw conflict("该图片批次缺少模块记录，请重新导入");
        Path output=Path.of(batch.getOutputDir()).toAbsolutePath().normalize();
        if(!output.startsWith(root().resolve("outputs"))) throw conflict("批次输出目录与当前图片工作目录不一致");
        return batch;
    }
    private List<ClothingImage> imageRows(Long batchId) {
        return images.selectList(Wrappers.lambdaQuery(ClothingImage.class).eq(ClothingImage::getBatchId,batchId).orderByAsc(ClothingImage::getRelativePath));
    }
    private List<ImageMapping> mappingRows(Long batchId) {
        return mappings.selectList(Wrappers.lambdaQuery(ImageMapping.class).eq(ImageMapping::getBatchId,batchId).orderByAsc(ImageMapping::getId));
    }
    private Features features(ClothingImage row) { return json.readValue(row.getFeatures(),Features.class); }
    private Options options(ImageBatchDetail detail) { return json.readValue(detail.getOptionsJson(),Options.class); }

    public BatchView get(Long runId,Long batchId) {
        BusinessBatch batch=batch(runId,batchId);
        var detail=details.selectById(batchId);
        var options=options(detail);
        var rows=imageRows(batchId);
        Map<Long,ClothingImage> byId=new HashMap<>();
        rows.forEach(row -> byId.put(row.getId(),row));
        var imageViews=rows.stream().map(row -> new ImageView(row.getId().toString(),row.getRelativePath(),
                imageUrl(runId,batchId,row.getId()),features(row))).toList();
        var mappingViews=mappingRows(batchId).stream().map(row -> {
            var image=byId.get(row.getImageId());
            return new MappingView(row.getId().toString(),row.getImageId()==null ? null : row.getImageId().toString(),
                    image==null ? null : image.getRelativePath(),image==null ? null : imageUrl(runId,batchId,image.getId()),
                    row.getTargetName(),category(row.getTargetName()),row.getState(),row.getReason());
        }).toList();
        Map<String,Long> counts=new LinkedHashMap<>();
        for(String state : List.of("PREVIEW","MISSING","SKIPPED","CONFLICT","COMPLETED"))
            counts.put(state,mappingViews.stream().filter(m -> state.equals(m.state())).count());
        String[] codes={"yz","yc","ya","yo","yk","yb","o"};
        String[] labels={"主图","颜色图","海报","模特展示","面料","商品指数","配件"};
        int[] minimum={5,1,3,3,1,2,3};
        int[] maximum={5,1,3,5,1,2,3};
        List<CategorySummary> categories=new ArrayList<>();
        for(int i=0;i<codes.length;i++) {
            final String code=codes[i];
            var selected=mappingViews.stream().filter(m -> code.equals(m.category())).toList();
            categories.add(new CategorySummary(code,labels[i],minimum[i],maximum[i],
                    selected.stream().filter(m -> m.imageId()!=null && !"SKIPPED".equals(m.state())).count(),
                    selected.stream().filter(m -> "MISSING".equals(m.state())).count(),
                    selected.stream().filter(m -> "SKIPPED".equals(m.state())).count(),
                    selected.stream().filter(m -> "CONFLICT".equals(m.state())).count(),
                    selected.stream().filter(m -> "COMPLETED".equals(m.state())).count()));
        }
        List<String> notices=new ArrayList<>();
        if(options.latest("COLOR_MEANING")==null) notices.add("颜色图原话“下面”的含义尚未确认，请记录澄清结果。其他明确类别可继续处理。");
        boolean poster=rows.stream().anyMatch(row -> ImageFiles.POSTER.matcher(ImageFiles.fileName(row.getRelativePath())).matches());
        if(poster && options.latest("POSTER_SKIP")==null) notices.add("已按海报专项规则跳过整组，请记录业务代表对专项规则与通用已有文件规则的确认。");
        if(imageViews.stream().anyMatch(image -> "FAILED".equals(image.features().recognitionState()))) notices.add("部分图片识别失败，选图仅使用成功记录，可重试失败图片。");
        if(imageViews.stream().anyMatch(image -> image.features().accessories().stream().anyMatch(label -> !ImageAccessories.fashion(label))))
            notices.add("部分模型标签未作为服饰配件选图依据，原始标签已保留。若遗漏实际配件，请依据原图复核后重新预览。");
        return new BatchView(batchId.toString(),runId.toString(),batch.getSourceRef(),batch.getOutputDir(),
                detail.getStage(),detail.getPreviewToken(),options,imageViews,mappingViews,List.copyOf(categories),counts,List.copyOf(notices));
    }

    public RecognitionResult recognize(Long runId,Long batchId) {
        return exclusive(batchId,() -> {
            batch(runId,batchId);
            ensureEditable(batchId);
            invalidate(batchId,"RECOGNIZING");
            int recognized=0,failed=0,reused=0;
            try {
                for(ClothingImage row : imageRows(batchId)) {
                    Features old=features(row);
                    if("SUCCESS".equals(old.recognitionState()) || "SKIPPED".equals(old.recognitionState())) { reused++; continue; }
                    Features updated;
                    try {
                        Path file=input(batchId).resolve(ImageFiles.relative(row.getRelativePath()));
                        if(!old.sha256().equals(ImageFiles.hash(file))) throw new IOException("源文件校验不一致");
                        ImageFeatures result=ai.recognize(runId,row.getId(),Files.readAllBytes(file),old.mediaType());
                        if(result==null || result.callId()==null || !DIRECTIONS.contains(result.direction())
                                || !SHOTS.contains(result.shotType()) || result.accessories()==null
                                || result.accessories().stream().anyMatch(Objects::isNull))
                            throw new IllegalArgumentException("视觉模型返回字段不完整");
                        updated=old.success(result);
                        recognized++;
                    } catch (RuntimeException | IOException e) {
                        updated=old.failed(e instanceof ResponseStatusException response && response.getStatusCode().value()==502
                                ? "视觉模型调用失败，请检查模型配置或稍后重试" : "图片读取失败或识别结果无效，请核对图片后重试");
                        failed++;
                    }
                    row.setFeatures(json.writeValueAsString(updated));
                    transaction(() -> images.updateById(row));
                }
            } finally {
                var detail=details.selectById(batchId);
                detail.setStage(imageRows(batchId).stream().anyMatch(row -> "FAILED".equals(features(row).recognitionState()))
                        ? "RECOGNIZED_WITH_ERRORS" : "RECOGNIZED");
                transaction(() -> details.updateById(detail));
            }
            return new RecognitionResult(get(runId,batchId),recognized,failed,reused);
        });
    }

    public BatchView confirm(Long runId,Long batchId,String code,ConfirmInput request) {
        return exclusive(batchId,() -> {
            batch(runId,batchId);
            if(!Set.of("COLOR_MEANING","POSTER_SKIP").contains(code)) throw ImageFiles.bad("未知澄清项目");
            if(code.equals("COLOR_MEANING") && mappingRows(batchId).stream().anyMatch(row -> category(row.getTargetName()).equals("yc")
                    && (row.getState().equals("COMPLETED") || row.getReason().startsWith("已输出文件"))))
                throw conflict("颜色图已输出，请保留本次确认记录，需要调整时新建批次");
            requireText(request.answer(),"请填写确认后的业务解释",4000);
            requireText(request.confirmedBy(),"请填写实际确认人",200);
            if(request.directions()!=null && request.directions().stream().anyMatch(Objects::isNull)
                    || request.shotTypes()!=null && request.shotTypes().stream().anyMatch(Objects::isNull))
                throw ImageFiles.bad("方向或景别不合法");
            List<String> dirs=request.directions()==null ? List.of() : List.copyOf(request.directions());
            List<String> shots=request.shotTypes()==null ? List.of() : List.copyOf(request.shotTypes());
            if(!DIRECTIONS.containsAll(dirs) || !SHOTS.containsAll(shots)) throw ImageFiles.bad("方向或景别不合法");
            if(code.equals("COLOR_MEANING") && dirs.isEmpty() && shots.isEmpty()) throw ImageFiles.bad("请至少选择一种已确认的优先方向或景别");
            return transaction(() -> {
                var detail=details.selectById(batchId);
                var old=options(detail);
                List<Clarification> history=new ArrayList<>(old.clarifications());
                history.add(new Clarification(code,code.equals("COLOR_MEANING")
                        ? "颜色图原话“下面或者侧面”中的“下面”具体指什么？" : "已有任一 ya 图片时，是否按专项规则跳过整组海报？",
                        request.answer().strip(),request.confirmedBy().strip(),now(),dirs,shots));
                detail.setOptionsJson(json.writeValueAsString(new Options(old.authorizedBy(),old.authorizedAt(),List.copyOf(history))));
                detail.setPreviewToken(null);
                detail.setStage("RULES_UPDATED");
                details.update(null,Wrappers.lambdaUpdate(ImageBatchDetail.class)
                        .eq(ImageBatchDetail::getBatchId,batchId).set(ImageBatchDetail::getOptionsJson,detail.getOptionsJson())
                        .set(ImageBatchDetail::getStage,"RULES_UPDATED").set(ImageBatchDetail::getPreviewToken,null));
                if(code.equals("COLOR_MEANING")) mappings.delete(Wrappers.lambdaQuery(ImageMapping.class)
                        .eq(ImageMapping::getBatchId,batchId).likeRight(ImageMapping::getTargetName,"yc."));
                return get(runId,batchId);
            });
        });
    }

    private void ensureEditable(Long batchId) {
        if(mappingRows(batchId).stream().anyMatch(row -> "COMPLETED".equals(row.getState())))
            throw conflict("该批次已输出副本，保留原映射和确认记录。需要改规则时请新建批次");
    }

    public BatchView review(Long runId,Long batchId,Long imageId,ReviewInput request) {
        return exclusive(batchId,() -> {
            batch(runId,batchId);
            ensureEditable(batchId);
            requireText(request.reviewedBy(),"请填写实际复核人",200);
            requireText(request.reason(),"请说明依据原图进行修正的理由",4000);
            var value=request.values();
            if(value==null || value.direction()==null || value.shotType()==null
                    || !DIRECTIONS.contains(value.direction()) || !SHOTS.contains(value.shotType())
                    || value.accessories()==null || value.accessories().size()>30
                    || value.accessories().stream().anyMatch(item -> item==null || item.isBlank() || item.length()>200))
                throw ImageFiles.bad("请填写合法的图片特征，配件以简短名称记录");
            var row=images.selectById(imageId);
            if(row==null || !batchId.equals(row.getBatchId())) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"当前批次中未找到该图片");
            var old=features(row);
            if(!"SUCCESS".equals(old.recognitionState())) throw conflict("请先完成真实图片识别，再对其结果进行复核");
            return transaction(() -> {
                row.setFeatures(json.writeValueAsString(old.reviewed(request,now())));
                images.updateById(row);
                invalidate(batchId,"REVIEWED");
                return get(runId,batchId);
            });
        });
    }
    private void invalidate(Long batchId,String stage) {
        transaction(() -> {
            mappings.delete(Wrappers.lambdaQuery(ImageMapping.class).eq(ImageMapping::getBatchId,batchId));
            var detail=details.selectById(batchId);
            detail.setPreviewToken(null);
            detail.setStage(stage);
            return details.update(null,Wrappers.lambdaUpdate(ImageBatchDetail.class)
                    .eq(ImageBatchDetail::getBatchId,batchId).set(ImageBatchDetail::getStage,stage)
                    .set(ImageBatchDetail::getPreviewToken,null));
        });
    }

    public BatchView preview(Long runId,Long batchId) {
        return exclusive(batchId,() -> {
            BusinessBatch batch=batch(runId,batchId);
            var rows=imageRows(batchId);
            if(rows.stream().anyMatch(row -> "PENDING".equals(features(row).recognitionState())))
                throw conflict("请先完成图片识别，再生成选图预览");
            return transaction(() -> {
                var detail=details.selectById(batchId);
                List<ImageMapping> existing=mappingRows(batchId);
                if(existing.isEmpty() || existing.stream().noneMatch(row -> category(row.getTargetName()).equals("yc"))) {
                    Set<String> retained=new HashSet<>();
                    existing.forEach(row -> retained.add(ImageFiles.stem(row.getTargetName()).toLowerCase(Locale.ROOT)));
                    var choices=new ImageSelector().select(rows.stream().map(row -> new ImageSelector.Candidate(
                            row.getId(),row.getRelativePath(),features(row))).toList(),options(detail));
                    for(var choice : choices) {
                        if(retained.contains(choice.logicalName().toLowerCase(Locale.ROOT))) continue;
                        ImageMapping mapping=new ImageMapping();
                        mapping.setBatchId(batchId);
                        mapping.setImageId(choice.image()==null ? null : choice.image().id());
                        mapping.setTargetName(choice.logicalName()+(choice.image()==null ? ".jpg" : ImageFiles.extension(choice.image().path())));
                        mapping.setState(choice.state());
                        mapping.setReason(choice.reason());
                        mappings.insert(mapping);
                    }
                    existing=mappingRows(batchId);
                }
                try {
                    for(var mapping : existing) if(Set.of("PREVIEW","CONFLICT").contains(mapping.getState())) {
                        // Completed copies are immutable. Only unexecuted mappings may become ready again.
                        if(mapping.getReason().startsWith("已输出文件")) continue;
                        Path collision=ImageFiles.conflict(Path.of(batch.getOutputDir()),mapping.getTargetName());
                        if(collision!=null) {
                            mapping.setState("CONFLICT");
                            mapping.setReason("输出目录已有同名目标，保留已有文件 "+collision.getFileName());
                        } else {
                            mapping.setState("PREVIEW");
                            if(mapping.getReason().startsWith("输出目录已有")) mapping.setReason("目标冲突已解除，保留原选图映射");
                        }
                        mappings.updateById(mapping);
                    }
                } catch(IOException e) { throw new UncheckedIOException(e); }
                detail.setPreviewToken(UUID.randomUUID().toString());
                detail.setStage("PREVIEWED");
                details.updateById(detail);
                return get(runId,batchId);
            });
        });
    }

    public ExecutionResult execute(Long runId,Long batchId,ExecuteInput request) {
        return exclusive(batchId,() -> {
            BusinessBatch batch=batch(runId,batchId);
            var detail=details.selectById(batchId);
            if(!Boolean.TRUE.equals(request.confirmed())) throw new ResponseStatusException(HttpStatus.FORBIDDEN,"请先确认当前预览，再执行副本输出");
            if(detail.getPreviewToken()==null || !detail.getPreviewToken().equals(request.previewToken()))
                throw conflict("预览尚未生成或已失效，请重新预览并确认");
            int copied=0,already=0,conflicts=0;
            List<String> failures=new ArrayList<>();
            Path output=Path.of(batch.getOutputDir());
            try { ImageFiles.directories(root(),output); }
            catch(IOException e) { throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,"无法创建输出目录"); }
            for(var row : mappingRows(batchId)) {
                if("COMPLETED".equals(row.getState())) {
                    try {
                        var image=images.selectById(row.getImageId());
                        Path path=output.resolve(row.getTargetName());
                        if(Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS) && features(image).sha256().equals(ImageFiles.hash(path))) { already++; continue; }
                        row.setState("CONFLICT");
                        row.setReason("已输出文件被删除或内容发生变化，保留现场并停止自动重建");
                        transaction(() -> mappings.updateById(row));
                        conflicts++;
                    } catch(IOException e) { failures.add(row.getTargetName()+" 无法核对已输出文件"); }
                    continue;
                }
                if(!"PREVIEW".equals(row.getState())) {
                    if("CONFLICT".equals(row.getState())) conflicts++;
                    continue;
                }
                ImageFiles.Published[] publication={null};
                try {
                    boolean success=transaction(() -> {
                        ImageMapping current=mappings.selectOne(Wrappers.lambdaQuery(ImageMapping.class)
                                .eq(ImageMapping::getId,row.getId()).last("FOR UPDATE"));
                        if(!"PREVIEW".equals(current.getState())) return false;
                        ClothingImage image=images.selectById(current.getImageId());
                        if(image==null || !batchId.equals(image.getBatchId())) throw conflict("图片与批次不一致");
                        try {
                            Path collision=ImageFiles.conflict(output,current.getTargetName());
                            if(collision!=null) {
                                current.setState("CONFLICT");
                                current.setReason("执行前发现已有目标，保留已有文件 "+collision.getFileName());
                                mappings.updateById(current);
                                return false;
                            }
                            publication[0]=ImageFiles.publish(input(batchId).resolve(ImageFiles.relative(image.getRelativePath())),
                                    output.resolve(current.getTargetName()),features(image).sha256());
                            current.setState("COMPLETED");
                            current.setReason(current.getReason()+"；已验证源文件并输出副本，原图保留");
                            if(mappings.updateById(current)!=1) throw new IllegalStateException("Mapping update failed");
                            return true;
                        } catch(FileAlreadyExistsException e) {
                            current.setState("CONFLICT");
                            current.setReason("执行期间出现同名目标，保留已有文件");
                            mappings.updateById(current);
                            return false;
                        } catch(IOException e) { throw new UncheckedIOException(e); }
                    });
                    if(success) copied++; else conflicts++;
                } catch(RuntimeException e) {
                    if(publication[0]!=null) {
                        try { publication[0].compensate(); }
                        catch(IOException cleanupError) { failures.add(row.getTargetName()+" 补偿清理失败，请核对输出目录"); }
                    }
                    failures.add(row.getTargetName()+" 复制或保存记录失败，该项未记为成功，可重试");
                }
            }
            var remaining=mappingRows(batchId);
            detail.setStage(remaining.stream().allMatch(row -> Set.of("COMPLETED","SKIPPED").contains(row.getState())) ? "COMPLETED" : "PARTIAL");
            transaction(() -> details.updateById(detail));
            return new ExecutionResult(get(runId,batchId),copied,already,conflicts,List.copyOf(failures));
        });
    }

    public Path content(Long runId,Long batchId,Long imageId) {
        batch(runId,batchId);
        ClothingImage image=images.selectById(imageId);
        if(image==null || !batchId.equals(image.getBatchId())) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"当前批次中未找到该图片");
        Path file=input(batchId).resolve(ImageFiles.relative(image.getRelativePath()));
        if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"图片文件不存在");
        return file;
    }
    public String contentType(Long imageId) { return features(images.selectById(imageId)).mediaType(); }
    private static String imageUrl(Long runId,Long batchId,Long imageId) {
        return "/api/runs/"+runId+"/image-batches/"+batchId+"/images/"+imageId+"/content";
    }
    private static String category(String target) { return ImageFiles.stem(target).replaceAll("\\(.*$",""); }
    private static ResponseStatusException conflict(String message) { return new ResponseStatusException(HttpStatus.CONFLICT,message); }
    private static void requireText(String value,String message,int max) {
        if(value==null || value.isBlank() || value.length()>max) throw ImageFiles.bad(message);
    }
    private static void cleanup(Path owned) {
        try { ImageFiles.removeTree(owned); } catch(IOException e) { /* Owned staging files can be removed after filesystem recovery. */ }
    }
}

package org.example.fashion.material;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.example.fashion.ai.*;
import org.example.fashion.material.dto.Evidence;
import org.example.fashion.material.entity.*;
import org.example.fashion.material.mapper.*;
import org.springframework.http.HttpStatus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.*;

@Service
@RequiredArgsConstructor
public class KnowledgeService implements MaterialService {
    private final MaterialMapper materials;
    private final KnowledgeChunkMapper chunks;
    private final AiService ai;
    private final ObjectMapper json;
    @Value("${fashion.ai.embedding-model:}") String embeddingModel;

    private boolean allowed(Material m) {
        return Set.of("公开","课程","仅限课程使用","课程内部使用","允许模型使用").contains(m.getAccessScope())
                && !(m.getSourceType()+m.getTitle()+m.getSourceRef()).matches(".*(评估数据|参考答案|标准答案|测试预期|实测结果|测试数据).*");
    }

    public record Imported(String materialId, String code, String sourceRef, int count, String failureReason) {}

    public List<Imported> load(Long run, List<Long> ids) {
        var results = new ArrayList<Imported>();
        for (var m : selected(run,ids)) {
            if (!"SUCCESS".equals(m.getImportState())) {
                try {
                    if (m.getFilePath()!=null) m.setRawText(MaterialFiles.read(m.getFilePath()));
                    if (m.getRawText().isBlank()) throw new IOException();
                    m.setImportState("SUCCESS");
                } catch (IOException | RuntimeException e) {
                    m.setImportState("FAILED");
                    m.setFailureReason("资料为空或无法解析，请检查文件格式和编码");
                }
                materials.updateById(m);
            }
            results.add(new Imported(m.getId().toString(),m.getCode(),m.getSourceRef(),
                    m.getRawText()==null ? 0 : (int)m.getRawText().lines().filter(s -> !s.isBlank()).count(),m.getFailureReason()));
        }
        return results;
    }

    private List<Material> selected(Long run, List<Long> ids) {
        if (ids==null || ids.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"请选择资料");
        var rows = materials.selectList(Wrappers.lambdaQuery(Material.class).eq(Material::getRunId,run)
                .in(Material::getId,ids).orderByAsc(Material::getId));
        if (rows.size()!=ids.size()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"资料不属于当前任务");
        return rows;
    }

    public record Fragment(String chunkId, String materialId, String revision, String locator,
                           String original, String cleanedText, String metadata, String indexState) {}

    public List<Fragment> index(Long run, List<Long> ids) {
        var output = new ArrayList<Fragment>();
        for (var m : selected(run,ids)) {
            if (!"SUCCESS".equals(m.getImportState()))
                throw new ResponseStatusException(HttpStatus.CONFLICT,"请先导入资料");
            if (!allowed(m)) throw new ResponseStatusException(HttpStatus.FORBIDDEN,"资料未授权或属于测试参考资料");
            var newer = materials.selectList(Wrappers.lambdaQuery(Material.class).eq(Material::getRunId,run)
                    .eq(Material::getCode,m.getCode()).gt(Material::getId,m.getId()));
            for (var next : newer) {
                if (chunks.exists(Wrappers.lambdaQuery(KnowledgeChunk.class)
                        .eq(KnowledgeChunk::getMaterialId,next.getId()).eq(KnowledgeChunk::getIndexState,"ACTIVE")))
                    throw new ResponseStatusException(HttpStatus.CONFLICT,"该编号已有生效的更新版本");
            }
            var existing = new HashMap<Integer,KnowledgeChunk>();
            chunks.selectList(Wrappers.lambdaQuery(KnowledgeChunk.class).eq(KnowledgeChunk::getMaterialId,m.getId()))
                    .forEach(c -> existing.put(c.getSeqNo(),c));
            var seen = new HashSet<String>();
            int line = 0;
            for (String raw : m.getRawText().lines().toList()) {
                line++;
                for (String part : raw.split("(?<=[。！？；])")) {
                    String clean = CallLog.mask(part.strip().replaceAll("\\s+", " "));
                    if (clean.isBlank() || !seen.add(clean)) continue;
                    var c = existing.get(seen.size());
                    if (c==null) {
                        c = new KnowledgeChunk();
                        c.setMaterialId(m.getId());
                        c.setSeqNo(seen.size());
                        c.setLocator(m.getSourceRef()+" 行"+line);
                        c.setCleanedText(clean);
                        c.setMetadata(json.writeValueAsString(Map.of("line",line,"revision",m.getRevision(),
                                "rules","按行和标点分句、合并空白、脱敏后去重")));
                        c.setIndexState("PENDING");
                        chunks.insert(c);
                    }
                    if (!"INACTIVE".equals(c.getIndexState()) && (!embeddingModel.equals(c.getEmbeddingModel())
                            || "FAILED".equals(c.getIndexState()))) {
                        try {
                            var vector = ai.embed(run,clean);
                            c.setEmbeddingModel(vector.model());
                            c.setEmbedding(json.writeValueAsString(vector.vector()));
                            c.setIndexState("PENDING");
                        } catch (RuntimeException error) {
                            c.setIndexState("FAILED");
                            chunks.updateById(c);
                            throw error;
                        }
                        chunks.updateById(c);
                    }
                    output.add(new Fragment(c.getId().toString(),m.getId().toString(),m.getRevision(),
                            c.getLocator(),part,clean,c.getMetadata(),"PENDING".equals(c.getIndexState()) ? "ACTIVE" : c.getIndexState()));
                }
            }
            chunks.update(Wrappers.lambdaUpdate(KnowledgeChunk.class)
                    .eq(KnowledgeChunk::getMaterialId,m.getId()).eq(KnowledgeChunk::getIndexState,"PENDING")
                    .set(KnowledgeChunk::getIndexState,"ACTIVE"));
            var older = materials.selectList(Wrappers.lambdaQuery(Material.class).eq(Material::getRunId,run)
                    .eq(Material::getCode,m.getCode()).lt(Material::getId,m.getId()));
            for (var old : older) withdraw(run,old.getId());
        }
        return output;
    }

    public void withdraw(Long run, Long id) {
        selected(run,List.of(id));
        chunks.update(Wrappers.lambdaUpdate(KnowledgeChunk.class).eq(KnowledgeChunk::getMaterialId,id)
                .set(KnowledgeChunk::getIndexState,"INACTIVE"));
    }

    public List<Evidence> search(Long run, String question, int limit) {
        var sources = new HashMap<Long,Material>();
        materials.selectList(Wrappers.lambdaQuery(Material.class).eq(Material::getRunId,run)
                .eq(Material::getImportState,"SUCCESS")).stream().filter(this::allowed)
                .forEach(m -> sources.put(m.getId(),m));
        if (sources.isEmpty()) return List.of();
        var active = chunks.selectList(Wrappers.lambdaQuery(KnowledgeChunk.class)
                .in(KnowledgeChunk::getMaterialId,sources.keySet()).eq(KnowledgeChunk::getIndexState,"ACTIVE")
                .eq(KnowledgeChunk::getEmbeddingModel,embeddingModel));
        if (active.isEmpty()) return List.of();
        var q = ai.embed(run,question);
        var hits = new ArrayList<Evidence>();
        for (var c : active) {
            double[] v = json.readValue(c.getEmbedding(),double[].class);
            double dot=0, a=0, b=0;
            for (int i=0; i<v.length; i++) {
                double x=q.vector().get(i);
                dot+=x*v[i];
                a+=x*x;
                b+=v[i]*v[i];
            }
            double score=dot/Math.sqrt(a*b);
            if (score>=0.5) hits.add(evidence(c,sources.get(c.getMaterialId()),score));
        }
        return hits.stream().sorted(Comparator.comparing(Evidence::score).reversed()).limit(limit).toList();
    }

    public Evidence locate(Long chunkId) {
        var c = chunks.selectById(chunkId);
        if (c==null) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"片段不存在");
        return evidence(c,materials.selectById(c.getMaterialId()),null);
    }

    private Evidence evidence(KnowledgeChunk c, Material m, Double score) {
        return new Evidence(c.getId(),m.getId(),m.getCode(),m.getRevision(),c.getLocator(),c.getCleanedText(),score);
    }
}

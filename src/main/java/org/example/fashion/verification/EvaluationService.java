package org.example.fashion.verification;

import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import org.example.fashion.ai.AiService;
import org.example.fashion.material.MaterialService;
import org.example.fashion.verification.entity.*;
import org.example.fashion.verification.mapper.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;
import static com.baomidou.mybatisplus.core.toolkit.Wrappers.lambdaQuery;
import static org.example.fashion.verification.VerificationServiceImpl.*;

@Service
public class EvaluationService {
    private final EvaluationSampleMapper samples;
    private final EvaluationResultMapper results;
    private final ObjectProvider<AiService> ai;
    private final ObjectProvider<MaterialService> materials;
    private final ObjectMapper json;

    public EvaluationService(EvaluationSampleMapper samples, EvaluationResultMapper results,
            ObjectProvider<AiService> ai, ObjectProvider<MaterialService> materials, ObjectMapper json) {
        this.samples = samples;
        this.results = results;
        this.ai = ai;
        this.materials = materials;
        this.json = json;
    }

    public record SampleInput(String sampleNo, String question, String referenceAnswer, String userFeedback) {}

    public EvaluationSample create(Long runId, SampleInput input) {
        var row = new EvaluationSample();
        row.setRunId(runId);
        row.setSampleNo(required(input.sampleNo(), "样本编号"));
        row.setQuestion(required(input.question(), "问题"));
        row.setReferenceAnswer(required(input.referenceAnswer(), "人工参照"));
        row.setUserFeedback(input.userFeedback());
        if (samples.selectCount(lambdaQuery(EvaluationSample.class).eq(EvaluationSample::getRunId, runId)
                .eq(EvaluationSample::getSampleNo, row.getSampleNo())) > 0) throw error(409, "样本编号已存在");
        samples.insert(row);
        return row;
    }

    public record SampleView(EvaluationSample sample, List<EvaluationResult> results) {}

    public List<SampleView> list(Long runId) {
        return samples.selectList(lambdaQuery(EvaluationSample.class).eq(EvaluationSample::getRunId, runId)
                .orderByAsc(EvaluationSample::getId)).stream()
                .map(s -> new SampleView(s, results.selectList(lambdaQuery(EvaluationResult.class)
                        .eq(EvaluationResult::getSampleId, s.getId()).orderByAsc(EvaluationResult::getId))))
                .toList();
    }

    @Transactional
    public EvaluationResult execute(Long sampleId, String strategy, int round) {
        if (strategy == null || !List.of("DIRECT", "RAG").contains(strategy) || round < 1) throw error(400, "策略或轮次无效");
        samples.lockSample(sampleId);
        var sample = samples.selectById(sampleId);
        if (sample == null) throw error(404, "样本不存在");
        if (results.selectCount(lambdaQuery(EvaluationResult.class).eq(EvaluationResult::getSampleId, sampleId)
                .eq(EvaluationResult::getStrategy, strategy).eq(EvaluationResult::getRoundNo, round)) > 0) {
            throw error(409, "本样本的策略和轮次已经执行，请查看原结果或使用新轮次");
        }
        var model = ai.getIfAvailable();
        if (model == null) throw error(503, "模型服务尚未接入");
        long start = System.nanoTime();
        var evidence = List.<org.example.fashion.material.dto.Evidence>of();
        if ("RAG".equals(strategy)) {
            var library = materials.getIfAvailable();
            if (library == null) throw error(503, "资料检索尚未接入");
            evidence = library.search(sample.getRunId(), sample.getQuestion(), 6);
            if (evidence.isEmpty()) throw error(409, "证据不足，请补充资料后重试");
        }
        // The human reference is deliberately excluded from both strategies' prompt and retrieval.
        var response = model.generate(sample.getRunId(), "evaluation-" + strategy,
                "根据可用事实回答问题，缺少证据时明确说明。问题：" + sample.getQuestion(), evidence);
        if (response == null || response.callId() == null || response.text() == null || response.text().isBlank()) throw error(502, "模型未返回真实调用记录");
        var quality = new LinkedHashMap<String, Object>();
        quality.put("rawResponse", response.text());
        quality.put("evidence", evidence.stream().map(e ->
                new EvidenceReference(e.chunkId().toString(), e.materialId().toString(),
                        e.code(), e.revision(), e.locator(), e.cleanedText(), e.score())).toList());
        quality.put("reviewed", false);
        var row = new EvaluationResult();
        row.setSampleId(sampleId);
        row.setStrategy(strategy);
        row.setRoundNo(round);
        row.setCallId(response.callId());
        row.setElapsedMs((System.nanoTime() - start) / 1_000_000);
        row.setQualityJson(json.writeValueAsString(quality));
        try {
            results.insert(row);
        } catch (org.springframework.dao.DuplicateKeyException ex) {
            throw error(409, "该策略轮次已由另一个执行保存");
        }
        return row;
    }

    private record EvidenceReference(String chunkId, String materialId, String code, String revision,
                                     String locator, String cleanedText, Double score) {}

    public record Review(int supported, int checked, int correct, int assessed, String reviewer,
                         String userFeedback, String errors, String causes, String improvement, String limitations) {}

    @Transactional
    public EvaluationResult review(Long id, Review input) {
        var row = results.selectById(id);
        if (row == null) throw error(404, "结果不存在");
        if (input.supported() < 0 || input.checked() < input.supported()
                || input.correct() < 0 || input.assessed() < input.correct()) {
            throw error(400, "分子分母计数无效");
        }
        var data = new LinkedHashMap<String, Object>(quality(row.getQualityJson()));
        data.put("reviewed", true);
        data.put("supported", input.supported());
        data.put("checked", input.checked());
        data.put("correct", input.correct());
        data.put("assessed", input.assessed());
        data.put("reviewer", required(input.reviewer(), "评估人"));
        data.put("userFeedback", required(input.userFeedback(), "使用者反馈"));
        data.put("errors", input.errors());
        data.put("causes", input.causes());
        data.put("improvement", input.improvement());
        data.put("limitations", input.limitations());
        row.setQualityJson(json.writeValueAsString(data));
        row.setAnalysisNote(input.errors());
        results.updateById(row);
        return row;
    }

    public record Metric(String strategy, int pairedSamples, int reviewedResults, Long elapsedMs,
                         Long supported, Long checked, Double evidenceSupportRate,
                         Long correct, Long assessed, Double accuracy, long totalElapsedMs,
                         List<Long> includedResultIds) {}

    public List<Metric> metrics(Long runId, int round) {
        var views = list(runId);
        var paired = views.stream().filter(s -> s.results().stream()
                .filter(r -> r.getRoundNo() == round).map(EvaluationResult::getStrategy).distinct().count() == 2).toList();
        return List.of("DIRECT", "RAG").stream().map(strategy -> {
            long elapsed = 0, supported = 0, checked = 0, correct = 0, assessed = 0;
            int reviewed = 0;
            var included = new java.util.ArrayList<Long>();
            for (var sample : paired) {
                var row = sample.results().stream().filter(r -> r.getRoundNo() == round
                        && strategy.equals(r.getStrategy())).findFirst().orElseThrow();
                elapsed += row.getElapsedMs();
                included.add(row.getId());
                var data = quality(row.getQualityJson());
                if (Boolean.TRUE.equals(data.get("reviewed"))) {
                    reviewed++;
                    supported += ((Number) data.get("supported")).longValue();
                    checked += ((Number) data.get("checked")).longValue();
                    correct += ((Number) data.get("correct")).longValue();
                    assessed += ((Number) data.get("assessed")).longValue();
                }
            }
            return new Metric(strategy, paired.size(), reviewed,
                    paired.isEmpty() ? null : elapsed / paired.size(), supported, checked,
                    checked == 0 ? null : (double) supported / checked, correct, assessed,
                    assessed == 0 ? null : (double) correct / assessed, elapsed, included);
        }).toList();
    }
    private Map<String, Object> quality(String value) {
        var node = json.readTree(value);
        if (node.isString()) node = json.readTree(node.asString());
        return json.convertValue(node, Map.class);
    }

}

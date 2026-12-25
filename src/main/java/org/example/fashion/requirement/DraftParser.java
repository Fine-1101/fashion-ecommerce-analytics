package org.example.fashion.requirement;

import org.example.fashion.common.States;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 解析模型返回的 JSON。模型输出仅作为数据，不执行其中任何内容。
 * 只接受约定的类型与优先级取值，不合法时返回 502，避免写入脏数据。
 */
final class DraftParser {
    private DraftParser() {}

    static final Set<String> ISSUE_TYPES = Set.of("DUPLICATE", "AMBIGUITY", "OMISSION", "CONFLICT", "DEPENDENCY", "RISK");
    static final Set<String> PRIORITIES = Set.of("MUST", "SHOULD", "COULD", "WONT");
    static final Set<String> REJECT_ORIGIN = Set.of("CONFLICT", "AMBIGUITY", "OMISSION");

    static JsonNode root(ObjectMapper json, String raw) {
        String text = raw == null ? "" : raw.strip();
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start < 0 || end <= start)
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "模型返回不是有效的 JSON 对象");
        try {
            return json.readTree(text.substring(start, end + 1));
        } catch (RuntimeException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "模型返回的 JSON 无法解析");
        }
    }

    static DraftModel.Extraction extraction(ObjectMapper json, String raw) {
        JsonNode root = root(json, raw);
        var requirements = new ArrayList<DraftModel.RequirementDraft>();
        for (JsonNode n : array(root, "requirements")) {
            requirements.add(new DraftModel.RequirementDraft(
                    null, // W04 编号由程序按 FR-001 顺序分配，模型给的编号只作参考
                    kind(text(n, "kind")),
                    required(text(n, "actor"), "角色"),
                    required(text(n, "description"), "描述"),
                    text(n, "goal"),
                    text(n, "scenario"),
                    text(n, "modelExplanation"),
                    text(n, "constraintsText"),
                    object(json, n.get("flowJson")),
                    object(json, n.get("qualityJson")),
                    text(n, "impact"),
                    text(n, "acceptance"),
                    sources(n.get("sources"))));
        }
        if (requirements.isEmpty())
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "模型未抽取到任何需求");
        // 模型按本次输出序号（从 1 开始）表达关系与受影响需求，避免依赖它自拟的编号
        var relations = new ArrayList<DraftModel.RelationDraft>();
        for (JsonNode n : array(root, "relations")) {
            String from = ref(n, "fromIndex");
            String to = ref(n, "toIndex");
            String type = text(n, "relationType");
            if (from != null && to != null && !from.equals(to) && type != null)
                relations.add(new DraftModel.RelationDraft(from, to, type));
        }
        var issues = new ArrayList<DraftModel.IssueDraft>();
        for (JsonNode n : array(root, "issues")) {
            String type = text(n, "issueType");
            if (type == null || !ISSUE_TYPES.contains(type)) continue;
            String description = text(n, "description");
            if (description == null) continue;
            var affected = new ArrayList<Integer>();
            for (JsonNode c : n.path("requirementIndexes")) {
                if (c.isNumber()) affected.add(c.asInt());
            }
            issues.add(new DraftModel.IssueDraft(type, description,
                    text(n, "evidence") == null ? "" : text(n, "evidence"),
                    text(n, "confidenceBasis") == null ? "" : text(n, "confidenceBasis"),
                    text(n, "impact") == null ? "" : text(n, "impact"),
                    text(n, "optionsText"), affected));
        }
        return new DraftModel.Extraction(text(root, "scopeNote"), requirements, relations, issues);
    }

    static DraftModel.IssueReply issueReply(ObjectMapper json, String raw) {
        JsonNode root = root(json, raw);
        String state = text(root, "state");
        String reply = text(root, "reply");
        if (!States.Issue.OPEN.name().equals(state) && !States.Issue.RESOLVED.name().equals(state))
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "模型返回的问题处理状态不合法");
        if (States.Issue.OPEN.name().equals(state) && reply == null)
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "模型判定未解决时必须说明原因");
        var affected = new ArrayList<String>();
        for (JsonNode c : root.path("requirementCodes")) if (c.isString()) affected.add(c.asString());
        return new DraftModel.IssueReply(state, reply, affected, text(root, "optionsText"));
    }

    static DraftModel.Plan plan(ObjectMapper json, String raw) {
        JsonNode root = root(json, raw);
        var priorities = new ArrayList<DraftModel.Priority>();
        for (JsonNode n : array(root, "priorities")) {
            String code = text(n, "code");
            String priority = text(n, "priority");
            if (code == null || priority == null || !PRIORITIES.contains(priority)) continue;
            priorities.add(new DraftModel.Priority(code, priority, text(n, "reason")));
        }
        if (priorities.isEmpty())
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "模型未给出任何排序结果");
        return new DraftModel.Plan(priorities, text(root, "scopeNote"), text(root, "actor"),
                text(root, "goal"), text(root, "scenario"), text(root, "constraintsText"),
                text(root, "impact"), text(root, "acceptance"));
    }

    private static List<DraftModel.Source> sources(JsonNode node) {
        var list = new ArrayList<DraftModel.Source>();
        if (node == null || !node.isArray()) return list;
        for (JsonNode n : node) {
            var ids = new ArrayList<Long>();
            for (JsonNode id : n.path("chunkIds")) if (id.isNumber()) ids.add(id.asLong());
            String quote = text(n, "quote");
            if (!ids.isEmpty() && quote != null) list.add(new DraftModel.Source(ids, quote));
        }
        return list;
    }

    static String kind(String value) {
        if (value == null) return "FUNCTIONAL";
        return switch (value) {
            case "FUNCTIONAL", "NON_FUNCTIONAL", "BUSINESS_RULE", "OTHER" -> value;
            default -> "FUNCTIONAL";
        };
    }

    private static Iterable<JsonNode> array(JsonNode root, String field) {
        JsonNode node = root.get(field);
        return node != null && node.isArray() ? node : List.of();
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) return null;
        String text = value.isString() ? value.asString() : value.toString();
        text = text.strip();
        return text.isEmpty() ? null : text;
    }

    private static String required(String value, String label) {
        if (value == null || value.isBlank())
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "模型返回缺少" + label);
        return value;
    }

    /** 把模型输出中的序号转为内部引用标记 REF_PREFIX+n，入库前解析为需求序号。 */
    static final String REF_PREFIX = "@ref:";

    private static String ref(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value != null && value.isNumber() ? REF_PREFIX + value.asInt() : null;
    }

    /** 读取 ref() 写出的序号；不是引用标记时返回 null。 */
    static Integer index(String value) {
        if (value == null || !value.startsWith(REF_PREFIX)) return null;
        try {
            return Integer.valueOf(value.substring(REF_PREFIX.length()));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** flow/quality 原样保存为小驼峰 JSON 对象，供文档和前端展示。 */
    private static Map<String, Object> object(ObjectMapper json, JsonNode node) {
        if (node == null || !node.isObject()) return null;
        Map<String, Object> map = new LinkedHashMap<>();
        for (var entry : node.properties()) {
            String key = entry.getKey();
            String camel = key.substring(0, 1).toLowerCase(Locale.ROOT) + key.substring(1);
            map.put(camel, json.treeToValue(entry.getValue(), Object.class));
        }
        return map.isEmpty() ? null : map;
    }
}

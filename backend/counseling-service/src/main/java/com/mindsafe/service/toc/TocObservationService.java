package com.mindsafe.service.toc;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.mindsafe.common.tenant.TenantContextHolder;
import com.mindsafe.common.tenant.TocTenant;
import com.mindsafe.common.util.PiiDesensitizer;
import com.mindsafe.common.util.TextUtils;
import com.mindsafe.domain.entity.StudentProfile;
import com.mindsafe.domain.mapper.StudentProfileMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * toC 儿童陪伴会话观察落库服务（doing/102 Phase B，TOC-UP-006）。
 * <p>
 * 接收 AUX_TOC_001 输出的严格 JSON，经白名单/长度/数值范围清洗后：
 * <ul>
 *   <li>把观察条目追加到既有 {@code student_profiles.growth_track.toc_observations}（最多 20 条）；</li>
 *   <li>合并既有画像维度（兴趣 / 求助意愿 / 自我效能 / 应对方式），带 {@code _meta}
 *       （provenance=toc_observation）供既有编排画像微调复用；</li>
 *   <li>返回中性会话概要 JSON（调用方加密写入既有 counseling_sessions.session_summary）。</li>
 * </ul>
 * 不新增表/列，不保存原始对话文本；LLM 输出任何非白名单内容均被丢弃；解析失败静默返回 null。
 */
@Service
public class TocObservationService {

    private static final Logger log = LoggerFactory.getLogger(TocObservationService.class);

    private static final int MAX_OBSERVATIONS = 20;
    /** TOC-UP-040：并发版本冲突时的最大重读重试次数 */
    private static final int MAX_MERGE_ATTEMPTS = 3;
    private static final int MAX_INTERESTS = 4;
    private static final int MAX_INTEREST_LENGTH = 12;
    private static final int MAX_SUMMARY_LENGTH = 60;
    private static final int MAX_LIST_SIZE = 6;

    private static final Set<String> TOPICS = Set.of(
            "knowledge", "story", "song", "game", "daily_chat", "emotion_talk", "other");
    private static final Set<String> EMOTIONS = Set.of(
            "happy", "calm", "curious", "excited", "sad", "anxious", "angry",
            "fearful", "lonely", "mixed", "unknown");
    private static final Set<String> STRESSORS = Set.of(
            "academic", "peer", "family", "health", "safety", "other");
    private static final Set<String> ROLES = Set.of(
            "mother", "father", "grandparent", "sibling", "classmate", "teacher", "other");
    private static final Set<String> COPING_STRATEGIES = Set.of(
            "talk_to_adult", "deep_breathing", "drawing", "music", "sports", "play", "rest", "other");

    private final StudentProfileMapper profileMapper;
    private final ObjectMapper objectMapper;
    private final PiiDesensitizer piiDesensitizer = new PiiDesensitizer();

    public TocObservationService(StudentProfileMapper profileMapper, ObjectMapper objectMapper) {
        this.profileMapper = profileMapper;
        this.objectMapper = objectMapper;
    }

    /**
     * 清洗并落库观察。返回可写入 session_summary 的中性概要 JSON；非法输入返回 null。
     */
    public String applyObservation(java.util.UUID tenantId, java.util.UUID profileId, String rawJson) {
        if (!TocTenant.TENANT_ID.equals(tenantId) || profileId == null || rawJson == null || rawJson.isBlank()) {
            return null;
        }
        return TenantContextHolder.callAsSystem(() -> doApply(profileId, rawJson));
    }

    private String doApply(java.util.UUID profileId, String rawJson) {
        JsonNode root;
        try {
            root = objectMapper.readTree(TextUtils.stripCodeFence(rawJson));
        } catch (Exception e) {
            log.warn("toC 观察提炼 JSON 解析失败（忽略）: profileId={}, error={}", profileId, e.getMessage());
            return null;
        }
        if (root == null || !root.isObject()) {
            return null;
        }
        try {
            JsonNode obsNode = root.path("observation");
            if (!obsNode.isObject()) {
                obsNode = root;
            }
            ObjectNode cleanObs = sanitizeObservation(obsNode);
            JsonNode summaryNode = root.path("session_summary");
            ObjectNode cleanSummary = sanitizeSummary(summaryNode);

            // TOC-UP-040：乐观版本更新 + 有限重试。并发会话结束同时回写画像时，只有一个请求能命中
            // WHERE version=expectedVersion；失败方重新读取已提交画像后再合并，避免后写覆盖丢失观察。
            for (int attempt = 1; attempt <= MAX_MERGE_ATTEMPTS; attempt++) {
                // 隐私安全：画像不存在时不重建（避免隐私删除后的异步摘要竞态“复活”已删除数据）；
                // 会话结束链路通过 afterCommit 触发摘要，正常画像已先落库。
                StudentProfile profile = loadProfile(profileId);
                if (profile == null) {
                    log.info("toC 会话观察跳过：画像不存在（可能已删除或尚未就绪）: profileId={}", profileId);
                    return null;
                }
                int expectedVersion = profile.getVersion() == null ? 0 : profile.getVersion();
                StudentProfile update = mergeObservation(profile, cleanObs, expectedVersion + 1);
                int rows = profileMapper.updateTocObservationFields(profile.getProfileId(), TocTenant.TENANT_ID,
                        update.getGrowthTrack(), update.getPersonalityTraits(), update.getResilience(),
                        update.getSocialGraph(), update.getVersion(), expectedVersion, update.getLastUpdatedAt());
                if (rows == 1) {
                    log.info("toC 会话观察已合并: profileId={}, attempt={}, observationKeys={}",
                            profileId, attempt, cleanObs.size());
                    return cleanSummary.size() == 0 ? null : objectMapper.writeValueAsString(cleanSummary);
                }
                log.info("toC 会话观察并发版本冲突，重读后重试: profileId={}, attempt={}, expectedVersion={}",
                        profileId, attempt, expectedVersion);
            }
            log.warn("toC 会话观察并发冲突重试耗尽（放弃本次写入，不覆盖他人结果）: profileId={}", profileId);
            return null;
        } catch (Exception e) {
            log.warn("toC 会话观察落库失败（不影响对话/摘要主流程）: profileId={}, error={}", profileId, e.getMessage());
            return null;
        }
    }

    // ===== 清洗 =====

    private ObjectNode sanitizeSummary(JsonNode node) {
        ObjectNode summary = objectMapper.createObjectNode();
        if (node == null || !node.isObject()) {
            node = objectMapper.createObjectNode();
        }
        String mainTopic = enumValue(node.path("main_topic").asText(null), TOPICS, "other");
        String emotionTone = enumValue(node.path("emotion_tone").asText(null), EMOTIONS, "unknown");
        summary.put("main_topic", mainTopic);
        summary.put("emotion_tone", emotionTone);
        String text = sanitizeText(node.path("summary").asText(""), MAX_SUMMARY_LENGTH);
        if (!text.isBlank()) {
            summary.put("summary", text);
        }
        ArrayNode topics = sanitizeEnumArray(node.path("topics"), TOPICS, 5);
        summary.set("topics", topics);
        return summary;
    }

    private ObjectNode sanitizeObservation(JsonNode node) {
        ObjectNode clean = objectMapper.createObjectNode();
        JsonNode emotionNode = node.path("emotion");
        ObjectNode emotion = clean.putObject("emotion");
        emotion.put("dominant", enumValue(emotionNode.path("dominant").asText(null), EMOTIONS, "unknown"));
        emotion.put("positive_count", clampInt(emotionNode.path("positive_count").asInt(0), 0, 20));
        emotion.put("negative_count", clampInt(emotionNode.path("negative_count").asInt(0), 0, 20));

        clean.set("stressors", sanitizeEnumArray(node.path("stressors"), STRESSORS, 5));
        Double helpSeeking = optionalUnit(node, "help_seeking");
        if (helpSeeking != null) {
            clean.put("help_seeking", helpSeeking);
        }
        clean.set("key_person_roles", sanitizeEnumArray(node.path("key_person_roles"), ROLES, 4));
        Double selfEfficacy = optionalUnit(node, "self_efficacy");
        if (selfEfficacy != null) {
            clean.put("self_efficacy", selfEfficacy);
        }
        clean.set("coping_strategies", sanitizeEnumArray(node.path("coping_strategies"), COPING_STRATEGIES, 6));
        clean.set("interests", sanitizeInterests(node.path("interests")));
        return clean;
    }

    private ArrayNode sanitizeEnumArray(JsonNode node, Set<String> allowed, int max) {
        ArrayNode result = objectMapper.createArrayNode();
        if (node == null || !node.isArray()) {
            return result;
        }
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        for (JsonNode item : node) {
            String value = enumValue(item.asText(null), allowed, null);
            if (value != null && seen.add(value)) {
                result.add(value);
                if (result.size() >= max) {
                    break;
                }
            }
        }
        return result;
    }

    private ArrayNode sanitizeInterests(JsonNode node) {
        ArrayNode result = objectMapper.createArrayNode();
        if (node == null || !node.isArray()) {
            return result;
        }
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        for (JsonNode item : node) {
            if (!item.isTextual()) continue;
            String raw = item.asText("").trim();
            if (raw.isEmpty() || raw.length() > 40) continue;
            String cleaned = sanitizeText(raw, MAX_INTEREST_LENGTH);
            if (cleaned.isBlank() || cleaned.contains("@") || cleaned.contains("http")) continue;
            if (seen.add(cleaned)) {
                result.add(cleaned);
                if (result.size() >= MAX_INTERESTS) break;
            }
        }
        return result;
    }

    private String sanitizeText(String raw, int maxCodePoints) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String text = piiDesensitizer.desensitize(raw)
                .replaceAll("[\\r\\n\\t]+", " ")
                .replaceAll("\\s{2,}", " ")
                .trim();
        return TextUtils.truncateByCodePoint(text, maxCodePoints);
    }

    private static String enumValue(String raw, Set<String> allowed, String fallback) {
        if (raw == null) return fallback;
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        return allowed.contains(normalized) ? normalized : fallback;
    }

    private static int clampInt(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static Double optionalUnit(JsonNode parent, String field) {
        JsonNode node = parent.path(field);
        if (node.isMissingNode() || node.isNull()) {
            return null;
        }
        if (!node.isNumber()) {
            return null;
        }
        double value = node.asDouble();
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return null;
        }
        double clamped = Math.max(0.0, Math.min(1.0, value));
        return Math.round(clamped * 100.0) / 100.0;
    }

    // ===== 画像合并 =====

    private StudentProfile loadProfile(java.util.UUID profileId) {
        return profileMapper.selectOne(new LambdaQueryWrapper<StudentProfile>()
                .eq(StudentProfile::getTenantId, TocTenant.TENANT_ID)
                .eq(StudentProfile::getUserId, profileId)
                .last("LIMIT 1"));
    }

    private StudentProfile mergeObservation(StudentProfile profile, ObjectNode observation, int nextVersion) throws Exception {
        Instant now = Instant.now();
        String today = LocalDate.now(ZoneId.of("Asia/Shanghai")).toString();

        ObjectNode growthTrack = parseObject(profile.getGrowthTrack());
        ArrayNode observations = growthTrack.has("toc_observations") && growthTrack.get("toc_observations").isArray()
                ? (ArrayNode) growthTrack.get("toc_observations")
                : growthTrack.putArray("toc_observations");
        ObjectNode entry = observation.deepCopy();
        entry.put("date", today);
        observations.add(entry);
        while (observations.size() > MAX_OBSERVATIONS) {
            observations.remove(0);
        }
        growthTrack.put("toc_observation_updated_at", now.toString());

        ObjectNode personality = parseObject(profile.getPersonalityTraits());
        JsonNode interests = observation.path("interests");
        if (interests.isArray() && !interests.isEmpty()) {
            ArrayNode existing = personality.has("dominant_interests") && personality.get("dominant_interests").isArray()
                    ? (ArrayNode) personality.get("dominant_interests")
                    : personality.putArray("dominant_interests");
            LinkedHashSet<String> merged = new LinkedHashSet<>();
            existing.forEach(n -> merged.add(n.asText()));
            interests.forEach(n -> merged.add(n.asText()));
            existing.removeAll();
            merged.stream().limit(8).forEach(existing::add);
            stampMeta(personality, "dominant_interests", now);
        }

        ObjectNode resilience = parseObject(profile.getResilience());
        if (observation.hasNonNull("self_efficacy")) {
            double incoming = observation.get("self_efficacy").asDouble();
            double merged = resilience.hasNonNull("self_efficacy")
                    ? Math.round((resilience.get("self_efficacy").asDouble() * 0.6 + incoming * 0.4) * 100.0) / 100.0
                    : incoming;
            resilience.put("self_efficacy", merged);
            stampMeta(resilience, "self_efficacy", now);
        }
        JsonNode strategies = observation.path("coping_strategies");
        if (strategies.isArray() && !strategies.isEmpty()) {
            ArrayNode existing = resilience.has("coping_skills_used") && resilience.get("coping_skills_used").isArray()
                    ? (ArrayNode) resilience.get("coping_skills_used")
                    : resilience.putArray("coping_skills_used");
            LinkedHashSet<String> merged = new LinkedHashSet<>();
            existing.forEach(n -> merged.add(n.asText()));
            strategies.forEach(n -> merged.add(n.asText()));
            existing.removeAll();
            merged.stream().limit(MAX_LIST_SIZE).forEach(existing::add);
            stampMeta(resilience, "coping_skills_used", now);
        }

        ObjectNode social = parseObject(profile.getSocialGraph());
        if (observation.hasNonNull("help_seeking")) {
            double incoming = observation.get("help_seeking").asDouble();
            double merged = social.hasNonNull("help_seeking")
                    ? Math.round((social.get("help_seeking").asDouble() * 0.6 + incoming * 0.4) * 100.0) / 100.0
                    : incoming;
            social.put("help_seeking", merged);
            stampMeta(social, "help_seeking", now);
        }

        StudentProfile update = new StudentProfile();
        update.setProfileId(profile.getProfileId());
        update.setGrowthTrack(objectMapper.writeValueAsString(growthTrack));
        update.setPersonalityTraits(objectMapper.writeValueAsString(personality));
        update.setResilience(objectMapper.writeValueAsString(resilience));
        update.setSocialGraph(objectMapper.writeValueAsString(social));
        update.setVersion(nextVersion);
        update.setLastUpdatedAt(now);
        return update;
    }

    private ObjectNode parseObject(String json) {
        if (json == null || json.isBlank() || "{}".equals(json.trim())) {
            return objectMapper.createObjectNode();
        }
        try {
            JsonNode node = objectMapper.readTree(json);
            return node != null && node.isObject() ? (ObjectNode) node : objectMapper.createObjectNode();
        } catch (Exception e) {
            return objectMapper.createObjectNode();
        }
    }

    private void stampMeta(ObjectNode dimension, String field, Instant now) {
        ObjectNode meta = dimension.has("_meta") && dimension.get("_meta").isObject()
                ? (ObjectNode) dimension.get("_meta")
                : dimension.putObject("_meta");
        ObjectNode entry = meta.has(field) && meta.get(field).isObject()
                ? (ObjectNode) meta.get(field)
                : meta.putObject(field);
        int evidence = entry.path("evidence_count").asInt(0) + 1;
        entry.put("provenance", "toc_observation");
        entry.put("evidence_count", evidence);
        entry.put("confidence", Math.round(evidence / (evidence + 2.0) * 100.0) / 100.0);
        entry.put("updated_at", now.toString());
        entry.put("last_seen_at", now.toString());
    }
}

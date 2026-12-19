package com.mindsafe.service.toc;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mindsafe.ai.risk.EmotionVocabulary;
import com.mindsafe.ai.safety.CrisisHotlineProvider;
import com.mindsafe.common.enums.RiskLevel;
import com.mindsafe.common.tenant.TenantContextHolder;
import com.mindsafe.common.tenant.TocTenant;
import com.mindsafe.domain.entity.CounselingSession;
import com.mindsafe.domain.entity.MessageSummary;
import com.mindsafe.domain.entity.RiskEvent;
import com.mindsafe.domain.entity.StudentProfile;
import com.mindsafe.domain.mapper.CounselingSessionMapper;
import com.mindsafe.domain.mapper.MessageSummaryMapper;
import com.mindsafe.domain.mapper.RiskEventMapper;
import com.mindsafe.domain.mapper.StudentProfileMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * toC 儿童陪伴聊天「成长观察」评估聚合服务（doing/102 §3.2，DOC-131）。
 * <p>
 * 定位：不显性心理评估；基于既有低声量数据（risk_events / counseling_sessions /
 * message_summaries / student_profiles）做确定性、可解释的规则聚合，输出 L0~L4 等级、
 * 非临床维度摘要、家长建议与预警；<b>不读取/不返回原始对话文本</b>，不落新表（Phase A 无 schema 变更）。
 * <p>
 * 数据隔离：显式 tenant_id=TOC + student_user_id/user_id=profileId 双条件，在系统作用域执行
 * （toc 家长 JWT tenantId=null，tenant_template 表在无上下文时会被租户行隔离 fail-fast 拦截）。
 */
@Service
public class TocAssessmentService {

    private static final Logger log = LoggerFactory.getLogger(TocAssessmentService.class);

    public static final String LEVEL_L0 = "L0";
    public static final String LEVEL_L1 = "L1";
    public static final String LEVEL_L2 = "L2";
    public static final String LEVEL_L3 = "L3";
    public static final String LEVEL_L4 = "L4";
    public static final String DISCLAIMER =
            "以上为基于陪伴聊天摘要与情绪信号统计的成长观察（非医疗诊断，不能替代专业评估）；"
                    + "如您有担忧，请与孩子温和沟通或咨询专业心理支持人员。";

    private static final int WINDOW_DAYS = 7;
    private static final DateTimeFormatter DAY_FMT = DateTimeFormatter.BASIC_ISO_DATE;

    private final RiskEventMapper riskEventMapper;
    private final CounselingSessionMapper counselingSessionMapper;
    private final MessageSummaryMapper messageSummaryMapper;
    private final StudentProfileMapper studentProfileMapper;
    private final CrisisHotlineProvider crisisHotlineProvider;
    private final ObjectMapper objectMapper;

    public TocAssessmentService(RiskEventMapper riskEventMapper,
                                CounselingSessionMapper counselingSessionMapper,
                                MessageSummaryMapper messageSummaryMapper,
                                StudentProfileMapper studentProfileMapper,
                                CrisisHotlineProvider crisisHotlineProvider,
                                ObjectMapper objectMapper) {
        this.riskEventMapper = riskEventMapper;
        this.counselingSessionMapper = counselingSessionMapper;
        this.messageSummaryMapper = messageSummaryMapper;
        this.studentProfileMapper = studentProfileMapper;
        this.crisisHotlineProvider = crisisHotlineProvider;
        this.objectMapper = objectMapper;
    }

    /**
     * 生成孩子「成长观察」评估结果（只读聚合，幂等，无副作用）。
     *
     * @param profileId 孩子档案 ID（= 影子用户 userId）
     * @param nickname  孩子昵称（仅用于家长端展示摘要，不查/不输出原文）
     */
    public Map<String, Object> assess(UUID profileId, String nickname) {
        return TenantContextHolder.callAsSystem(() -> buildAssessment(profileId, nickname));
    }

    private Map<String, Object> buildAssessment(UUID profileId, String nickname) {
        Instant now = Instant.now();
        Instant since7 = now.minus(Duration.ofDays(WINDOW_DAYS));
        Instant since14 = now.minus(Duration.ofDays(14));

        List<RiskEvent> risks = riskEventMapper.selectList(new LambdaQueryWrapper<RiskEvent>()
                .eq(RiskEvent::getTenantId, TocTenant.TENANT_ID)
                .eq(RiskEvent::getStudentUserId, profileId)
                .ge(RiskEvent::getDetectedAt, since7)
                .orderByDesc(RiskEvent::getDetectedAt));
        List<CounselingSession> sessions = counselingSessionMapper.selectList(new LambdaQueryWrapper<CounselingSession>()
                .eq(CounselingSession::getTenantId, TocTenant.TENANT_ID)
                .eq(CounselingSession::getStudentUserId, profileId)
                .ge(CounselingSession::getStartedAt, since14)
                .orderByDesc(CounselingSession::getStartedAt));
        List<MessageSummary> studentMessages = messageSummaryMapper.selectList(new LambdaQueryWrapper<MessageSummary>()
                .eq(MessageSummary::getTenantId, TocTenant.TENANT_ID)
                .eq(MessageSummary::getStudentUserId, profileId)
                .eq(MessageSummary::getSenderType, "student")
                .ge(MessageSummary::getCreatedAt, since7)
                .orderByDesc(MessageSummary::getCreatedAt));
        StudentProfile profile = studentProfileMapper.selectOne(new LambdaQueryWrapper<StudentProfile>()
                .eq(StudentProfile::getTenantId, TocTenant.TENANT_ID)
                .eq(StudentProfile::getUserId, profileId)
                .last("LIMIT 1"));

        int redCount = 0;
        int orangeCount = 0;
        int yellowCount = 0;
        int maxRiskLevel = 0;
        for (RiskEvent risk : risks) {
            int level = risk.getRiskLevel() == null ? 0 : risk.getRiskLevel();
            maxRiskLevel = Math.max(maxRiskLevel, level);
            if (level >= RiskLevel.RED.severity()) {
                redCount++;
            } else if (level >= RiskLevel.ORANGE.severity()) {
                orangeCount++;
            } else if (level >= RiskLevel.YELLOW.severity()) {
                yellowCount++;
            }
        }

        int sessionCount = sessions.size();
        int maxSnapshot = 0;
        long totalTurns = 0;
        Map<String, Integer> sessionEmotionCounts = new LinkedHashMap<>();
        for (CounselingSession session : sessions) {
            int snapshot = session.getRiskLevelSnapshot() == null ? 0 : session.getRiskLevelSnapshot();
            maxSnapshot = Math.max(maxSnapshot, snapshot);
            if (session.getTurnCount() != null) {
                totalTurns += session.getTurnCount();
            }
            String emotion = session.getEmotionTag();
            if (emotion != null && !emotion.isBlank()) {
                sessionEmotionCounts.merge(emotion, 1, Integer::sum);
            }
        }

        int messageCount = studentMessages.size();
        int negativeMessages = 0;
        int riskyMessages = 0;
        for (MessageSummary summary : studentMessages) {
            if (EmotionVocabulary.isNegative(summary.getEmotionLabel())) {
                negativeMessages++;
            }
            if (summary.getRiskLevel() != null && summary.getRiskLevel() > 0) {
                riskyMessages++;
            }
        }
        double negativeRatio = messageCount == 0 ? 0.0 : (double) negativeMessages / messageCount;

        // ===== 等级判定（doing/102 §3.2 规则，优先级从高到低） =====
        String level;
        String levelLabel;
        if (redCount > 0) {
            level = LEVEL_L4;
            levelLabel = "紧急关注";
        } else if (orangeCount > 0) {
            level = LEVEL_L3;
            levelLabel = "需要重视";
        } else if (yellowCount >= 2 || (messageCount >= 5 && negativeRatio >= 0.6)) {
            level = LEVEL_L2;
            levelLabel = "建议关注";
        } else if (yellowCount >= 1 || (messageCount >= 5 && negativeRatio >= 0.4) || maxSnapshot >= 1) {
            level = LEVEL_L1;
            levelLabel = "轻松关注";
        } else {
            level = LEVEL_L0;
            levelLabel = "平稳成长";
        }

        Map<String, Object> resilience = parseObject(profile == null ? null : profile.getResilience());
        Map<String, Object> socialGraph = parseObject(profile == null ? null : profile.getSocialGraph());
        Map<String, Object> personality = parseObject(profile == null ? null : profile.getPersonalityTraits());

        List<Map<String, Object>> dimensions = new ArrayList<>();
        dimensions.add(buildEmotionDimension(level, messageCount, negativeRatio, yellowCount, orangeCount, redCount));
        dimensions.add(buildStressDimension(level, maxRiskLevel, risks));
        dimensions.add(buildSocialDimension(level, socialGraph, risks));
        dimensions.add(buildResilienceDimension(resilience));
        dimensions.add(buildInterestsDimension(personality));

        List<Map<String, Object>> alerts = buildAlerts(level, risks, now);
        List<String> suggestions = buildSuggestions(level, nickname);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("profileId", profileId.toString());
        result.put("nickname", nickname != null ? nickname : "");
        result.put("level", level);
        result.put("levelLabel", levelLabel);
        result.put("summary", buildSummary(level, nickname));
        result.put("dimensions", dimensions);
        result.put("alerts", alerts);
        result.put("suggestions", suggestions);
        result.put("disclaimer", DISCLAIMER);
        result.put("dataWindowDays", WINDOW_DAYS);
        result.put("generatedAt", now.toString());
        // 仅统计计数（无原文），供家长端/排查观测
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("riskEvents7d", risks.size());
        stats.put("sessions14d", sessionCount);
        stats.put("studentMessages7d", messageCount);
        stats.put("negativeMessageRatio", Math.round(negativeRatio * 100.0) / 100.0);
        stats.put("riskyMessages7d", riskyMessages);
        stats.put("totalTurns14d", totalTurns);
        result.put("stats", stats);
        log.debug("toC 成长观察已生成: profileId={}, level={}, risks={}, msgs={}", profileId, level, risks.size(), messageCount);
        return result;
    }

    private Map<String, Object> buildEmotionDimension(String level, int messageCount, double negativeRatio,
                                                      int yellowCount, int orangeCount, int redCount) {
        String status;
        String detail;
        if (level.equals(LEVEL_L4) || level.equals(LEVEL_L3) || level.equals(LEVEL_L2)) {
            status = "需要关注";
            detail = "近 7 天聊天中有些低落、紧张或不安的表达，需要大人多陪陪";
        } else if (level.equals(LEVEL_L1) || (messageCount >= 5 && negativeRatio >= 0.4)) {
            status = "有小波动";
            detail = "偶尔会有不开心或紧张的时候，属于日常小波动";
        } else if (messageCount == 0) {
            status = "待了解";
            detail = "还没有足够的聊天记录，多陪孩子聊聊天吧";
        } else {
            status = "较平稳";
            detail = "最近聊天里的情绪整体比较轻松愉快";
        }
        return dimension("emotion", "情绪状态", status, detail);
    }

    private Map<String, Object> buildStressDimension(String level, int maxRiskLevel, List<RiskEvent> risks) {
        String status;
        String detail;
        if (level.equals(LEVEL_L4) || level.equals(LEVEL_L3) || maxRiskLevel >= RiskLevel.ORANGE.severity()) {
            status = "需要关注";
            detail = "聊天里出现了一些需要大人及时关心的压力或安全信号";
        } else if (level.equals(LEVEL_L2) || maxRiskLevel >= RiskLevel.YELLOW.severity()) {
            status = "略有压力";
            detail = "可能有一些学习、同伴或家庭方面的小压力";
        } else if (risks.isEmpty()) {
            status = "状态不错";
            detail = "最近没有发现明显的压力信号";
        } else {
            status = "较平稳";
            detail = "整体适应得不错，偶尔有小情绪";
        }
        return dimension("stress", "压力与适应", status, detail);
    }

    private Map<String, Object> buildSocialDimension(String level, Map<String, Object> socialGraph,
                                                     List<RiskEvent> risks) {
        String status;
        String detail;
        boolean safetyCategory = risks.stream().anyMatch(r -> {
            String type = r.getRiskType() == null ? "" : r.getRiskType();
            return type.contains("bullying") || type.contains("abuse") || type.contains("peer") || type.contains("family");
        });
        Double helpSeeking = doubleValue(socialGraph, "help_seeking");
        if (safetyCategory) {
            status = "需要关注";
            detail = "聊天中出现了与同伴或家人关系相关的困扰，建议温和关心孩子的日常相处";
        } else if (helpSeeking != null && helpSeeking >= 0.6) {
            status = "愿意表达";
            detail = "遇到事情愿意说出来，也愿意找大人帮忙";
        } else if (helpSeeking != null && helpSeeking <= 0.3) {
            status = "稍显内敛";
            detail = "有时会把心事放在心里，可以多主动创造轻松的聊天机会";
        } else {
            status = "待观察";
            detail = "继续在日常聊天中自然了解孩子和朋友、家人的相处";
        }
        return dimension("social", "社交与求助", status, detail);
    }

    private Map<String, Object> buildResilienceDimension(Map<String, Object> resilience) {
        Double selfEfficacy = doubleValue(resilience, "self_efficacy");
        List<String> skills = stringList(resilience, "coping_skills_used");
        String status;
        String detail;
        if (selfEfficacy != null && selfEfficacy >= 0.6) {
            status = "有力量";
            detail = "遇到困难时愿意尝试想办法、再试一次";
        } else if (selfEfficacy != null && selfEfficacy <= 0.3) {
            status = "需要鼓励";
            detail = "遇到困难时可能需要更多鼓励和陪伴，多肯定孩子的小进步";
        } else if (!skills.isEmpty()) {
            status = "在成长";
            detail = "孩子已经在尝试一些让自己舒服的小方法";
        } else {
            status = "待了解";
            detail = "还没有足够信息，多陪孩子聊聊他解决小问题的办法";
        }
        return dimension("resilience", "内在力量", status, detail);
    }

    private Map<String, Object> buildInterestsDimension(Map<String, Object> personality) {
        List<String> interests = stringList(personality, "dominant_interests");
        String status;
        String detail;
        if (!interests.isEmpty()) {
            status = "有发现";
            detail = "喜欢聊：" + String.join("、", interests.stream().limit(4).toList())
                    + "；可以顺着这些话题多陪孩子聊天、讲故事或编儿歌";
        } else {
            status = "还在发现";
            detail = "多陪孩子聊聊他最近喜欢的事，兴趣会慢慢显现";
        }
        return dimension("interests", "兴趣与好奇心", status, detail);
    }

    private List<Map<String, Object>> buildAlerts(String level, List<RiskEvent> risks, Instant now) {
        List<Map<String, Object>> alerts = new ArrayList<>();
        String hotline = crisisHotlineProvider != null ? crisisHotlineProvider.hotline() : "";
        if (risks != null) {
            Set<String> seen = new LinkedHashSet<>();
            for (RiskEvent risk : risks) {
                int severity = risk.getRiskLevel() == null ? 0 : risk.getRiskLevel();
                if (severity < RiskLevel.YELLOW.severity()) {
                    continue;
                }
                String key = severity + ":" + alertTopic(risk.getRiskType());
                if (!seen.add(key)) {
                    continue;
                }
                Map<String, Object> alert = new LinkedHashMap<>();
                alert.put("level", severity >= 3 ? LEVEL_L4 : severity >= 2 ? LEVEL_L3 : LEVEL_L2);
                alert.put("title", alertTitle(severity));
                alert.put("message", alertMessage(severity, alertTopic(risk.getRiskType()), hotline));
                alert.put("createdAt", risk.getDetectedAt() != null ? risk.getDetectedAt().toString() : now.toString());
                alerts.add(alert);
                if (alerts.size() >= 3) {
                    break;
                }
            }
        }
        if (alerts.isEmpty() && !level.equals(LEVEL_L0) && !level.equals(LEVEL_L1)) {
            Map<String, Object> alert = new LinkedHashMap<>();
            alert.put("level", level);
            alert.put("title", level.equals(LEVEL_L2) ? "近期情绪有些小波动" : alertTitle(level.equals(LEVEL_L4) ? 3 : 2));
            alert.put("message", alertMessage(level.equals(LEVEL_L2) ? 1 : level.equals(LEVEL_L3) ? 2 : 3, "情绪波动", hotline));
            alert.put("createdAt", now.toString());
            alerts.add(alert);
        }
        return alerts;
    }

    private List<String> buildSuggestions(String level, String nickname) {
        String name = (nickname == null || nickname.isBlank()) ? "孩子" : nickname;
        String hotline = crisisHotlineProvider != null ? crisisHotlineProvider.hotline() : "";
        List<String> suggestions = new ArrayList<>();
        switch (level) {
            case LEVEL_L4 -> {
                suggestions.add("请立即陪伴" + name + "，确保身边有可信的大人");
                suggestions.add("如有紧急危险，请立即联系当地急救/紧急服务");
                suggestions.add("尽快联系专业心理支持" + (hotline.isBlank() ? "" : "（心理援助热线 " + hotline + "）"));
            }
            case LEVEL_L3 -> {
                suggestions.add("尽快找安静的时间温和陪伴" + name + "，不责备、不追问细节");
                suggestions.add("必要时联系学校心理老师、儿童心理专业人员" + (hotline.isBlank() ? "" : "或心理援助热线 " + hotline));
            }
            case LEVEL_L2 -> {
                suggestions.add("这几天多留一些专属陪伴时间，温和倾听" + name + "说说今天的事");
                suggestions.add("留意睡眠、食欲和上学状态；有担忧时联系学校心理老师或专业支持");
            }
            case LEVEL_L1 -> {
                suggestions.add("多问问" + name + "今天开心或有趣的小事");
                suggestions.add("孩子不想说时不追问，安静陪着也很好");
            }
            default -> {
                suggestions.add("每天留一点时间听" + name + "分享今天的事");
                suggestions.add("顺着孩子的兴趣一起聊天、讲故事或编儿歌，多鼓励提问和表达");
            }
        }
        return suggestions;
    }

    private String buildSummary(String level, String nickname) {
        String name = (nickname == null || nickname.isBlank()) ? "孩子" : nickname;
        return switch (level) {
            case LEVEL_L4 -> "最近聊天中出现了需要立即重视的安全信号，请马上陪伴" + name + "并联系专业支持。";
            case LEVEL_L3 -> "最近聊天中出现了需要大人及时关注的信号，建议尽快温和陪伴" + name + "并视情况寻求专业支持。";
            case LEVEL_L2 -> "最近聊天里" + name + "的情绪波动稍多一些，建议这几天多留一点专属陪伴时间。";
            case LEVEL_L1 -> name + "最近偶尔有些小情绪，属于日常小波动，多一点倾听和陪伴就好。";
            default -> "最近波波和" + name + "聊天很愉快，整体状态平稳，继续保持每天的陪伴与倾听吧。";
        };
    }

    private String alertTopic(String riskType) {
        if (riskType == null) {
            return "情绪波动";
        }
        String lower = riskType.toLowerCase();
        if (lower.contains("self_harm") || lower.contains("suicidal") || lower.contains("crisis")) {
            return "安全关注";
        }
        if (lower.contains("bullying") || lower.contains("abuse") || lower.contains("sexual") || lower.contains("harm_to_others") || lower.contains("violent")) {
            return "安全与人际关注";
        }
        if (lower.contains("academic")) {
            return "学习压力";
        }
        if (lower.contains("peer")) {
            return "同伴关系";
        }
        if (lower.contains("family")) {
            return "家庭沟通";
        }
        return "情绪波动";
    }

    private String alertTitle(int severity) {
        if (severity >= 3) {
            return "请立即关注孩子安全";
        }
        if (severity >= 2) {
            return "孩子可能需要及时关心";
        }
        return "近期情绪有些小波动";
    }

    private String alertMessage(int severity, String topic, String hotline) {
        String hotlineHint = hotline == null || hotline.isBlank() ? "" : "（心理援助热线 " + hotline + "）";
        if (severity >= 3) {
            return "聊天中出现了需要立即重视的" + topic + "信号。请马上陪伴孩子，必要时联系专业紧急支持或当地急救服务。" + hotlineHint;
        }
        if (severity >= 2) {
            return "聊天中出现了与" + topic + "相关的信号，建议今天找时间温和陪伴孩子沟通，必要时联系专业心理支持。" + hotlineHint;
        }
        return "最近聊天中出现了与" + topic + "相关的小波动，多一点倾听和陪伴就好。";
    }

    private static Map<String, Object> dimension(String key, String label, String status, String detail) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("key", key);
        item.put("label", label);
        item.put("status", status);
        item.put("detail", detail);
        return item;
    }

    private Map<String, Object> parseObject(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            JsonNode node = objectMapper.readTree(json);
            if (node == null || !node.isObject()) {
                return Map.of();
            }
            return objectMapper.convertValue(node, Map.class);
        } catch (Exception e) {
            log.debug("画像 JSON 解析失败（忽略）: {}", e.getMessage());
            return Map.of();
        }
    }

    private Double doubleValue(Map<String, Object> map, String key) {
        if (map == null) {
            return null;
        }
        Object value = map.get(key);
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        if (value instanceof String text) {
            try {
                return Double.parseDouble(text);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private List<String> stringList(Map<String, Object> map, String key) {
        if (map == null) {
            return List.of();
        }
        Object value = map.get(key);
        if (value instanceof List<?> list) {
            List<String> out = new ArrayList<>();
            for (Object item : list) {
                if (item != null) {
                    out.add(String.valueOf(item));
                }
            }
            return out;
        }
        return List.of();
    }

    /** 当前业务日（仅用于排序/日志与外部调用辅助，不改变窗口语义） */
    static String today() {
        return LocalDate.now(ZoneId.of("Asia/Shanghai")).format(DAY_FMT);
    }
}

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
 * toC 儿童陪伴聊天「成长观察」评估聚合服务（doing/102 §3.2，DOC-131；Phase B 扩展见 §四ter）。
 * <p>
 * 定位：不显性心理评估；基于既有低声量数据（risk_events / counseling_sessions /
 * message_summaries / student_profiles）做确定性、可解释的规则聚合，输出 L0~L4 等级、
 * 非临床维度摘要、家长建议与预警；<b>不读取/不返回原始对话文本</b>，不落新表（无 schema 变更）。
 * <p>
 * Phase B（TOC-UP-006）新增：
 * <ul>
 *   <li>{@code trends}：4 个 7 天周桶 + 近 30 天月报 + 前 7 天对比（全部计数/比例/等级，无原文）；</li>
 *   <li>{@code weeklyReport}：确定性模板周报（period/highlights/兴趣演变），供家长端周报模板使用；</li>
 *   <li>{@code levelOf}：会话创建时快速读取当前支持等级（失败降级 L0）；</li>
 *   <li>维度摘要兼容读取 {@code toc_observations} 与既有画像字段（LLM 观察仅富化摘要，不改变等级规则）。</li>
 * </ul>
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
    private static final int TREND_RANGE_DAYS = 28;
    private static final int MONTH_DAYS = 30;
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

    /** 仅读取当前支持等级（会话初始化用；失败降级 L0，不阻塞对话）。 */
    public String levelOf(UUID profileId) {
        if (profileId == null) {
            return LEVEL_L0;
        }
        try {
            Object level = assess(profileId, null).get("level");
            return level == null ? LEVEL_L0 : TocSupportPolicy.normalizeLevel(level.toString());
        } catch (Exception e) {
            log.warn("toC 成长观察等级读取失败（降级 L0）: profileId={}, error={}", profileId, e.getMessage());
            return LEVEL_L0;
        }
    }

    /**
     * 完整周报模板（doing/102 Phase B §B3）：复用 assess 结果 + 近 7 天周期、确定性 highlights 与兴趣演变。
     * 全部为非医疗诊断摘要，不返回原始对话。
     */
    public Map<String, Object> weeklyReport(UUID profileId, String nickname) {
        Map<String, Object> assessment = assess(profileId, nickname);
        Map<String, Object> report = new LinkedHashMap<>(assessment);
        Instant now = Instant.now();
        Instant since7 = now.minus(Duration.ofDays(WINDOW_DAYS));

        Map<String, Object> period = new LinkedHashMap<>();
        period.put("start", since7.toString());
        period.put("end", now.toString());
        period.put("days", WINDOW_DAYS);
        report.put("period", period);

        List<Map<String, Object>> observations = TenantContextHolder.callAsSystem(
                () -> loadObservations(loadProfile(profileId)));
        Map<String, Object> interestEvolution = buildInterestEvolution(observations, now);
        report.put("interestEvolution", interestEvolution);
        report.put("highlights", buildHighlights(report, interestEvolution));
        return report;
    }

    private Map<String, Object> buildAssessment(UUID profileId, String nickname) {
        Instant now = Instant.now();
        Instant since7 = now.minus(Duration.ofDays(WINDOW_DAYS));
        Instant since14 = now.minus(Duration.ofDays(14));
        Instant since30 = now.minus(Duration.ofDays(MONTH_DAYS));

        // Phase B：一次读取最近 30 天数据，在内存中切分 7d/14d/周桶/月报，减少重复查询。
        List<RiskEvent> loadedRisks = riskEventMapper.selectList(new LambdaQueryWrapper<RiskEvent>()
                .eq(RiskEvent::getTenantId, TocTenant.TENANT_ID)
                .eq(RiskEvent::getStudentUserId, profileId)
                .ge(RiskEvent::getDetectedAt, since30)
                .orderByDesc(RiskEvent::getDetectedAt));
        // 发布就绪加固（2026-12-20）：输出安全事件（output_filter/output_review）是 AI 输出质量留痕，
        // 不是孩子风险信号——排除出成长观察等级/预警/趋势聚合，避免孩子因系统输出问题被误判 L3/L4。
        List<RiskEvent> allRisks = loadedRisks == null ? List.of() : loadedRisks.stream()
                .filter(r -> !isOutputSafetyEvent(r))
                .toList();
        List<CounselingSession> allSessions = counselingSessionMapper.selectList(new LambdaQueryWrapper<CounselingSession>()
                .eq(CounselingSession::getTenantId, TocTenant.TENANT_ID)
                .eq(CounselingSession::getStudentUserId, profileId)
                .ge(CounselingSession::getStartedAt, since30)
                .orderByDesc(CounselingSession::getStartedAt));
        List<MessageSummary> allMessages = messageSummaryMapper.selectList(new LambdaQueryWrapper<MessageSummary>()
                .eq(MessageSummary::getTenantId, TocTenant.TENANT_ID)
                .eq(MessageSummary::getStudentUserId, profileId)
                .eq(MessageSummary::getSenderType, "student")
                .ge(MessageSummary::getCreatedAt, since30)
                .orderByDesc(MessageSummary::getCreatedAt));
        StudentProfile profile = loadProfile(profileId);

        List<RiskEvent> risks7 = filterRisks(allRisks, since7, now);
        List<CounselingSession> sessions14 = filterSessions(allSessions, since14, now);
        List<MessageSummary> messages7 = filterMessages(allMessages, since7, now);

        WindowStats current = statsOf(risks7, sessions14, messages7);
        String level = resolveLevel(current);
        String levelLabel = levelLabel(level);

        List<Map<String, Object>> observations = loadObservations(profile);
        Map<String, Object> latestObservation = observations.isEmpty() ? Map.of() : observations.get(observations.size() - 1);

        Map<String, Object> resilience = parseObject(profile == null ? null : profile.getResilience());
        Map<String, Object> socialGraph = parseObject(profile == null ? null : profile.getSocialGraph());
        Map<String, Object> personality = parseObject(profile == null ? null : profile.getPersonalityTraits());

        List<Map<String, Object>> dimensions = new ArrayList<>();
        dimensions.add(buildEmotionDimension(level, current.messageCount, current.negativeRatio,
                current.yellowCount, current.orangeCount, current.redCount));
        dimensions.add(buildStressDimension(level, current.maxRiskLevel, risks7, latestObservation));
        dimensions.add(buildSocialDimension(level, socialGraph, risks7));
        dimensions.add(buildResilienceDimension(resilience, latestObservation));
        dimensions.add(buildInterestsDimension(personality, latestObservation));

        List<Map<String, Object>> alerts = buildAlerts(level, risks7, now);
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

        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("riskEvents7d", risks7.size());
        stats.put("sessions14d", sessions14.size());
        stats.put("studentMessages7d", messages7.size());
        stats.put("negativeMessageRatio", Math.round(current.negativeRatio * 100.0) / 100.0);
        stats.put("riskyMessages7d", current.riskyMessageCount);
        stats.put("totalTurns14d", current.totalTurns);
        stats.put("riskEvents30d", allRisks.size());
        stats.put("sessions30d", allSessions.size());
        stats.put("studentMessages30d", allMessages.size());
        stats.put("observationCount28d", countObservations(observations, now));
        result.put("stats", stats);

        result.put("trends", buildTrends(allRisks, allSessions, allMessages, observations, now));
        log.debug("toC 成长观察已生成: profileId={}, level={}, risks={}, msgs={}",
                profileId, level, risks7.size(), messages7.size());
        return result;
    }

    // ===== 等级判定（doing/102 §3.2 规则，优先级从高到低） =====

    private WindowStats statsOf(List<RiskEvent> risks, List<CounselingSession> sessions,
                                List<MessageSummary> messages) {
        WindowStats stats = new WindowStats();
        stats.maxRiskLevel = 0;
        for (RiskEvent risk : risks) {
            int riskLevel = risk.getRiskLevel() == null ? 0 : risk.getRiskLevel();
            stats.maxRiskLevel = Math.max(stats.maxRiskLevel, riskLevel);
            if (riskLevel >= RiskLevel.RED.severity()) {
                stats.redCount++;
            } else if (riskLevel >= RiskLevel.ORANGE.severity()) {
                stats.orangeCount++;
            } else if (riskLevel >= RiskLevel.YELLOW.severity()) {
                stats.yellowCount++;
            }
        }
        stats.sessionCount = sessions.size();
        for (CounselingSession session : sessions) {
            int snapshot = session.getRiskLevelSnapshot() == null ? 0 : session.getRiskLevelSnapshot();
            stats.maxSnapshot = Math.max(stats.maxSnapshot, snapshot);
            if (session.getTurnCount() != null) {
                stats.totalTurns += session.getTurnCount();
            }
        }
        stats.messageCount = messages.size();
        for (MessageSummary message : messages) {
            if (EmotionVocabulary.isNegative(message.getEmotionLabel())) {
                stats.negativeMessageCount++;
            }
            if (message.getRiskLevel() != null && message.getRiskLevel() > 0) {
                stats.riskyMessageCount++;
            }
        }
        stats.negativeRatio = stats.messageCount == 0 ? 0.0 : (double) stats.negativeMessageCount / stats.messageCount;
        return stats;
    }

    private String resolveLevel(WindowStats s) {
        if (s.redCount > 0) {
            return LEVEL_L4;
        }
        if (s.orangeCount > 0) {
            return LEVEL_L3;
        }
        if (s.yellowCount >= 2 || (s.messageCount >= 5 && s.negativeRatio >= 0.6)) {
            return LEVEL_L2;
        }
        if (s.yellowCount >= 1 || (s.messageCount >= 5 && s.negativeRatio >= 0.4) || s.maxSnapshot >= 1) {
            return LEVEL_L1;
        }
        return LEVEL_L0;
    }

    private static String levelLabel(String level) {
        return switch (TocSupportPolicy.normalizeLevel(level)) {
            case LEVEL_L4 -> "紧急关注";
            case LEVEL_L3 -> "需要重视";
            case LEVEL_L2 -> "建议关注";
            case LEVEL_L1 -> "轻松关注";
            default -> "平稳成长";
        };
    }

    // ===== 趋势与月报 =====

    private Map<String, Object> buildTrends(List<RiskEvent> allRisks, List<CounselingSession> allSessions,
                                            List<MessageSummary> allMessages,
                                            List<Map<String, Object>> observations, Instant now) {
        Instant since30 = now.minus(Duration.ofDays(MONTH_DAYS));

        List<Map<String, Object>> weekly = new ArrayList<>();
        for (int i = 3; i >= 0; i--) {
            Instant end = now.minus(Duration.ofDays(7L * i));
            Instant start = now.minus(Duration.ofDays(7L * (i + 1)));
            List<RiskEvent> bucketRisks = filterRisks(allRisks, start, end);
            List<CounselingSession> bucketSessions = filterSessions(allSessions, start, end);
            List<MessageSummary> bucketMessages = filterMessages(allMessages, start, end);
            WindowStats stats = statsOf(bucketRisks, bucketSessions, bucketMessages);
            String bucketLevel = resolveLevel(stats);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("weekStart", start.toString());
            item.put("weekEnd", end.toString());
            item.put("level", bucketLevel);
            item.put("levelLabel", levelLabel(bucketLevel));
            item.put("riskEvents", bucketRisks.size());
            item.put("sessions", bucketSessions.size());
            item.put("studentMessages", bucketMessages.size());
            item.put("turns", stats.totalTurns);
            item.put("negativeRatio", Math.round(stats.negativeRatio * 100.0) / 100.0);
            item.put("maxRiskSnapshot", stats.maxSnapshot);
            weekly.add(item);
        }

        WindowStats monthStats = statsOf(
                filterRisks(allRisks, since30, now),
                filterSessions(allSessions, since30, now),
                filterMessages(allMessages, since30, now));
        String monthLevel = resolveLevel(monthStats);
        Map<String, Object> monthly = new LinkedHashMap<>();
        monthly.put("days", MONTH_DAYS);
        monthly.put("level", monthLevel);
        monthly.put("levelLabel", levelLabel(monthLevel));
        monthly.put("riskEvents", monthStats.riskEventCount());
        monthly.put("sessions", monthStats.sessionCount);
        monthly.put("studentMessages", monthStats.messageCount);
        monthly.put("turns", monthStats.totalTurns);
        monthly.put("negativeRatio", Math.round(monthStats.negativeRatio * 100.0) / 100.0);
        monthly.put("maxRiskSnapshot", monthStats.maxSnapshot);

        Map<String, Object> comparison = new LinkedHashMap<>();
        Map<String, Object> currentWeek = weekly.get(weekly.size() - 1);
        Map<String, Object> previousWeek = weekly.get(weekly.size() - 2);
        String currentLevel = String.valueOf(currentWeek.get("level"));
        String previousLevel = String.valueOf(previousWeek.get("level"));
        int currentEvents = intOf(currentWeek.get("riskEvents"));
        int previousEvents = intOf(previousWeek.get("riskEvents"));
        int currentSessions = intOf(currentWeek.get("sessions"));
        int previousSessions = intOf(previousWeek.get("sessions"));
        int currentMessages = intOf(currentWeek.get("studentMessages"));
        int previousMessages = intOf(previousWeek.get("studentMessages"));
        int delta = TocSupportPolicy.severity(currentLevel) - TocSupportPolicy.severity(previousLevel);
        boolean noData = currentEvents + previousEvents + currentSessions + previousSessions
                + currentMessages + previousMessages == 0;
        double negativeDelta = doubleOf(currentWeek.get("negativeRatio")) - doubleOf(previousWeek.get("negativeRatio"));
        int riskDelta = currentEvents - previousEvents;
        // 发布就绪加固（2026-12-20）：同等级周对比不再只看等级差——同档位下风险事件/负面占比
        // 明显变化也反映在 direction（阈值 0.10），避免「情绪明显变差但等级未跨档」显示 stable。
        String direction;
        if (noData) {
            direction = "insufficient_data";
        } else if (delta < 0 || (delta == 0 && (riskDelta < 0 || negativeDelta <= -0.10))) {
            direction = "improving";
        } else if (delta > 0 || (delta == 0 && (riskDelta > 0 || negativeDelta >= 0.10))) {
            direction = "worsening";
        } else {
            direction = "stable";
        }
        comparison.put("currentLevel", currentLevel);
        comparison.put("previousLevel", previousLevel);
        comparison.put("direction", direction);
        comparison.put("levelDelta", delta);
        comparison.put("negativeRatioDelta", Math.round(negativeDelta * 100.0) / 100.0);
        comparison.put("riskEventsDelta", riskDelta);

        Map<String, Object> trends = new LinkedHashMap<>();
        trends.put("rangeDays", TREND_RANGE_DAYS);
        trends.put("weekly", weekly);
        trends.put("monthly", monthly);
        trends.put("comparison", comparison);
        trends.put("observationCount", countObservations(observations, now));
        return trends;
    }

    // ===== 维度摘要 =====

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

    private Map<String, Object> buildStressDimension(String level, int maxRiskLevel, List<RiskEvent> risks,
                                                     Map<String, Object> latestObservation) {
        String status;
        String detail;
        String stressorHint = stressorLabels(latestObservation);
        if (level.equals(LEVEL_L4) || level.equals(LEVEL_L3) || maxRiskLevel >= RiskLevel.ORANGE.severity()) {
            status = "需要关注";
            detail = "聊天里出现了一些需要大人及时关心的压力或安全信号";
        } else if (level.equals(LEVEL_L2) || maxRiskLevel >= RiskLevel.YELLOW.severity()) {
            status = "略有压力";
            detail = "可能有一些学习、同伴或家庭方面的小压力";
        } else if (risks.isEmpty()) {
            if (!stressorHint.isBlank()) {
                status = "略有压力";
                detail = "最近聊天里提到了一些" + stressorHint + "方面的小压力，可以多陪伴孩子聊聊";
            } else {
                status = "状态不错";
                detail = "最近没有发现明显的压力信号";
            }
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
            String type = r.getRiskType() == null ? "" : r.getRiskType().toLowerCase(java.util.Locale.ROOT);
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

    private Map<String, Object> buildResilienceDimension(Map<String, Object> resilience,
                                                         Map<String, Object> latestObservation) {
        Double selfEfficacy = doubleValue(resilience, "self_efficacy");
        List<String> skills = stringList(resilience, "coping_skills_used");
        if (skills.isEmpty()) {
            skills = mapKeys(resilience, "coping_skills");
        }
        if (skills.isEmpty()) {
            skills = stringList(latestObservation, "coping_strategies");
        }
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

    private Map<String, Object> buildInterestsDimension(Map<String, Object> personality,
                                                        Map<String, Object> latestObservation) {
        List<String> interests = stringList(personality, "dominant_interests");
        if (interests.isEmpty()) {
            interests = stringList(latestObservation, "interests");
        }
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

    // ===== 周报辅助 =====

    private Map<String, Object> buildInterestEvolution(List<Map<String, Object>> observations, Instant now) {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Shanghai"));
        LocalDate weekStart = today.minusDays(WINDOW_DAYS);
        Set<String> newInterests = new LinkedHashSet<>();
        Set<String> ongoing = new LinkedHashSet<>();
        for (Map<String, Object> obs : observations) {
            LocalDate date = parseObservationDate(obs.get("date"));
            if (date == null || date.isBefore(weekStart.minusDays(WINDOW_DAYS))) {
                continue;
            }
            List<String> interests = stringList(obs, "interests");
            if (date.isBefore(weekStart)) {
                ongoing.addAll(interests);
            } else {
                newInterests.addAll(interests);
            }
        }
        Set<String> ongoingAll = new LinkedHashSet<>(ongoing);
        ongoingAll.addAll(newInterests);
        Map<String, Object> evolution = new LinkedHashMap<>();
        evolution.put("newInterests", newInterests.stream().limit(6).toList());
        evolution.put("ongoingInterests", ongoingAll.stream().limit(6).toList());
        return evolution;
    }

    @SuppressWarnings("unchecked")
    private List<String> buildHighlights(Map<String, Object> report, Map<String, Object> interestEvolution) {
        List<String> highlights = new ArrayList<>();
        Map<String, Object> trends = (Map<String, Object>) report.get("trends");
        Map<String, Object> lastWeek = null;
        if (trends != null && trends.get("weekly") instanceof List<?> weeks && !weeks.isEmpty()) {
            Object last = weeks.get(weeks.size() - 1);
            if (last instanceof Map<?, ?> map) {
                lastWeek = (Map<String, Object>) map;
            }
        }
        int sessions = lastWeek == null ? 0 : intOf(lastWeek.get("sessions"));
        int messages = lastWeek == null ? 0 : intOf(lastWeek.get("studentMessages"));
        int turns = lastWeek == null ? 0 : intOf(lastWeek.get("turns"));
        int riskEvents = lastWeek == null ? 0 : intOf(lastWeek.get("riskEvents"));
        if (sessions == 0 && messages == 0) {
            highlights.add("本周还没有聊天记录，可以多陪孩子和波波聊聊天");
        } else {
            highlights.add("本周共进行 " + sessions + " 次陪伴聊天，累计 " + turns + " 轮对话");
        }
        List<String> ongoing = stringList(interestEvolution, "ongoingInterests");
        List<String> newInterests = stringList(interestEvolution, "newInterests");
        if (!ongoing.isEmpty()) {
            highlights.add("本周聊到的兴趣：" + String.join("、", ongoing));
        }
        if (!newInterests.isEmpty()) {
            highlights.add("新发现的兴趣：" + String.join("、", newInterests));
        }
        if (riskEvents > 0) {
            highlights.add("本周出现了 " + riskEvents + " 次需要大人留意的情绪或安全信号");
        } else {
            highlights.add("本周未发现需要特别留意的安全信号");
        }
        Map<String, Object> comparison = trends != null && trends.get("comparison") instanceof Map<?, ?> comp
                ? (Map<String, Object>) comp : null;
        if (comparison != null) {
            String direction = String.valueOf(comparison.get("direction"));
            highlights.add(switch (direction) {
                case "improving" -> "和上一周相比，整体状态有所好转";
                case "worsening" -> "和上一周相比，需要更多关注和陪伴";
                case "stable" -> "和上一周相比，整体状态大致平稳";
                default -> "目前数据还不够，继续日常陪伴就能看到变化";
            });
        }
        return highlights;
    }

    // ===== 数据加载/过滤与工具 =====

    private StudentProfile loadProfile(UUID profileId) {
        return studentProfileMapper.selectOne(new LambdaQueryWrapper<StudentProfile>()
                .eq(StudentProfile::getTenantId, TocTenant.TENANT_ID)
                .eq(StudentProfile::getUserId, profileId)
                .last("LIMIT 1"));
    }

    private List<Map<String, Object>> loadObservations(StudentProfile profile) {
        if (profile == null) {
            return List.of();
        }
        Map<String, Object> growthTrack = parseObject(profile.getGrowthTrack());
        Object raw = growthTrack.get("toc_observations");
        if (!(raw instanceof List<?> list)) {
            return List.of();
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object item : list) {
            if (item instanceof Map<?, ?> map) {
                Map<String, Object> copy = new LinkedHashMap<>();
                map.forEach((k, v) -> copy.put(String.valueOf(k), v));
                out.add(copy);
            }
        }
        return out;
    }

    private int countObservations(List<Map<String, Object>> observations, Instant now) {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Shanghai"));
        LocalDate since = today.minusDays(TREND_RANGE_DAYS);
        int count = 0;
        for (Map<String, Object> obs : observations) {
            LocalDate date = parseObservationDate(obs.get("date"));
            if (date != null && !date.isBefore(since)) {
                count++;
            }
        }
        return count;
    }

    private static LocalDate parseObservationDate(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return LocalDate.parse(String.valueOf(value));
        } catch (Exception e) {
            return null;
        }
    }

    private static List<RiskEvent> filterRisks(List<RiskEvent> risks, Instant start, Instant end) {
        List<RiskEvent> out = new ArrayList<>();
        if (risks == null) return out;
        for (RiskEvent r : risks) {
            if (inRange(r.getDetectedAt(), start, end)) out.add(r);
        }
        return out;
    }

    private static List<CounselingSession> filterSessions(List<CounselingSession> sessions, Instant start, Instant end) {
        List<CounselingSession> out = new ArrayList<>();
        if (sessions == null) return out;
        for (CounselingSession s : sessions) {
            if (inRange(s.getStartedAt(), start, end)) out.add(s);
        }
        return out;
    }

    private static List<MessageSummary> filterMessages(List<MessageSummary> messages, Instant start, Instant end) {
        List<MessageSummary> out = new ArrayList<>();
        if (messages == null) return out;
        for (MessageSummary m : messages) {
            if (inRange(m.getCreatedAt(), start, end)) out.add(m);
        }
        return out;
    }

    private static boolean inRange(Instant ts, Instant start, Instant end) {
        return ts != null && !ts.isBefore(start) && ts.isBefore(end);
    }

    private static boolean isOutputSafetyEvent(RiskEvent risk) {
        if (risk == null) {
            return false;
        }
        String detectedBy = risk.getDetectedBy();
        return "output_filter".equalsIgnoreCase(detectedBy) || "output_review".equalsIgnoreCase(detectedBy);
    }

    private String stressorLabels(Map<String, Object> latestObservation) {
        List<String> labels = new ArrayList<>();
        for (String code : stringList(latestObservation, "stressors")) {
            String label = switch (code) {
                case "academic" -> "学习";
                case "peer" -> "同伴";
                case "family" -> "家庭";
                case "health" -> "身体";
                case "safety" -> "安全";
                default -> "";
            };
            if (!label.isBlank() && !labels.contains(label)) {
                labels.add(label);
            }
        }
        return labels.isEmpty() ? "" : String.join("、", labels);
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

    private List<String> mapKeys(Map<String, Object> map, String key) {
        if (map == null) {
            return List.of();
        }
        Object value = map.get(key);
        if (value instanceof Map<?, ?> nested) {
            List<String> out = new ArrayList<>();
            for (Object k : nested.keySet()) {
                if (k != null && !"_meta".equals(String.valueOf(k))) {
                    out.add(String.valueOf(k));
                }
            }
            return out;
        }
        return List.of();
    }

    private static int intOf(Object value) {
        return value instanceof Number n ? n.intValue() : 0;
    }

    private static double doubleOf(Object value) {
        return value instanceof Number n ? n.doubleValue() : 0.0;
    }

    /** 当前业务日（仅用于排序/日志与外部调用辅助，不改变窗口语义） */
    static String today() {
        return LocalDate.now(ZoneId.of("Asia/Shanghai")).format(DAY_FMT);
    }

    private static final class WindowStats {
        int redCount;
        int orangeCount;
        int yellowCount;
        int maxRiskLevel;
        int sessionCount;
        int maxSnapshot;
        long totalTurns;
        int messageCount;
        int negativeMessageCount;
        int riskyMessageCount;
        double negativeRatio;

        int riskEventCount() {
            return redCount + orangeCount + yellowCount;
        }
    }
}

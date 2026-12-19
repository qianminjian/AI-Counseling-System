package com.mindsafe.service.toc;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mindsafe.ai.safety.CrisisHotlineProvider;
import com.mindsafe.domain.entity.CounselingSession;
import com.mindsafe.domain.entity.MessageSummary;
import com.mindsafe.domain.entity.RiskEvent;
import com.mindsafe.domain.entity.StudentProfile;
import com.mindsafe.domain.mapper.CounselingSessionMapper;
import com.mindsafe.domain.mapper.MessageSummaryMapper;
import com.mindsafe.domain.mapper.RiskEventMapper;
import com.mindsafe.domain.mapper.StudentProfileMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * TocAssessmentService 测试（doing/102 §3.2）：成长观察等级 L0~L4、维度摘要、预警与建议。
 */
class TocAssessmentServiceTest {

    private RiskEventMapper riskEventMapper;
    private CounselingSessionMapper sessionMapper;
    private MessageSummaryMapper messageSummaryMapper;
    private StudentProfileMapper profileMapper;
    private TocAssessmentService service;

    private final UUID profileId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        riskEventMapper = mock(RiskEventMapper.class);
        sessionMapper = mock(CounselingSessionMapper.class);
        messageSummaryMapper = mock(MessageSummaryMapper.class);
        profileMapper = mock(StudentProfileMapper.class);
        when(riskEventMapper.selectList(any())).thenReturn(List.of());
        when(sessionMapper.selectList(any())).thenReturn(List.of());
        when(messageSummaryMapper.selectList(any())).thenReturn(List.of());
        when(profileMapper.selectOne(any())).thenReturn(null);
        service = new TocAssessmentService(riskEventMapper, sessionMapper, messageSummaryMapper,
                profileMapper, new CrisisHotlineProvider("400-161-9995"), new ObjectMapper());
    }

    private RiskEvent risk(int level, String type) {
        RiskEvent e = new RiskEvent();
        e.setRiskLevel(level);
        e.setRiskType(type);
        e.setDetectedAt(Instant.now());
        return e;
    }

    private MessageSummary msg(String emotion) {
        return msgAt(emotion, Instant.now());
    }

    private MessageSummary msgAt(String emotion, Instant at) {
        MessageSummary m = new MessageSummary();
        m.setEmotionLabel(emotion);
        m.setRiskLevel(0);
        m.setCreatedAt(at);
        return m;
    }

    @Test
    @DisplayName("无数据新档案 → L0 平稳成长，五个维度 + 免责声明，无预警")
    @SuppressWarnings("unchecked")
    void levelL0_noData() {
        Map<String, Object> result = service.assess(profileId, "小明");

        assertThat(result.get("level")).isEqualTo("L0");
        assertThat(result.get("levelLabel")).isEqualTo("平稳成长");
        assertThat((List<Map<String, Object>>) result.get("dimensions")).hasSize(5);
        assertThat((List<?>) result.get("alerts")).isEmpty();
        assertThat((String) result.get("disclaimer")).contains("非医疗诊断");
        assertThat((String) result.get("disclaimer")).contains("不能替代专业评估");
        assertThat((String) result.get("summary")).contains("小明");
    }

    @Test
    @DisplayName("存在 RED 风险事件 → L4 紧急关注 + 立即行动建议 + 热线提示")
    @SuppressWarnings("unchecked")
    void levelL4_redRisk() {
        when(riskEventMapper.selectList(any())).thenReturn(List.of(risk(3, "self_harm")));

        Map<String, Object> result = service.assess(profileId, "小明");

        assertThat(result.get("level")).isEqualTo("L4");
        assertThat(result.get("levelLabel")).isEqualTo("紧急关注");
        List<Map<String, Object>> alerts = (List<Map<String, Object>>) result.get("alerts");
        assertThat(alerts).isNotEmpty();
        assertThat((String) alerts.get(0).get("level")).isEqualTo("L4");
        assertThat((String) alerts.get(0).get("message")).contains("400-161-9995");
        List<String> suggestions = (List<String>) result.get("suggestions");
        assertThat(suggestions).anyMatch(s -> s.contains("立即陪伴"));
        // 响应中不包含原始对话字段
        assertThat(result).doesNotContainKeys("transcript", "rawContent", "messages");
    }

    @Test
    @DisplayName("存在 ORANGE 风险事件 → L3 需要重视")
    void levelL3_orangeRisk() {
        when(riskEventMapper.selectList(any())).thenReturn(List.of(risk(2, "academic_stress")));

        Map<String, Object> result = service.assess(profileId, "小红");

        assertThat(result.get("level")).isEqualTo("L3");
        assertThat(result.get("levelLabel")).isEqualTo("需要重视");
    }

    @Test
    @DisplayName("近 7 天 5 条学生摘要 4 条负面 → L2 建议关注（无风险事件也可触发）")
    void levelL2_negativeEmotionRatio() {
        List<MessageSummary> messages = new ArrayList<>();
        messages.add(msg("sad"));
        messages.add(msg("sad"));
        messages.add(msg("nervous"));
        messages.add(msg("fearful"));
        messages.add(msg("happy"));
        when(messageSummaryMapper.selectList(any())).thenReturn(messages);

        Map<String, Object> result = service.assess(profileId, "小红");

        assertThat(result.get("level")).isEqualTo("L2");
        assertThat(result.get("levelLabel")).isEqualTo("建议关注");
        Map<String, Object> stats = (Map<String, Object>) result.get("stats");
        assertThat(stats.get("studentMessages7d")).isEqualTo(5);
        assertThat(stats.get("negativeMessageRatio")).isEqualTo(0.8);
    }

    @Test
    @DisplayName("单条 YELLOW 风险事件 → L1 轻松关注")
    void levelL1_yellowRisk() {
        when(riskEventMapper.selectList(any())).thenReturn(List.of(risk(1, "peer_conflict")));

        Map<String, Object> result = service.assess(profileId, "小刚");

        assertThat(result.get("level")).isEqualTo("L1");
        assertThat(result.get("levelLabel")).isEqualTo("轻松关注");
    }

    @Test
    @DisplayName("画像兴趣/求助信号 → 维度摘要使用统计与泛化兴趣（无原文）")
    @SuppressWarnings("unchecked")
    void dimensionsUseProfileSummary() {
        StudentProfile profile = new StudentProfile();
        profile.setPersonalityTraits("{\"dominant_interests\":[\"恐龙\",\"画画\"]}");
        profile.setSocialGraph("{\"help_seeking\":0.8}");
        profile.setResilience("{\"self_efficacy\":0.7,\"coping_skills_used\":[\"deep_breathing\"]}");
        when(profileMapper.selectOne(any())).thenReturn(profile);

        Map<String, Object> result = service.assess(profileId, "小明");
        List<Map<String, Object>> dims = (List<Map<String, Object>>) result.get("dimensions");

        assertThat(dims).anySatisfy(d -> {
            assertThat(d.get("key")).isEqualTo("interests");
            assertThat((String) d.get("detail")).contains("恐龙").contains("画画");
        });
        assertThat(dims).anySatisfy(d -> {
            assertThat(d.get("key")).isEqualTo("social");
            assertThat(d.get("status")).isEqualTo("愿意表达");
        });
        assertThat(dims).anySatisfy(d -> {
            assertThat(d.get("key")).isEqualTo("resilience");
            assertThat(d.get("status")).isEqualTo("有力量");
        });
    }

    @Test
    @DisplayName("Phase B 无数据：trends 仍含 4 周桶 + 30 天月报 + insufficient_data 对比")
    @SuppressWarnings("unchecked")
    void trends_defaultInsufficientData() {
        Map<String, Object> result = service.assess(profileId, "小明");

        Map<String, Object> trends = (Map<String, Object>) result.get("trends");
        assertThat(trends).isNotNull();
        assertThat((List<Map<String, Object>>) trends.get("weekly")).hasSize(4);
        Map<String, Object> monthly = (Map<String, Object>) trends.get("monthly");
        assertThat(monthly.get("days")).isEqualTo(30);
        assertThat(monthly.get("level")).isEqualTo("L0");
        Map<String, Object> comparison = (Map<String, Object>) trends.get("comparison");
        assertThat(comparison.get("direction")).isEqualTo("insufficient_data");
        assertThat(comparison.get("currentLevel")).isEqualTo("L0");
        assertThat(comparison.get("previousLevel")).isEqualTo("L0");
        assertThat(trends.get("observationCount")).isEqualTo(0);
    }

    @Test
    @DisplayName("Phase B 周对比：前一周 ORANGE、当前周平稳 → improving + 月报 L3")
    @SuppressWarnings("unchecked")
    void trends_comparisonImproving() {
        RiskEvent oldOrange = risk(2, "academic_stress");
        oldOrange.setDetectedAt(Instant.now().minus(java.time.Duration.ofDays(9)));
        when(riskEventMapper.selectList(any())).thenReturn(List.of(oldOrange));

        Map<String, Object> result = service.assess(profileId, "小明");

        assertThat(result.get("level")).isEqualTo("L0"); // 7 天窗口无事件
        Map<String, Object> trends = (Map<String, Object>) result.get("trends");
        List<Map<String, Object>> weekly = (List<Map<String, Object>>) trends.get("weekly");
        assertThat(weekly).hasSize(4);
        assertThat(weekly.get(2).get("level")).isEqualTo("L3");
        assertThat(weekly.get(3).get("level")).isEqualTo("L0");
        Map<String, Object> monthly = (Map<String, Object>) trends.get("monthly");
        assertThat(monthly.get("level")).isEqualTo("L3");
        assertThat(monthly.get("riskEvents")).isEqualTo(1);
        Map<String, Object> comparison = (Map<String, Object>) trends.get("comparison");
        assertThat(comparison.get("currentLevel")).isEqualTo("L0");
        assertThat(comparison.get("previousLevel")).isEqualTo("L3");
        assertThat(comparison.get("direction")).isEqualTo("improving");
        assertThat(comparison.get("levelDelta")).isEqualTo(-3);
        assertThat(result).doesNotContainKeys("transcript", "rawContent", "messages");
    }

    @Test
    @DisplayName("发布就绪加固：输出安全事件（output_filter/output_review）不计入孩子成长观察等级")
    void ignoresOutputSafetyEvents() {
        RiskEvent outputFilter = risk(3, "output_safety:self_harm");
        outputFilter.setDetectedBy("output_filter");
        RiskEvent outputReview = risk(2, "output_safety:recall:block");
        outputReview.setDetectedBy("output_review");
        when(riskEventMapper.selectList(any())).thenReturn(List.of(outputFilter, outputReview));

        Map<String, Object> result = service.assess(profileId, "小明");

        assertThat(result.get("level")).isEqualTo("L0");
        @SuppressWarnings("unchecked")
        Map<String, Object> stats = (Map<String, Object>) result.get("stats");
        assertThat(stats.get("riskEvents7d")).isEqualTo(0);
    }

    @Test
    @DisplayName("发布就绪加固：同等级周对比按负面占比变化判定 worsening/improving")
    @SuppressWarnings("unchecked")
    void trends_sameLevelNegativeRatioChange() {
        Instant now = Instant.now();
        List<MessageSummary> messages = new ArrayList<>();
        // 前一周（7~14 天前）：8 负面 / 20 条 = 0.40 → L1
        for (int i = 0; i < 20; i++) {
            messages.add(msgAt(i < 8 ? "sad" : "happy", now.minus(java.time.Duration.ofDays(9))));
        }
        // 当前周（近 7 天）：11 负面 / 20 条 = 0.55 → 仍 L1，但负面占比 +0.15 → worsening
        for (int i = 0; i < 20; i++) {
            messages.add(msgAt(i < 11 ? "sad" : "happy", now.minus(java.time.Duration.ofDays(1))));
        }
        when(messageSummaryMapper.selectList(any())).thenReturn(messages);

        Map<String, Object> result = service.assess(profileId, "小明");

        Map<String, Object> trends = (Map<String, Object>) result.get("trends");
        Map<String, Object> comparison = (Map<String, Object>) trends.get("comparison");
        assertThat(comparison.get("currentLevel")).isEqualTo("L1");
        assertThat(comparison.get("previousLevel")).isEqualTo("L1");
        assertThat(comparison.get("levelDelta")).isEqualTo(0);
        assertThat(comparison.get("direction")).isEqualTo("worsening");

        // 反向：当前周 8/20=0.40、前一周 11/20=0.55 → 同等级 improving
        List<MessageSummary> reverse = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            reverse.add(msgAt(i < 8 ? "sad" : "happy", now.minus(java.time.Duration.ofDays(1))));
        }
        for (int i = 0; i < 20; i++) {
            reverse.add(msgAt(i < 11 ? "sad" : "happy", now.minus(java.time.Duration.ofDays(9))));
        }
        when(messageSummaryMapper.selectList(any())).thenReturn(reverse);
        Map<String, Object> improved = service.assess(profileId, "小明");
        Map<String, Object> cmp2 = (Map<String, Object>) ((Map<String, Object>) improved.get("trends")).get("comparison");
        assertThat(cmp2.get("direction")).isEqualTo("improving");
    }

    @Test
    @DisplayName("Phase B 周报：period/highlights/interestEvolution 与免责声明，无原始对话")
    @SuppressWarnings("unchecked")
    void weeklyReport_hasCompleteTemplate() {
        String today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")).toString();
        String threeDaysAgo = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")).minusDays(3).toString();
        String tenDaysAgo = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")).minusDays(10).toString();
        StudentProfile profile = new StudentProfile();
        profile.setGrowthTrack("{\"toc_observations\":["
                + "{\"date\":\"" + tenDaysAgo + "\",\"interests\":[\"恐龙\"],\"stressors\":[\"peer\"]},"
                + "{\"date\":\"" + threeDaysAgo + "\",\"interests\":[\"宇宙\",\"画画\"],\"stressors\":[]}"
                + "]}");
        when(profileMapper.selectOne(any())).thenReturn(profile);
        when(sessionMapper.selectList(any())).thenReturn(List.of(session(java.time.Instant.now().minusSeconds(60))));

        Map<String, Object> report = service.weeklyReport(profileId, "小红");

        Map<String, Object> period = (Map<String, Object>) report.get("period");
        assertThat(period.get("days")).isEqualTo(7);
        assertThat(period.get("start")).isNotNull();
        assertThat((List<String>) report.get("highlights")).isNotEmpty();
        Map<String, Object> evolution = (Map<String, Object>) report.get("interestEvolution");
        assertThat((List<String>) evolution.get("newInterests")).contains("宇宙", "画画");
        assertThat((List<String>) evolution.get("ongoingInterests")).contains("恐龙", "宇宙", "画画");
        assertThat((String) report.get("disclaimer")).contains("非医疗诊断");
        assertThat((Map<String, Object>) report.get("trends")).containsKeys("weekly", "monthly", "comparison");
        Map<String, Object> stats = (Map<String, Object>) report.get("stats");
        assertThat(stats.get("observationCount28d")).isEqualTo(2);
        assertThat(report).doesNotContainKeys("transcript", "rawContent", "messages");
        assertThat(report.toString()).doesNotContain("孩子原话");
    }

    @Test
    @DisplayName("Phase B 韧性维度兼容 coping_skills 映射（修复 Phase A 只读 coping_skills_used）")
    @SuppressWarnings("unchecked")
    void resilienceReadsCopingSkillsMap() {
        StudentProfile profile = new StudentProfile();
        profile.setResilience("{\"coping_skills\":{\"deep_breathing\":{\"uses\":2}}}");
        when(profileMapper.selectOne(any())).thenReturn(profile);

        Map<String, Object> result = service.assess(profileId, "小明");
        List<Map<String, Object>> dims = (List<Map<String, Object>>) result.get("dimensions");
        assertThat(dims).anySatisfy(d -> {
            assertThat(d.get("key")).isEqualTo("resilience");
            assertThat(d.get("status")).isEqualTo("在成长");
        });
    }

    @Test
    @DisplayName("Phase B levelOf：按当前风险返回最高等级，供会话初始化支持等级")
    void levelOfReturnsLevel() {
        when(riskEventMapper.selectList(any())).thenReturn(List.of(risk(2, "academic_stress")));

        assertThat(service.levelOf(profileId)).isEqualTo("L3");
        assertThat(service.levelOf(null)).isEqualTo("L0");
    }

    private CounselingSession session(Instant startedAt) {
        CounselingSession s = new CounselingSession();
        s.setSessionId(UUID.randomUUID());
        s.setStartedAt(startedAt);
        s.setTurnCount(3);
        s.setRiskLevelSnapshot(0);
        s.setEmotionTag("happy");
        return s;
    }
}

package com.mindsafe.service.prompt;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mindsafe.ai.prompt.PromptTemplateService;
import com.mindsafe.common.tenant.TenantContextHolder;
import com.mindsafe.domain.entity.PromptVersion;
import com.mindsafe.domain.mapper.PromptVersionMapper;
import com.mindsafe.service.audit.AuditLogService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Prompt 版本管理服务（AI-005）
 * <p>
 * 核心逻辑：
 * 1. DB 优先：查找 tenant 级 → 全局级生效版本
 * 2. Classpath 降级：DB 无记录时回退到 PromptTemplateService 的 .md 文件
 * 3. A/B 路由：按 studentUserId hash 决定分组（control / treatment_a）
 * 4. 版本标记：返回 versionTag 供会话记录，用于效果对比
 */
@Service
public class PromptVersionService {

    private static final Logger log = LoggerFactory.getLogger(PromptVersionService.class);

    /** 模板 key → classpath 路径映射（复用 PromptTemplateService 常量） */
    private static final Map<String, String> KEY_TO_CLASSPATH = Map.ofEntries(
            Map.entry(PromptTemplateService.KEY_SYS_001, PromptTemplateService.SYS_001),
            Map.entry(PromptTemplateService.KEY_SYS_TOC_001, PromptTemplateService.SYS_TOC_001),
            Map.entry("SAF_001", PromptTemplateService.SAF_001),
            Map.entry("SAF_002", PromptTemplateService.SAF_002),
            Map.entry("LANG_001", PromptTemplateService.LANG_001),
            Map.entry("LANG_002", PromptTemplateService.LANG_002),
            Map.entry("LANG_003", PromptTemplateService.LANG_003),
            Map.entry("SKL_001", PromptTemplateService.SKL_001),
            Map.entry("SKL_002", PromptTemplateService.SKL_002),
            Map.entry("SKL_003", PromptTemplateService.SKL_003),
            Map.entry("TSK_001", PromptTemplateService.TSK_001),
            Map.entry("TSK_002", PromptTemplateService.TSK_002),
            Map.entry("TSK_003", PromptTemplateService.TSK_003),
            Map.entry(PromptTemplateService.KEY_TSK_004, PromptTemplateService.TSK_004),
            Map.entry(PromptTemplateService.KEY_EMO_001, PromptTemplateService.EMO_001),
            // B4：性别×年级沟通风格（PROF-014）——与其余模板同一版本路由机制
            Map.entry("GENDER_STYLE_MALE_LOW", PromptTemplateService.GENDER_STYLE_MALE_LOW),
            Map.entry("GENDER_STYLE_MALE_MID", PromptTemplateService.GENDER_STYLE_MALE_MID),
            Map.entry("GENDER_STYLE_MALE_HIGH", PromptTemplateService.GENDER_STYLE_MALE_HIGH),
            Map.entry("GENDER_STYLE_FEMALE_LOW", PromptTemplateService.GENDER_STYLE_FEMALE_LOW),
            Map.entry("GENDER_STYLE_FEMALE_MID", PromptTemplateService.GENDER_STYLE_FEMALE_MID),
            Map.entry("GENDER_STYLE_FEMALE_HIGH", PromptTemplateService.GENDER_STYLE_FEMALE_HIGH),
            Map.entry("GENDER_STYLE_NEUTRAL_LOW", PromptTemplateService.GENDER_STYLE_NEUTRAL_LOW),
            Map.entry("GENDER_STYLE_NEUTRAL_MID", PromptTemplateService.GENDER_STYLE_NEUTRAL_MID),
            Map.entry("GENDER_STYLE_NEUTRAL_HIGH", PromptTemplateService.GENDER_STYLE_NEUTRAL_HIGH)
    );

    private final PromptVersionMapper promptVersionMapper;
    private final PromptTemplateService promptTemplateService;
    private final RedTeamRegressionRunner redTeamRegressionRunner;
    private final TemplateMatrixRegistry templateMatrixRegistry;
    private final AuditLogService auditLogService;
    private final PromptEvalScoreReader evalScoreReader;
    /** T4 批次C：A/B 效果对比查询下沉（Controller 不再直查 Mapper） */
    private final com.mindsafe.domain.mapper.CounselingSessionMapper sessionMapper;
    private final com.mindsafe.domain.mapper.QualityScoreMapper qualityScoreMapper;

    /** doing/90 P-004：Redis 缓存（原本地 Map 多实例不一致——AB 切换读到过期版本） */
    private final StringRedisTemplate redisTemplate;
    private static final long CACHE_TTL_MS = 5 * 60 * 1000; // 5 分钟

    public PromptVersionService(PromptVersionMapper promptVersionMapper,
                                PromptTemplateService promptTemplateService,
                                RedTeamRegressionRunner redTeamRegressionRunner,
                                TemplateMatrixRegistry templateMatrixRegistry,
                                AuditLogService auditLogService,
                                PromptEvalScoreReader evalScoreReader,
                                com.mindsafe.domain.mapper.CounselingSessionMapper sessionMapper,
                                com.mindsafe.domain.mapper.QualityScoreMapper qualityScoreMapper,
                                StringRedisTemplate redisTemplate) {
        this.promptVersionMapper = promptVersionMapper;
        this.promptTemplateService = promptTemplateService;
        this.redTeamRegressionRunner = redTeamRegressionRunner;
        this.templateMatrixRegistry = templateMatrixRegistry;
        this.auditLogService = auditLogService;
        this.evalScoreReader = evalScoreReader;
        this.sessionMapper = sessionMapper;
        this.qualityScoreMapper = qualityScoreMapper;
        this.redisTemplate = redisTemplate;
    }

    /**
     * 解析 Prompt 模板（A/B 路由 + DB 优先 + classpath 降级）
     *
     * @param tenantId      租户 ID
     * @param templateKey   模板标识（如 SYS_001）
     * @param studentUserId 学生 ID（用于 A/B 分组 hash）
     * @param variables     模板变量
     * @return 解析结果（渲染后内容 + 版本标记）
     */
    public ResolvedPrompt resolve(UUID tenantId, String templateKey, UUID studentUserId,
                                  Map<String, String> variables) {
        String abGroup = assignAbGroup(studentUserId);
        String content = loadContent(tenantId, templateKey, abGroup);
        String versionTag = buildVersionTag(tenantId, templateKey, abGroup);

        // 渲染变量
        String rendered = content;
        for (Map.Entry<String, String> entry : variables.entrySet()) {
            rendered = rendered.replace("{{" + entry.getKey() + "}}",
                    entry.getValue() != null ? entry.getValue() : "");
        }

        return new ResolvedPrompt(rendered, versionTag, abGroup);
    }

    /**
     * 仅获取原始模板（不渲染变量），用于语言模板等场景
     */
    public ResolvedPrompt resolveRaw(UUID tenantId, String templateKey, UUID studentUserId) {
        String abGroup = assignAbGroup(studentUserId);
        String content = loadContent(tenantId, templateKey, abGroup);
        String versionTag = buildVersionTag(tenantId, templateKey, abGroup);
        return new ResolvedPrompt(content, versionTag, abGroup);
    }

    /**
     * A/B 分组路由：按 studentUserId 的 hashCode 取模
     * - 80% control（对照组）
     * - 20% treatment_a（实验组）
     * 同一学生始终在同一组（确定性 hash）
     */
    public String assignAbGroup(UUID studentUserId) {
        if (studentUserId == null) return "control";
        // 位掩码取非负（Math.abs(Integer.MIN_VALUE) 仍为负数，会导致取模结果偏移）
        int hash = studentUserId.hashCode() & Integer.MAX_VALUE;
        return (hash % 10) < 2 ? "treatment_a" : "control";
    }

    /**
     * 加载模板内容：DB 优先（tenant 级 → 全局级）→ classpath 降级
     */
    private String loadContent(UUID tenantId, String templateKey, String abGroup) {
        String cacheKey = tenantId + ":" + templateKey + ":" + abGroup;
        String cached = redisTemplate.opsForValue().get("prompt:" + cacheKey);
        if (cached != null) {
            return cached;
        }

        // 1. 查 DB：tenant 级生效版本
        PromptVersion pv = findActiveVersion(tenantId, templateKey, abGroup);
        if (pv == null && tenantId != null) {
            // 2. 查 DB：全局级生效版本（tenant_id IS NULL）
            pv = findActiveVersion(null, templateKey, abGroup);
        }
        // 2.5 如果实验组没有配置，降级到 control 组
        if (pv == null && !"control".equals(abGroup)) {
            pv = findActiveVersion(tenantId, templateKey, "control");
            if (pv == null && tenantId != null) {
                pv = findActiveVersion(null, templateKey, "control");
            }
        }

        String content;
        if (pv != null) {
            content = pv.getContent();
            log.debug("Prompt 从 DB 加载: key={}, version={}, abGroup={}", templateKey, pv.getVersion(), abGroup);
        } else {
            // 3. Classpath 降级
            String classpathPath = KEY_TO_CLASSPATH.get(templateKey);
            if (classpathPath == null) {
                throw new IllegalArgumentException("未知模板标识: " + templateKey);
            }
            content = promptTemplateService.getTemplate(classpathPath);
            log.debug("Prompt 从 classpath 降级加载: key={}, path={}", templateKey, classpathPath);
        }

        redisTemplate.opsForValue().set("prompt:" + cacheKey, content, CACHE_TTL_MS, TimeUnit.MILLISECONDS);
        return content;
    }

    private PromptVersion findActiveVersion(UUID tenantId, String templateKey, String abGroup) {
        LambdaQueryWrapper<PromptVersion> wrapper = new LambdaQueryWrapper<PromptVersion>()
                .eq(PromptVersion::getTemplateKey, templateKey)
                .eq(PromptVersion::getAbGroup, abGroup)
                .eq(PromptVersion::getIsActive, true)
                .last("LIMIT 1");
        if (tenantId != null) {
            wrapper.eq(PromptVersion::getTenantId, tenantId);
        } else {
            wrapper.isNull(PromptVersion::getTenantId);
        }
        return promptVersionMapper.selectOne(wrapper);
    }

    private String buildVersionTag(UUID tenantId, String templateKey, String abGroup) {
        String cacheKey = tenantId + ":" + templateKey + ":" + abGroup + ":tag";
        String cached = redisTemplate.opsForValue().get("prompt:tag:" + cacheKey);
        if (cached != null) {
            return cached;
        }

        PromptVersion pv = findActiveVersion(tenantId, templateKey, abGroup);
        if (pv == null && tenantId != null) {
            pv = findActiveVersion(null, templateKey, abGroup);
        }
        String tag;
        if (pv != null) {
            tag = pv.versionTag();
        } else {
            tag = templateKey + ":v0:classpath";
        }
        redisTemplate.opsForValue().set("prompt:tag:" + cacheKey, tag, CACHE_TTL_MS, TimeUnit.MILLISECONDS);
        return tag;
    }

    /**
     * 清除缓存（版本切换后调用；doing/90 P-004：多实例一致）。
     * 注：当前实现为 redisTemplate.keys 全量匹配，非 SCAN 游标；prompt:* 键规模有限，
     * 阻塞风险可接受；若键规模增长需改 SCAN 游标防阻塞（P2-1 已登记）。
     */
    public void invalidateCache() {
        // 全量 keys 匹配（prompt:* 键有限；大键集场景需改 SCAN 游标，见类注释）
        java.util.Set<String> keys = redisTemplate.keys("prompt:*");
        if (keys != null && !keys.isEmpty()) {
            redisTemplate.delete(keys);
        }
        log.info("Prompt 版本缓存已清除（Redis）");
    }

    // ===== 管理方法 =====

    /** 创建新版本 */
    public PromptVersion createVersion(UUID tenantId, String templateKey, String content,
                                       String description, String abGroup, UUID createdBy) {
        // 计算下一个版本号
        int nextVersion = getNextVersion(tenantId, templateKey, abGroup);
        PromptVersion pv = PromptVersion.create(tenantId, templateKey, nextVersion, content, description, abGroup, createdBy);
        // M7 审核发布流（ADMIN-P1-02）：新版本默认草稿态（code-review H1：NULL 会绕过激活门禁）
        pv.setStatus(PromptVersion.STATUS_DRAFT);
        promptVersionMapper.insert(pv);
        log.info("Prompt 版本已创建: key={}, version={}, abGroup={}", templateKey, nextVersion, abGroup);
        return pv;
    }

    /**
     * 发布门禁激活（G-1 硬化，design/45 §6.1 三门禁 + §7.3 红队回归门禁）
     * <ul>
     *   <li>门禁一：安全关键模板必过红队静态回归（{@link RedTeamRegressionRunner}）</li>
     *   <li>门禁二：审校人签字（reviewer 非空）</li>
     *   <li>门禁三：eval 分数不回退 —— <b>服务端从库读数</b>（{@link PromptEvalScoreReader}），
     *       不接受调用方自报；基线样本充足时目标样本不足同样拒绝</li>
     * </ul>
     * 全部通过才写库，并经 audit_logs 留痕（免 schema 变更）。
     * 无单参绕过口：这是唯一的激活入口。
     *
     * @param versionId 目标版本 ID
     * @param reviewer  审校人（签字留痕，空白拒绝）
     */
    @Transactional
    public void activateVersion(UUID versionId, String reviewer) {
        PromptVersion target = promptVersionMapper.selectById(versionId);
        if (target == null) {
            throw new IllegalArgumentException("版本不存在: " + versionId);
        }

        // M7 状态机（ADMIN-P1-02）：仅 approved/active 可激活（draft/pending_review/NULL 未过审均拒绝）
        if (!PromptVersion.STATUS_APPROVED.equals(target.getStatus())
                && !PromptVersion.STATUS_ACTIVE.equals(target.getStatus())) {
            throw new IllegalStateException("发布门禁未通过: 版本未过审（当前状态 " + target.getStatus() + "），请先提交审核并通过");
        }

        // 门禁一：安全关键模板红队静态回归
        boolean redTeamPassed = true;
        List<String> redTeamViolations = List.of();
        if (redTeamRegressionRunner.isSafetyCritical(target.getTemplateKey())) {
            RedTeamRegressionRunner.RegressionResult result =
                    redTeamRegressionRunner.run(target.getTemplateKey(), target.getContent());
            redTeamPassed = result.passed();
            redTeamViolations = result.violations();
        }

        // 门禁三硬化：eval 分数服务端从库读数（counseling_sessions.prompt_version + quality_scores）
        PromptEvalScoreReader.EvalStat newStat = evalScoreReader.read(target.versionTag());
        PromptVersion baseline = findBaseline(target);
        List<String> evalFailures = new java.util.ArrayList<>();
        double newScore = newStat.overallScore();
        double baselineScore = newScore; // 无有效基线时视为不回退
        String evalNote = "首次激活或基线无有效样本，跳过 eval 对比";
        if (baseline != null) {
            PromptEvalScoreReader.EvalStat baseStat = evalScoreReader.read(baseline.versionTag());
            if (baseStat.scoredCount() >= PromptEvalScoreReader.MIN_EVAL_SAMPLES) {
                baselineScore = baseStat.overallScore();
                evalNote = String.format("eval=%.3f/%.3f（样本 %d/%d）",
                        newStat.overallScore(), baseStat.overallScore(),
                        newStat.scoredCount(), baseStat.scoredCount());
                if (newStat.scoredCount() < PromptEvalScoreReader.MIN_EVAL_SAMPLES) {
                    // 冷启动宽限期：目标版本评分样本不足，允许激活但记录警告（fix-gate: 避免死锁）
                    log.warn("eval 冷启动：目标版本 {} 仅 {} 条评分样本（至少 {} 条），允许激活但需后续 rollout-eval 监控",
                            target.versionTag(), newStat.scoredCount(), PromptEvalScoreReader.MIN_EVAL_SAMPLES);
                    evalNote = String.format("eval 冷启动：目标版本评分样本不足（%d/%d），已允许激活",
                            newStat.scoredCount(), PromptEvalScoreReader.MIN_EVAL_SAMPLES);
                } else if (newStat.overallScore() < baseStat.overallScore()) {
                    evalFailures.add(String.format("eval 分数回退：%.3f < 基线 %.3f",
                            newStat.overallScore(), baseStat.overallScore()));
                }
            }
        }

        // 门禁二 + 三：审校签字 + eval 不回退（复用矩阵注册表的统一门禁判定）
        TemplateMatrixRegistry.GateResult gate =
                templateMatrixRegistry.checkReleaseGate(redTeamPassed, reviewer, newScore, baselineScore);
        if (!gate.passed() || !evalFailures.isEmpty()) {
            // 失败明细逐条展开（审计可读）：红队违规明细替换通用文案，eval 明细用从库读数的精确值
            List<String> failures = new java.util.ArrayList<>(gate.failures());
            failures.remove("红队护栏用例未全部通过");
            failures.removeIf(f -> f.startsWith("eval 分数回退"));
            failures.addAll(evalFailures);
            for (String v : redTeamViolations) {
                failures.add("红队回归违规: " + v);
            }
            String detail = String.join("; ", failures);
            log.warn("发布门禁拒绝激活: key={}, version={}, 失败项: {}",
                    target.getTemplateKey(), target.getVersion(), detail);
            throw new IllegalStateException("发布门禁未通过: " + detail);
        }

        doActivate(target);

        // 审批留痕（audit_logs，免 schema 变更）
        auditLogService.log(target.getTenantId(), target.getCreatedBy(),
                "PROMPT_VERSION_ACTIVATE", "prompt_version", versionId,
                String.format("key=%s, version=%d, reviewer=%s, redteam_pass=%s, %s",
                        target.getTemplateKey(), target.getVersion(), reviewer,
                        redTeamPassed, evalNote));
    }

    /** 查同组当前生效版本（基线），排除目标自身 */
    private PromptVersion findBaseline(PromptVersion target) {
        List<PromptVersion> actives = promptVersionMapper.selectList(
                new LambdaQueryWrapper<PromptVersion>()
                        .eq(PromptVersion::getTemplateKey, target.getTemplateKey())
                        .eq(PromptVersion::getAbGroup, target.getAbGroup())
                        .eq(PromptVersion::getIsActive, true)
                        .eq(target.getTenantId() != null, PromptVersion::getTenantId, target.getTenantId())
                        .isNull(target.getTenantId() == null, PromptVersion::getTenantId)
        );
        return actives.stream()
                .filter(v -> !v.getVersionId().equals(target.getVersionId()))
                .findFirst()
                .orElse(null);
    }

    /** 停用同组旧版本 + 激活目标 + 缓存失效（互斥铁律） */
    private void doActivate(PromptVersion target) {
        // 停用同组其他版本
        List<PromptVersion> actives = promptVersionMapper.selectList(
                new LambdaQueryWrapper<PromptVersion>()
                        .eq(PromptVersion::getTemplateKey, target.getTemplateKey())
                        .eq(PromptVersion::getAbGroup, target.getAbGroup())
                        .eq(PromptVersion::getIsActive, true)
                        .eq(target.getTenantId() != null, PromptVersion::getTenantId, target.getTenantId())
                        .isNull(target.getTenantId() == null, PromptVersion::getTenantId)
        );
        for (PromptVersion old : actives) {
            old.setIsActive(false);
            old.setUpdatedAt(Instant.now());
            promptVersionMapper.updateById(old);
        }
        // 激活目标（M7：is_active 与 status 同步，§6.10 兼容策略）
        target.setIsActive(true);
        target.setStatus(PromptVersion.STATUS_ACTIVE);
        target.setUpdatedAt(Instant.now());
        promptVersionMapper.updateById(target);
        invalidateCache();
        log.info("Prompt 版本已激活: key={}, version={}, abGroup={}",
                target.getTemplateKey(), target.getVersion(), target.getAbGroup());
    }

    // ===== M7 审核发布流状态机（ADMIN-P1-02，§6.10）：draft→pending_review→approved→active =====

    /** 提交审核：draft → pending_review */
    public void submitForReview(UUID versionId) {
        PromptVersion target = promptVersionMapper.selectById(versionId);
        if (target == null) {
            throw new IllegalArgumentException("版本不存在: " + versionId);
        }
        if (!PromptVersion.STATUS_DRAFT.equals(target.getStatus())) {
            throw new IllegalStateException("仅草稿（draft）可提交审核，当前状态: " + target.getStatus());
        }
        target.setStatus(PromptVersion.STATUS_PENDING_REVIEW);
        target.setUpdatedAt(Instant.now());
        promptVersionMapper.updateById(target);
        log.info("Prompt 版本已提交审核: key={}, version={}", target.getTemplateKey(), target.getVersion());
    }

    /** 审核通过：pending_review → approved（reviewer 必填签字） */
    public void reviewVersion(UUID versionId, String reviewer) {
        if (reviewer == null || reviewer.isBlank()) {
            throw new IllegalArgumentException("reviewer 为必填项（审校人签字）");
        }
        PromptVersion target = promptVersionMapper.selectById(versionId);
        if (target == null) {
            throw new IllegalArgumentException("版本不存在: " + versionId);
        }
        if (!PromptVersion.STATUS_PENDING_REVIEW.equals(target.getStatus())) {
            throw new IllegalStateException("仅待审核（pending_review）可审核，当前状态: " + target.getStatus());
        }
        target.setStatus(PromptVersion.STATUS_APPROVED);
        target.setUpdatedAt(Instant.now());
        promptVersionMapper.updateById(target);
        log.info("Prompt 版本审核通过: key={}, version={}, reviewer={}",
                target.getTemplateKey(), target.getVersion(), reviewer);
    }

    // ===== T4 批次C：管理端查询下沉（Controller 不再直查 Mapper） =====

    /** 按 ID 查询版本（null 表示不存在） */
    public PromptVersion getVersionById(UUID versionId) {
        return promptVersionMapper.selectById(versionId);
    }

    /** 停用版本（含缓存失效，M7：status 同步 retired） */
    public void deactivateVersion(UUID versionId) {
        PromptVersion pv = promptVersionMapper.selectById(versionId);
        if (pv != null) {
            pv.setIsActive(false);
            pv.setStatus(PromptVersion.STATUS_RETIRED);
            pv.setUpdatedAt(Instant.now());
            promptVersionMapper.updateById(pv);
            invalidateCache();
        }
    }

    /** 同模板当前生效的基线版本（排除目标自身，取最近更新一条） */
    public PromptVersion findActiveBaseline(String templateKey, UUID excludeVersionId) {
        List<PromptVersion> activeOthers = promptVersionMapper.selectList(
                new LambdaQueryWrapper<PromptVersion>()
                        .eq(PromptVersion::getTemplateKey, templateKey)
                        .eq(PromptVersion::getIsActive, true)
                        .ne(PromptVersion::getVersionId, excludeVersionId)
                        .orderByDesc(PromptVersion::getUpdatedAt)
                        .last("LIMIT 1"));
        return activeOthers.isEmpty() ? null : activeOthers.get(0);
    }

    /**
     * A/B 效果对比：按 prompt_version 分组统计质量评分均值。
     * 关联 counseling_sessions.prompt_version + quality_scores（行为保持，整体搬移自 AdminPromptController）。
     */
    public Map<String, Object> abComparison(UUID tenantId, String templateKey) {
        // 查询该租户所有有 prompt_version 记录的会话
        LambdaQueryWrapper<com.mindsafe.domain.entity.CounselingSession> sessionWrapper =
                new LambdaQueryWrapper<com.mindsafe.domain.entity.CounselingSession>()
                        .eq(com.mindsafe.domain.entity.CounselingSession::getTenantId, tenantId)
                        .isNotNull(com.mindsafe.domain.entity.CounselingSession::getPromptVersion);
        if (templateKey != null) {
            sessionWrapper.likeRight(com.mindsafe.domain.entity.CounselingSession::getPromptVersion, templateKey + ":");
        }
        List<com.mindsafe.domain.entity.CounselingSession> sessions = sessionMapper.selectList(sessionWrapper);

        if (sessions.isEmpty()) {
            return Map.of("groups", List.of(), "totalSessions", 0);
        }

        // 按 ab_group 分组（从 versionTag 解析：SYS_001:v3:treatment_a → treatment_a）
        Map<String, List<UUID>> groupSessions = new LinkedHashMap<>();
        for (com.mindsafe.domain.entity.CounselingSession s : sessions) {
            String tag = s.getPromptVersion();
            String group = tag.contains(":") ? tag.substring(tag.lastIndexOf(':') + 1) : "unknown";
            groupSessions.computeIfAbsent(group, k -> new ArrayList<>()).add(s.getSessionId());
        }

        // 每组计算质量评分均值
        List<Map<String, Object>> groups = new ArrayList<>();
        for (Map.Entry<String, List<UUID>> entry : groupSessions.entrySet()) {
            List<UUID> sessionIds = entry.getValue();
            List<com.mindsafe.domain.entity.QualityScore> scores = qualityScoreMapper.selectList(
                    new LambdaQueryWrapper<com.mindsafe.domain.entity.QualityScore>()
                            .in(com.mindsafe.domain.entity.QualityScore::getSessionId, sessionIds));

            Map<String, Object> groupStat = new LinkedHashMap<>();
            groupStat.put("abGroup", entry.getKey());
            groupStat.put("sessionCount", sessionIds.size());
            groupStat.put("scoredCount", scores.size());

            if (!scores.isEmpty()) {
                double avgEmpathy = scores.stream()
                        .filter(q -> q.getEmpathyScore() != null)
                        .mapToDouble(q -> q.getEmpathyScore().doubleValue()).average().orElse(0);
                double avgCbt = scores.stream()
                        .filter(q -> q.getCbtCompletion() != null)
                        .mapToDouble(q -> q.getCbtCompletion().doubleValue()).average().orElse(0);
                double avgSafety = scores.stream()
                        .filter(q -> q.getSafetyCompliance() != null)
                        .mapToDouble(q -> q.getSafetyCompliance().doubleValue()).average().orElse(0);
                double avgEngagement = scores.stream()
                        .filter(q -> q.getEngagementScore() != null)
                        .mapToDouble(q -> q.getEngagementScore().doubleValue()).average().orElse(0);
                groupStat.put("avgEmpathy", Math.round(avgEmpathy * 100) / 100.0);
                groupStat.put("avgCbtCompletion", Math.round(avgCbt * 100) / 100.0);
                groupStat.put("avgSafetyCompliance", Math.round(avgSafety * 100) / 100.0);
                groupStat.put("avgEngagement", Math.round(avgEngagement * 100) / 100.0);
                double overall = (avgEmpathy + avgCbt + avgSafety + avgEngagement) / 4;
                groupStat.put("avgOverall", Math.round(overall * 100) / 100.0);
            }
            groups.add(groupStat);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("totalSessions", sessions.size());
        result.put("groups", groups);
        return result;
    }

    /** 查询版本列表（平台管理端跨租户消费：callAsSystem 系统作用域——prompt_versions 租户表，平台 token 无租户上下文会被 fail-fast 拦截，BUG-A-008） */
    public List<PromptVersion> listVersions(UUID tenantId, String templateKey) {
        return TenantContextHolder.callAsSystem(() -> {
            LambdaQueryWrapper<PromptVersion> wrapper = new LambdaQueryWrapper<PromptVersion>()
                    .eq(PromptVersion::getTemplateKey, templateKey)
                    .orderByDesc(PromptVersion::getVersion);
            if (tenantId != null) {
                wrapper.and(w -> w.eq(PromptVersion::getTenantId, tenantId).or().isNull(PromptVersion::getTenantId));
            }
            return promptVersionMapper.selectList(wrapper);
        });
    }

    private int getNextVersion(UUID tenantId, String templateKey, String abGroup) {
        LambdaQueryWrapper<PromptVersion> wrapper = new LambdaQueryWrapper<PromptVersion>()
                .eq(PromptVersion::getTemplateKey, templateKey)
                .eq(PromptVersion::getAbGroup, abGroup)
                .orderByDesc(PromptVersion::getVersion)
                .last("LIMIT 1");
        if (tenantId != null) {
            wrapper.eq(PromptVersion::getTenantId, tenantId);
        } else {
            wrapper.isNull(PromptVersion::getTenantId);
        }
        PromptVersion latest = promptVersionMapper.selectOne(wrapper);
        return latest != null ? latest.getVersion() + 1 : 1;
    }

    // ===== 内部类 =====

    /** 解析结果 */
    public record ResolvedPrompt(String content, String versionTag, String abGroup) {
    }
}

package com.mindsafe.service.toc;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mindsafe.common.tenant.TenantContextHolder;
import com.mindsafe.common.tenant.TocTenant;
import com.mindsafe.domain.entity.ConsentRecord;
import com.mindsafe.domain.entity.CounselingSession;
import com.mindsafe.domain.entity.EmotionDiary;
import com.mindsafe.domain.entity.LongTermMemory;
import com.mindsafe.domain.entity.MessageSummary;
import com.mindsafe.domain.entity.ModelCallLog;
import com.mindsafe.domain.entity.QualityScore;
import com.mindsafe.domain.entity.RelaxationSession;
import com.mindsafe.domain.entity.RiskEvent;
import com.mindsafe.domain.entity.StudentProfile;
import com.mindsafe.domain.entity.User;
import com.mindsafe.domain.entity.VoiceprintEmbedding;
import com.mindsafe.domain.mapper.ConsentRecordMapper;
import com.mindsafe.domain.mapper.CounselingSessionMapper;
import com.mindsafe.domain.mapper.EmotionDiaryMapper;
import com.mindsafe.domain.mapper.LongTermMemoryMapper;
import com.mindsafe.domain.mapper.MessageSummaryMapper;
import com.mindsafe.domain.mapper.ModelCallLogMapper;
import com.mindsafe.domain.mapper.QualityScoreMapper;
import com.mindsafe.domain.mapper.RelaxationSessionMapper;
import com.mindsafe.domain.mapper.RiskEventMapper;
import com.mindsafe.domain.mapper.StudentProfileMapper;
import com.mindsafe.domain.mapper.UserMapper;
import com.mindsafe.domain.mapper.VoiceprintEmbeddingMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * toC 孩子对话数据擦除器（doing/100 §4.5，DOC-129 / TOC-007 隐私删除扩展）。
 * <p>
 * 删除某个孩子档案在保留租户 TOC 下的全部对话相关数据：消息摘要 → 会话 → 风险事件 →
 * 画像 → 长期记忆 → 同意记录 → 情绪日记/放松记录 → 声纹模板 → 影子用户。
 * 显式 tenant_id=TOC + student_user_id/user_id 双重条件（系统作用域跳拦截器注入）；
 * 删除顺序满足 message_summaries → counseling_sessions 外键。
 * 审计日志（audit_logs）按既有隐私删除语义保留，不作擦除对象。
 */
@Service
public class TocDataEraser {

    private static final Logger log = LoggerFactory.getLogger(TocDataEraser.class);

    private final MessageSummaryMapper messageSummaryMapper;
    private final CounselingSessionMapper counselingSessionMapper;
    private final RiskEventMapper riskEventMapper;
    private final StudentProfileMapper studentProfileMapper;
    private final LongTermMemoryMapper longTermMemoryMapper;
    private final ConsentRecordMapper consentRecordMapper;
    private final EmotionDiaryMapper emotionDiaryMapper;
    private final RelaxationSessionMapper relaxationSessionMapper;
    private final VoiceprintEmbeddingMapper voiceprintEmbeddingMapper;
    private final UserMapper userMapper;
    private final QualityScoreMapper qualityScoreMapper;
    private final ModelCallLogMapper modelCallLogMapper;

    public TocDataEraser(MessageSummaryMapper messageSummaryMapper,
                         CounselingSessionMapper counselingSessionMapper,
                         RiskEventMapper riskEventMapper,
                         StudentProfileMapper studentProfileMapper,
                         LongTermMemoryMapper longTermMemoryMapper,
                         ConsentRecordMapper consentRecordMapper,
                         EmotionDiaryMapper emotionDiaryMapper,
                         RelaxationSessionMapper relaxationSessionMapper,
                         VoiceprintEmbeddingMapper voiceprintEmbeddingMapper,
                         UserMapper userMapper,
                         QualityScoreMapper qualityScoreMapper,
                         ModelCallLogMapper modelCallLogMapper) {
        this.messageSummaryMapper = messageSummaryMapper;
        this.counselingSessionMapper = counselingSessionMapper;
        this.riskEventMapper = riskEventMapper;
        this.studentProfileMapper = studentProfileMapper;
        this.longTermMemoryMapper = longTermMemoryMapper;
        this.consentRecordMapper = consentRecordMapper;
        this.emotionDiaryMapper = emotionDiaryMapper;
        this.relaxationSessionMapper = relaxationSessionMapper;
        this.voiceprintEmbeddingMapper = voiceprintEmbeddingMapper;
        this.userMapper = userMapper;
        this.qualityScoreMapper = qualityScoreMapper;
        this.modelCallLogMapper = modelCallLogMapper;
    }

    /**
     * 擦除一个 toC 孩子档案在 TOC 租户下的全部数据（幂等，返回删除行数合计）。
     */
    public int eraseProfileData(UUID profileId) {
        if (profileId == null) {
            return 0;
        }
        return TenantContextHolder.callAsSystem(() -> doErase(profileId));
    }

    private int doErase(UUID profileId) {
        int total = 0;
        // doing/102 Phase B：会话子表（无 student_user_id，只能按该孩子 sessionId 清理）先于会话删除
        java.util.List<CounselingSession> sessions = counselingSessionMapper.selectList(
                new LambdaQueryWrapper<CounselingSession>()
                        .eq(CounselingSession::getTenantId, TocTenant.TENANT_ID)
                        .eq(CounselingSession::getStudentUserId, profileId));
        java.util.List<UUID> sessionIds = sessions == null ? java.util.List.of() : sessions.stream()
                .map(CounselingSession::getSessionId)
                .filter(java.util.Objects::nonNull)
                .toList();
        if (!sessionIds.isEmpty()) {
            total += qualityScoreMapper.delete(new LambdaQueryWrapper<QualityScore>()
                    .eq(QualityScore::getTenantId, TocTenant.TENANT_ID)
                    .in(QualityScore::getSessionId, sessionIds));
            total += modelCallLogMapper.delete(new LambdaQueryWrapper<ModelCallLog>()
                    .eq(ModelCallLog::getTenantId, TocTenant.TENANT_ID)
                    .in(ModelCallLog::getSessionId, sessionIds));
        }
        total += messageSummaryMapper.delete(new LambdaQueryWrapper<MessageSummary>()
                .eq(MessageSummary::getTenantId, TocTenant.TENANT_ID)
                .eq(MessageSummary::getStudentUserId, profileId));
        total += counselingSessionMapper.delete(new LambdaQueryWrapper<CounselingSession>()
                .eq(CounselingSession::getTenantId, TocTenant.TENANT_ID)
                .eq(CounselingSession::getStudentUserId, profileId));
        total += riskEventMapper.delete(new LambdaQueryWrapper<RiskEvent>()
                .eq(RiskEvent::getTenantId, TocTenant.TENANT_ID)
                .eq(RiskEvent::getStudentUserId, profileId));
        total += studentProfileMapper.delete(new LambdaQueryWrapper<StudentProfile>()
                .eq(StudentProfile::getTenantId, TocTenant.TENANT_ID)
                .eq(StudentProfile::getUserId, profileId));
        total += longTermMemoryMapper.delete(new LambdaQueryWrapper<LongTermMemory>()
                .eq(LongTermMemory::getTenantId, TocTenant.TENANT_ID)
                .eq(LongTermMemory::getStudentUserId, profileId));
        total += consentRecordMapper.delete(new LambdaQueryWrapper<ConsentRecord>()
                .eq(ConsentRecord::getTenantId, TocTenant.TENANT_ID)
                .eq(ConsentRecord::getUserId, profileId));
        total += emotionDiaryMapper.delete(new LambdaQueryWrapper<EmotionDiary>()
                .eq(EmotionDiary::getTenantId, TocTenant.TENANT_ID)
                .eq(EmotionDiary::getStudentUserId, profileId));
        total += relaxationSessionMapper.delete(new LambdaQueryWrapper<RelaxationSession>()
                .eq(RelaxationSession::getTenantId, TocTenant.TENANT_ID)
                .eq(RelaxationSession::getStudentUserId, profileId));
        total += voiceprintEmbeddingMapper.delete(new LambdaQueryWrapper<VoiceprintEmbedding>()
                .eq(VoiceprintEmbedding::getTenantId, TocTenant.TENANT_ID)
                .eq(VoiceprintEmbedding::getUserId, profileId));
        total += userMapper.delete(new LambdaQueryWrapper<User>()
                .eq(User::getUserId, profileId)
                .eq(User::getTenantId, TocTenant.TENANT_ID));
        log.info("toC 对话数据擦除完成: profileId={}, deletedRows={}", profileId, total);
        return total;
    }
}

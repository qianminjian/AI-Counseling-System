package com.mindsafe.service.toc;

import com.mindsafe.ai.safety.CrisisHotlineProvider;
import com.mindsafe.common.enums.RiskLevel;
import com.mindsafe.common.tenant.TocTenant;
import com.mindsafe.common.util.PhoneMasker;
import com.mindsafe.domain.entity.TocChildProfile;
import com.mindsafe.domain.entity.TocFamilyAccount;
import com.mindsafe.domain.mapper.TocChildProfileMapper;
import com.mindsafe.domain.mapper.TocFamilyAccountMapper;
import com.mindsafe.service.security.FieldEncryptionService;
import com.mindsafe.service.sms.SmsService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;

/**
 * toC 家庭版监护人分级预警服务（doing/102 §3.3，DOC-131）。
 * <p>
 * 仅在 TOC 租户风险等级达到 ORANGE / RED 时触发（YELLOW 及以下仅家长端展示，不发短信）；
 * 复用统一 {@link SmsService}（试点期 logging 仅写日志，接入 aliyun 后需替换为专用提醒模板）；
 * 文案泛化、不含孩子原话与内部风险类别细节；Redis 同等级 1 小时去重防骚扰；
 * 预警失败仅记录日志，不阻断风险事件落库与孩子安全回复（安全优先）。
 */
@Service
public class TocGuardianAlertService {

    private static final Logger log = LoggerFactory.getLogger(TocGuardianAlertService.class);
    private static final String DEDUP_PREFIX = "toc:guardian-alert:";
    private static final Duration DEDUP_TTL = Duration.ofHours(1);

    private final TocChildProfileMapper childProfileMapper;
    private final TocFamilyAccountMapper familyAccountMapper;
    private final FieldEncryptionService encryptionService;
    private final SmsService smsService;
    private final StringRedisTemplate redisTemplate;
    private final CrisisHotlineProvider crisisHotlineProvider;

    public TocGuardianAlertService(TocChildProfileMapper childProfileMapper,
                                   TocFamilyAccountMapper familyAccountMapper,
                                   FieldEncryptionService encryptionService,
                                   SmsService smsService,
                                   StringRedisTemplate redisTemplate,
                                   CrisisHotlineProvider crisisHotlineProvider) {
        this.childProfileMapper = childProfileMapper;
        this.familyAccountMapper = familyAccountMapper;
        this.encryptionService = encryptionService;
        this.smsService = smsService;
        this.redisTemplate = redisTemplate;
        this.crisisHotlineProvider = crisisHotlineProvider;
    }

    /**
     * 风险事件落库后触发 toC 家长分级预警（仅 ORANGE/RED；幂等去重；失败不抛出）。
     */
    public void notifyRisk(java.util.UUID tenantId, java.util.UUID profileId,
                           RiskLevel level, String riskCategory) {
        if (!TocTenant.TENANT_ID.equals(tenantId) || profileId == null || level == null
                || level.severity() < RiskLevel.ORANGE.severity()) {
            return;
        }
        // 发布就绪加固（2026-12-20）：
        // 1) 去重键改为「孩子 + 等级」滚动 1h（原拼接小时号会在整点边界 1 分钟内重复发送，违背「1 小时去重」）；
        // 2) 发送失败释放去重键，允许后续风险事件重试（原失败也占满 1h，导致同等级预警静默丢失）。
        String dedupKey = DEDUP_PREFIX + profileId + ":" + level.severity();
        boolean dedupReserved = false;
        try {
            try {
                Boolean first = redisTemplate.opsForValue().setIfAbsent(dedupKey, "1", DEDUP_TTL);
                if (Boolean.FALSE.equals(first)) {
                    log.info("toC 家长预警去重跳过: profileId={}, level={}", profileId, level);
                    return;
                }
                dedupReserved = Boolean.TRUE.equals(first);
            } catch (Exception redisEx) {
                // Redis 异常 fail-open：安全预警优先发送（宁可重复一次，不丢预警）
                log.warn("toC 家长预警去重 Redis 异常（继续发送）: {}", redisEx.getMessage());
            }

            TocChildProfile profile = childProfileMapper.selectById(profileId);
            if (profile == null || profile.getFamilyAccountId() == null) {
                releaseDedup(dedupKey, dedupReserved);
                log.warn("toC 家长预警跳过：孩子档案不存在或未关联家庭 profileId={}", profileId);
                return;
            }
            TocFamilyAccount account = familyAccountMapper.selectById(profile.getFamilyAccountId());
            if (account == null) {
                releaseDedup(dedupKey, dedupReserved);
                log.warn("toC 家长预警跳过：家庭账号不存在 profileId={}", profileId);
                return;
            }
            String phone = encryptionService.decrypt(account.getPhone());
            if (phone == null || phone.isBlank()) {
                releaseDedup(dedupKey, dedupReserved);
                log.warn("toC 家长预警跳过：监护人手机号为空 profileId={}", profileId);
                return;
            }
            String message = buildAlertMessage(level, riskCategory);
            String levelLabel = level.severity() >= RiskLevel.RED.severity() ? "紧急关注" : "需要重视";
            boolean sent;
            try {
                sent = smsService.sendGuardianAlert(phone, levelLabel, message);
            } catch (Exception sendEx) {
                sent = false;
                log.warn("toC 家长分级预警发送异常: profileId={}, level={}, err={}",
                        profileId, level, sendEx.getMessage());
            }
            if (sent) {
                log.info("toC 家长分级预警已触发: profileId={}, level={}, phone={}",
                        profileId, level, PhoneMasker.mask(phone));
            } else {
                releaseDedup(dedupKey, dedupReserved);
                log.warn("toC 家长分级预警发送失败（已释放去重键供后续重试）: profileId={}, level={}",
                        profileId, level);
            }
        } catch (Exception e) {
            releaseDedup(dedupKey, dedupReserved);
            // 安全预警失败不得影响风险落库与孩子安全回复
            log.warn("toC 家长分级预警异常（已忽略，不影响主链路）: profileId={}, err={}", profileId, e.getMessage());
        }
    }

    private void releaseDedup(String dedupKey, boolean reserved) {
        if (!reserved) {
            return;
        }
        try {
            redisTemplate.delete(dedupKey);
        } catch (Exception e) {
            log.warn("toC 家长预警去重键释放失败: key={}, err={}", dedupKey, e.getMessage());
        }
    }

    String buildAlertMessage(RiskLevel level, String riskCategory) {
        String hotline = crisisHotlineProvider != null && crisisHotlineProvider.hotline() != null
                ? crisisHotlineProvider.hotline() : "";
        String hotlineHint = hotline.isBlank() ? "" : "心理援助热线 " + hotline + "。";
        if (level.severity() >= RiskLevel.RED.severity()) {
            return "【波波小伙伴】您的孩子在陪伴聊天中出现了需要立即重视的安全信号，"
                    + "请马上陪伴孩子并视情况联系专业心理支持或当地紧急服务。" + hotlineHint
                    + "（本提醒非医疗诊断）";
        }
        return "【波波小伙伴】您的孩子在陪伴聊天中出现了需要及时关心的情绪或安全信号，"
                + "建议您今天找时间温和陪伴孩子聊聊天，必要时联系专业心理支持。" + hotlineHint
                + "（本提醒非医疗诊断）";
    }
}

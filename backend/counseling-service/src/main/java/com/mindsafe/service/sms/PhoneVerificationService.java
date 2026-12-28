package com.mindsafe.service.sms;

import com.mindsafe.common.dto.ErrorCode;
import com.mindsafe.common.exception.BizException;
import com.mindsafe.common.util.PhoneMasker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 手机验证码服务（AUTH-013）
 * <p>
 * 流程：生成 6 位验证码 → 通过 SmsService 发送成功 → Redis 存储（5 分钟 TTL）→ 校验。
 * 防刷：同一手机号 60 秒内不可重复发送；验证 5 次失败即废码（O3 防爆破）。
 */
@Service
public class PhoneVerificationService {

    private static final Logger log = LoggerFactory.getLogger(PhoneVerificationService.class);

    private static final String CODE_KEY_PREFIX = "sms:code:";
    private static final String COOLDOWN_KEY_PREFIX = "sms:cooldown:";
    private static final int CODE_LENGTH = 6;
    private static final int CODE_TTL_MINUTES = 5;
    private static final int COOLDOWN_SECONDS = 60;
    private static final String ATTEMPT_KEY_PREFIX = "sms:attempt:";
    private static final int MAX_ATTEMPTS = 5;   // O3：5 次失败即废码，防暴力枚举

    /**
     * TOC-050：验证码写入 + 清除旧失败计数单脚本原子执行（SET EX + DEL），
     * 避免两步之间异常/中断导致新验证码沿用旧失败计数。
     */
    private static final DefaultRedisScript<Long> STORE_CODE_SCRIPT = new DefaultRedisScript<>(
            "redis.call('set', KEYS[1], ARGV[1], 'EX', ARGV[2]) "
                    + "redis.call('del', KEYS[2]) "
                    + "return 1",
            Long.class);

    /**
     * TOC-050：验证码校验单脚本原子执行——同一脚本内检查失败次数、比对验证码、成功 compare-and-delete
     * 消费，或失败计数 INCR + 首次 EXPIRE 并在第 5 次失败时立即废码。修复原实现：
     * (1) attempts 的 get→set 丢失更新（并发可绕过 5 次上限）；
     * (2) 校验/计数/消费非原子（第 5 次失败后验证码仍留存至下一次调用）。
     * 返回：1=通过并已消费；0=验证码错误已计数；-1=验证码不存在/已过期；
     * -2=失败次数已超限并已废码；-3=本次失败达到上限并已废码。
     */
    private static final DefaultRedisScript<Long> VERIFY_CODE_SCRIPT = new DefaultRedisScript<>(
            "local stored = redis.call('get', KEYS[1]) "
                    + "if not stored then return -1 end "
                    + "local maxAttempts = tonumber(ARGV[2]) "
                    + "local attempts = tonumber(redis.call('get', KEYS[2]) or '0') "
                    + "if not attempts then attempts = 0 end "
                    + "if attempts >= maxAttempts then "
                    + "  redis.call('del', KEYS[1]); redis.call('del', KEYS[2]); return -2 "
                    + "end "
                    + "if stored == ARGV[1] then "
                    + "  redis.call('del', KEYS[1]); redis.call('del', KEYS[2]); return 1 "
                    + "end "
                    + "local n = redis.call('incr', KEYS[2]) "
                    + "if n == 1 then redis.call('expire', KEYS[2], ARGV[3]) end "
                    + "if n >= maxAttempts then "
                    + "  redis.call('del', KEYS[1]); redis.call('del', KEYS[2]); return -3 "
                    + "end "
                    + "return 0",
            Long.class);

    private final StringRedisTemplate redisTemplate;
    private final SmsService smsService;
    private final SecureRandom random = new SecureRandom();

    public PhoneVerificationService(StringRedisTemplate redisTemplate, SmsService smsService) {
        this.redisTemplate = redisTemplate;
        this.smsService = smsService;
    }

    /**
     * 发送验证码到指定手机号。
     *
     * @param phone   手机号
     * @param purpose 用途（如 "家长身份验证"）
     */
    public void sendCode(String phone, String purpose) {
        validatePhone(phone);

        // TOC-049：Redis setIfAbsent 原子抢占 60 秒冷却键（原 hasKey + 发送后 set 非原子，
        // 并发请求可同时通过检查重复发短信/验证码互相覆盖）；发送失败/异常时释放冷却键，
        // 保持 P2-3「失败不占冷却键」语义。
        String cooldownKey = COOLDOWN_KEY_PREFIX + phone;
        Boolean acquired = redisTemplate.opsForValue()
                .setIfAbsent(cooldownKey, "1", COOLDOWN_SECONDS, TimeUnit.SECONDS);
        if (Boolean.FALSE.equals(acquired)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "发送过于频繁，请 60 秒后重试");
        }
        boolean cooldownReserved = Boolean.TRUE.equals(acquired);

        // 生成验证码
        String code = generateCode();

        boolean sent;
        try {
            sent = smsService.sendVerificationCode(phone, code, purpose);
        } catch (RuntimeException e) {
            releaseCooldown(cooldownKey, cooldownReserved);
            throw e;
        }
        if (!sent) {
            releaseCooldown(cooldownKey, cooldownReserved);
            throw new BizException(ErrorCode.INTERNAL_ERROR, "短信发送失败，请稍后重试");
        }

        // 发送成功：原子写入验证码（5 分钟有效）并清除旧失败计数（TOC-050：SET EX + DEL 单脚本）
        try {
            String codeKey = CODE_KEY_PREFIX + phone;
            String attemptKey = ATTEMPT_KEY_PREFIX + phone;
            redisTemplate.execute(STORE_CODE_SCRIPT, List.of(codeKey, attemptKey),
                    code, String.valueOf(CODE_TTL_MINUTES * 60L));
        } catch (RuntimeException e) {
            releaseCooldown(cooldownKey, cooldownReserved);
            throw e;
        }

        log.info("验证码已发送: phone={}, purpose={}", PhoneMasker.mask(phone), purpose);
    }

    /** 发送失败/写入异常时释放已抢占的冷却键（best-effort，避免 60s 内无法重试） */
    private void releaseCooldown(String cooldownKey, boolean reserved) {
        if (!reserved) {
            return;
        }
        try {
            redisTemplate.delete(cooldownKey);
        } catch (Exception e) {
            log.warn("验证码冷却键释放失败: key={}, error={}", cooldownKey, e.getMessage());
        }
    }

    /**
     * 校验验证码（O3 防爆破：同一手机号最多 5 次失败尝试，超限即废码）。
     * 验证成功后立即删除 code + attempt（一次性，防重放）。
     *
     * @param phone 手机号
     * @param code  用户输入的验证码
     * @return 验证是否通过
     */
    public boolean verifyCode(String phone, String code) {
        if (phone == null || code == null) return false;

        String codeKey = CODE_KEY_PREFIX + phone;
        String attemptKey = ATTEMPT_KEY_PREFIX + phone;
        // TOC-050：校验 + 失败计数/立即废码 + 成功消费合并为单脚本原子执行
        Long result = redisTemplate.execute(VERIFY_CODE_SCRIPT, List.of(codeKey, attemptKey),
                code.trim(), String.valueOf(MAX_ATTEMPTS), String.valueOf(CODE_TTL_MINUTES * 60L));
        if (result == null) {
            return false;
        }
        if (result == 1L) {
            return true;
        }
        if (result == -2L || result == -3L) {
            log.warn("验证码暴力尝试锁定: phone={}, attempts={}", PhoneMasker.mask(phone), MAX_ATTEMPTS);
        }
        return false;
    }

    private String generateCode() {
        int bound = (int) Math.pow(10, CODE_LENGTH);
        int num = random.nextInt(bound);
        return String.format("%0" + CODE_LENGTH + "d", num);
    }

    private void validatePhone(String phone) {
        if (phone == null || !phone.matches("^1[3-9]\\d{9}$")) {
            throw new BizException(ErrorCode.PARAM_INVALID, "手机号格式不正确");
        }
    }
}

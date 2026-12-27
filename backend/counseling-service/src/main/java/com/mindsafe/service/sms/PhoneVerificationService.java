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
     * TOC-049：验证码一次性原子消费脚本——仅当当前存储值与校验值一致时 DEL，
     * 防并发重放同一验证码（同 TocAuthService TOC-UP-033）。
     */
    private static final DefaultRedisScript<Long> CONSUME_CODE_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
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

        // 发送成功：存储验证码（5 分钟有效）+ 清除旧失败计数（冷却键已在发送前原子抢占）
        try {
            String codeKey = CODE_KEY_PREFIX + phone;
            String attemptKey = ATTEMPT_KEY_PREFIX + phone;
            redisTemplate.opsForValue().set(codeKey, code, CODE_TTL_MINUTES, TimeUnit.MINUTES);
            redisTemplate.delete(attemptKey);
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

        // O3：失败计数检查
        String attemptVal = redisTemplate.opsForValue().get(attemptKey);
        int attempts = attemptVal != null ? Integer.parseInt(attemptVal) : 0;
        if (attempts >= MAX_ATTEMPTS) {
            // 超限废码：删除验证码，确保攻击者无法继续尝试
            redisTemplate.delete(codeKey);
            redisTemplate.delete(attemptKey);
            log.warn("验证码暴力尝试锁定: phone={}, attempts={}", PhoneMasker.mask(phone), attempts);
            return false;
        }

        String stored = redisTemplate.opsForValue().get(codeKey);

        if (stored == null) {
            return false; // 过期或未发送
        }
        if (!stored.equals(code.trim())) {
            // O3：失败计数 +1，TTL 对齐验证码有效期（5 分钟）
            redisTemplate.opsForValue().set(attemptKey, String.valueOf(attempts + 1),
                    CODE_TTL_MINUTES, TimeUnit.MINUTES);
            return false;
        }

        // TOC-049：验证成功后用 Lua compare-and-delete 原子消费验证码（防并发重放同一验证码，
        // 也避免无条件 DEL 误删并发新码）；再清失败计数
        Long consumed = redisTemplate.execute(CONSUME_CODE_SCRIPT, List.of(codeKey), stored);
        if (consumed == null || consumed != 1L) {
            return false;
        }
        redisTemplate.delete(attemptKey);
        return true;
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

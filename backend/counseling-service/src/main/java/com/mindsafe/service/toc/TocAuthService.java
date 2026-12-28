package com.mindsafe.service.toc;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mindsafe.common.dto.ErrorCode;
import com.mindsafe.common.exception.BizException;
import com.mindsafe.common.util.PhoneMasker;
import com.mindsafe.domain.entity.TocFamilyAccount;
import com.mindsafe.domain.mapper.TocFamilyAccountMapper;
import com.mindsafe.service.auth.LoginRateLimiter;
import com.mindsafe.service.security.FieldEncryptionService;
import com.mindsafe.service.sms.SmsService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.EnvironmentAware;
import org.springframework.core.env.Environment;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * toC 家庭账号服务（doing/85 TOC-001，toC-AC-1）
 * <p>
 * 手机号验证码注册/登录，独立于校园账号体系（与 ParentAccount/family_code 解耦）。
 * 验证码：Redis 5 分钟 TTL（前缀 toccode:），60s 重发限制；登录成功后由
 * Controller 层签发 JWT（userType=toc_parent，tenantId=null 平台级）。
 */
@Service
public class TocAuthService implements EnvironmentAware, LoginRateLimiter {

    private static final Logger log = LoggerFactory.getLogger(TocAuthService.class);

    /** 验证码 Redis key 前缀 */
    private static final String CODE_KEY_PREFIX = "toccode:";

    /** 验证码有效期 */
    private static final Duration CODE_TTL = Duration.ofMinutes(5);

    /** 重发冷却 */
    private static final Duration RESEND_COOLDOWN = Duration.ofSeconds(60);

    /** 同一验证码最多校验失败次数（发布就绪加固：防 6 位验证码爆破） */
    private static final int MAX_CODE_ATTEMPTS = 5;

    /**
     * TOC-UP-043：速率限制单次 Lua 原子 INCR + 首次 EXPIRE，避免非原子 INCR/EXPIRE 之间
     * 异常或进程中断导致计数键无 TTL 永久锁定同一手机号。
     */
    private static final DefaultRedisScript<Long> RATE_LIMIT_SCRIPT = new DefaultRedisScript<>(
            "local c = redis.call('incr', KEYS[1]) "
                    + "if c == 1 then redis.call('expire', KEYS[1], ARGV[1]) end "
                    + "return c",
            Long.class);

    /**
     * TOC-050：验证码校验单脚本原子执行（同 toB PhoneVerificationService）——同一脚本内检查失败次数、
     * 比对验证码、成功 compare-and-delete 消费，或失败计数 INCR + 首次 EXPIRE 并在第 5 次失败立即废码。
     * 修复原实现「先 GET 比较、再单独消费/INCR」读取与写入分离（并发正确码可与第 5 次失败交错成功）。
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

    /**
     * TOC-050：验证码写入 + 清除旧失败计数单脚本原子执行（SET EX + DEL），
     * 避免两步之间异常/中断导致新验证码沿用旧失败计数。
     */
    private static final DefaultRedisScript<Long> STORE_CODE_SCRIPT = new DefaultRedisScript<>(
            "redis.call('set', KEYS[1], ARGV[1], 'EX', ARGV[2]) "
                    + "redis.call('del', KEYS[2]) "
                    + "return 1",
            Long.class);

    private static final String PHONE_REGEX = "^1\\d{10}$";

    /** 登录/注册速率限制（P1） */
    private static final String RATE_KEY_PREFIX = "ratelimit:toc:auth:";
    private static final int RATE_MAX_ATTEMPTS = 10;
    private static final Duration RATE_WINDOW = Duration.ofMinutes(1);

    private Environment environment;

    private final TocFamilyAccountMapper accountMapper;
    private final StringRedisTemplate redisTemplate;
    private final FieldEncryptionService encryptionService;
    private final SmsService smsService;

    public TocAuthService(TocFamilyAccountMapper accountMapper, StringRedisTemplate redisTemplate,
                          FieldEncryptionService encryptionService, SmsService smsService) {
        this.accountMapper = accountMapper;
        this.redisTemplate = redisTemplate;
        this.encryptionService = encryptionService;
        this.smsService = smsService;
    }

    @Override
    public void setEnvironment(Environment environment) {
        this.environment = environment;
    }

    /**
     * 发送验证码（注册/登录共用）：60s 重发冷却 + 5 分钟有效。
     * 验证码明文仅 dev/test profile 回显（P0-3：生产接入短信通道后无回显）。
     */
    public Map<String, Object> sendCode(String phone) {
        validatePhone(phone);
        rateLimitCheck(phone);
        String cooldownKey = CODE_KEY_PREFIX + phone + ":cd";
        // TOC-UP-028：Redis SETNX 原子抢占 60s 冷却键，避免并发请求同时通过检查造成重复发短信/验证码互相覆盖
        Boolean acquired = redisTemplate.opsForValue()
                .setIfAbsent(cooldownKey, String.valueOf(System.currentTimeMillis()), RESEND_COOLDOWN);
        if (Boolean.FALSE.equals(acquired)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "发送过于频繁，请 60 秒后再试");
        }
        boolean cooldownReserved = Boolean.TRUE.equals(acquired);
        String code = String.format("%06d", ThreadLocalRandom.current().nextInt(1000000));
        // 复用统一 SmsService：logging（试点默认）仅写日志/aliyun 真实发送；发送失败释放冷却键
        boolean sent;
        try {
            sent = smsService.sendVerificationCode(phone, code, "toC 家庭版登录");
        } catch (RuntimeException e) {
            releaseCooldown(cooldownKey, cooldownReserved);
            throw e;
        }
        if (!sent) {
            releaseCooldown(cooldownKey, cooldownReserved);
            throw new BizException(ErrorCode.INTERNAL_ERROR, "短信发送失败，请稍后重试");
        }
        try {
            String codeKey = CODE_KEY_PREFIX + phone;
            // TOC-050：SET EX + DEL 原子写入新验证码并清除旧失败计数
            redisTemplate.execute(STORE_CODE_SCRIPT, List.of(codeKey, codeKey + ":attempts"),
                    code, String.valueOf(CODE_TTL.toSeconds()));
        } catch (RuntimeException e) {
            releaseCooldown(cooldownKey, cooldownReserved);
            throw e;
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("phone", maskPhone(phone));
        result.put("expiresInSeconds", CODE_TTL.toSeconds());
        // TOC-GATE-001：试点期 SMS_PROVIDER=logging 时回显验证码（便于注册登录联调，接入 aliyun 真实短信后自动移除）
        if (isLoggingSmsProvider()) {
            result.put("code", code);
        }
        return result;
    }

    /** 发送失败/写入异常时释放已抢占的冷却键（best-effort，避免 60s 内无法重试） */
    private void releaseCooldown(String cooldownKey, boolean reserved) {
        if (!reserved) {
            return;
        }
        try {
            redisTemplate.delete(cooldownKey);
        } catch (Exception e) {
            // 冷却键释放失败不掩盖原始发送异常/业务错误，记录现场供排查
            log.warn("toC 验证码冷却键释放失败: key={}, error={}", cooldownKey, e.getMessage());
        }
    }

    /**
     * 是否 logging 短信通道（试点演示回显条件；aliyun 真实短信不回显）。
     * doing/102 Phase B：新增 mindsafe.sms.logging.echo-code（默认 true 保持试点联调；
     * 商用/关闭日志回显时设 MINDSAFE_SMS_LOGGING_ECHO_CODE=false）。
     */
    private boolean isLoggingSmsProvider() {
        if (environment == null) {
            return true;
        }
        boolean logging = "logging".equalsIgnoreCase(environment.getProperty("mindsafe.sms.provider", "logging"));
        boolean echoEnabled = !"false".equalsIgnoreCase(
                environment.getProperty("mindsafe.sms.logging.echo-code", "true"));
        return logging && echoEnabled;
    }

    /**
     * 注册：手机号 + 验证码 → 创建家庭账号，返回账号信息（token 由 Controller 签发）。
     * P0-4：手机号经 FieldEncryptionService 加密后存储（ENCRYPTION_ENABLED=false 时明文透传）。
     */
    public TocFamilyAccount register(String phone, String code) {
        validatePhone(phone);
        rateLimitCheck(phone);
        verifyCode(phone, code);
        // TOC-UP-044：手机号是登录唯一检索键——使用确定性加密（启用加密后同一手机号密文可复现，
        // 登录/重复注册/唯一约束等值比较才成立；随机 IV 会导致登录查不到账号且重复注册绕过唯一性）
        String encryptedPhone = encryptionService.encryptDeterministic(phone);
        TocFamilyAccount existing = accountMapper.selectOne(
                new LambdaQueryWrapper<TocFamilyAccount>().eq(TocFamilyAccount::getPhone, encryptedPhone));
        if (existing != null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "该手机号已注册，请直接登录");
        }
        TocFamilyAccount account = new TocFamilyAccount();
        account.setFamilyAccountId(UUID.randomUUID());
        account.setPhone(encryptedPhone);
        account.setStatus(TocFamilyAccount.STATUS_ACTIVE);
        Instant now = Instant.now();
        account.setCreatedAt(now);
        account.setUpdatedAt(now);
        try {
            accountMapper.insert(account);
        } catch (DuplicateKeyException e) {
            // 并发注册唯一约束兜底：转业务错误（原会落兜底 500）
            throw new BizException(ErrorCode.PARAM_INVALID, "该手机号已注册，请直接登录");
        }
        // 响应/会话使用明文手机号（控制器与 TocAuthProvider 负责脱敏）；库内保持加密值
        account.setPhone(phone);
        return account;
    }

    /**
     * 登录：手机号 + 验证码（已注册账号），返回账号信息（token 由 Controller 签发）。
     * P0-4：查询前对输入手机号执行与存储时相同的 encrypt 操作匹配。
     */
    public TocFamilyAccount login(String phone, String code) {
        validatePhone(phone);
        rateLimitCheck(phone);
        verifyCode(phone, code);
        TocFamilyAccount account = accountMapper.selectOne(
                new LambdaQueryWrapper<TocFamilyAccount>().eq(TocFamilyAccount::getPhone,
                        encryptionService.encryptDeterministic(phone)));
        if (account == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "账号不存在，请先注册");
        }
        if (!TocFamilyAccount.STATUS_ACTIVE.equals(account.getStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "账号已禁用");
        }
        account.setPhone(decryptPhone(account.getPhone()));
        return account;
    }

    /** 按账号 ID 查询（me/隔离校验用）；手机号解密为明文返回（调用方负责脱敏）。 */
    public TocFamilyAccount getById(UUID familyAccountId) {
        TocFamilyAccount account = accountMapper.selectById(familyAccountId);
        if (account != null) {
            account.setPhone(decryptPhone(account.getPhone()));
        }
        return account;
    }

    private String decryptPhone(String phone) {
        if (phone == null) {
            return null;
        }
        String plain = encryptionService.decrypt(phone);
        return plain == null ? phone : plain;
    }

    private void verifyCode(String phone, String code) {
        if (code == null || !code.matches("^\\d{6}$")) {
            throw new BizException(ErrorCode.PARAM_INVALID, "验证码为 6 位数字");
        }
        String codeKey = CODE_KEY_PREFIX + phone;
        String attemptsKey = codeKey + ":attempts";
        // TOC-050：校验 + 失败计数/立即废码 + 成功消费合并为单脚本原子执行
        Long result = redisTemplate.execute(VERIFY_CODE_SCRIPT, List.of(codeKey, attemptsKey),
                code, String.valueOf(MAX_CODE_ATTEMPTS), String.valueOf(CODE_TTL.toSeconds()));
        if (result != null && result == 1L) {
            return;
        }
        if (result != null && (result == -2L || result == -3L)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "验证码错误次数过多，请重新获取");
        }
        throw new BizException(ErrorCode.PARAM_INVALID, "验证码错误或已过期");
    }

    private static void validatePhone(String phone) {
        if (phone == null || !phone.matches(PHONE_REGEX)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "手机号格式非法");
        }
    }

    private static String maskPhone(String phone) {
        return PhoneMasker.mask(phone);
    }

    // ===== LoginRateLimiter 适配（doing/89 N-001） =====

    @Override
    public void checkLockout(String identifier) {
        rateLimitCheck(identifier);
    }

    @Override
    public void recordFailure(String identifier) {
        // 有意 no-op（审计 03-P1-3 契约声明）：频率窗口模型不按失败计数锁定
        // （每分钟 10 次已覆盖爆破防护，窗口自动过期无持久计数），见 LoginRateLimiter javadoc
    }

    @Override
    public void clearFailures(String identifier) {
        // 有意 no-op：频率窗口自动过期，无需显式清零（见 LoginRateLimiter javadoc 契约说明）
    }

    /** P1 速率限制：同一手机号每分钟最多 10 次认证请求 */
    private void rateLimitCheck(String phone) {
        if (phone == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "手机号格式非法");
        }
        String key = RATE_KEY_PREFIX + phone;
        Long count = redisTemplate.execute(RATE_LIMIT_SCRIPT, List.of(key), String.valueOf(RATE_WINDOW.toSeconds()));
        if (count != null && count > RATE_MAX_ATTEMPTS) {
            throw new BizException(ErrorCode.PARAM_INVALID, "操作过于频繁，请稍后再试");
        }
    }
}

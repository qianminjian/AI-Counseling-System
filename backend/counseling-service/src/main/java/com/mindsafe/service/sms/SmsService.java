package com.mindsafe.service.sms;

/**
 * 短信服务抽象接口（AUTH-013）
 * <p>
 * 可插拔实现：开发环境用 {@link LoggingSmsService}（仅日志），
 * 生产环境替换为阿里云 SMS / 腾讯云 SMS 实现。
 */
public interface SmsService {

    /**
     * 发送短信验证码。
     *
     * @param phone   目标手机号（已脱敏存储，此处为明文）
     * @param code    验证码（4-6 位数字）
     * @param purpose 用途描述（如 "家长身份验证"）
     * @return 是否发送成功
     */
    boolean sendVerificationCode(String phone, String code, String purpose);

    /**
     * doing/102 Phase B：发送 toC 家长安全提醒（非验证码；专用模板/日志通道）。
     * 默认实现兼容旧服务：委托验证码方法（logging 试点可接受；aliyun 覆写为专用模板）。
     *
     * @param phone      监护人手机号
     * @param levelLabel 预警等级文案（紧急关注/需要重视，不含内部风险类别）
     * @param message    泛化提醒文案（不含孩子原话/PII，供日志渠道使用）
     * @return 是否发送成功
     */
    default boolean sendGuardianAlert(String phone, String levelLabel, String message) {
        return sendVerificationCode(phone, message, "toC 儿童陪伴安全提醒");
    }
}

package com.mindsafe.service.sms;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.mindsafe.common.util.PhoneMasker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.UUID;

/**
 * 阿里云短信服务实现（生产环境）
 * <p>
 * 激活条件：mindsafe.sms.provider=aliyun
 * 使用阿里云 Dysmsapi 2017-05-25 版本，V3 签名（ACS3-HMAC-SHA256）。
 * 无额外 SDK 依赖，基于 Java 21 HttpClient。
 * <p>
 * doing/102 Phase B：家长安全提醒使用独立模板（{@code mindsafe.sms.aliyun.alert-template-code}，
 * 环境变量 MINDSAFE_SMS_ALIYUN_ALERT_TEMPLATE_CODE，模板变量 {@code level}）；未配置专用模板时
 * <b>拒绝发送</b>并记录错误，禁止把提醒文案塞进验证码模板造成误发。
 */
@Service
@ConditionalOnProperty(name = "mindsafe.sms.provider", havingValue = "aliyun")
public class AliyunSmsService implements SmsService {

    private static final Logger log = LoggerFactory.getLogger(AliyunSmsService.class);
    private static final String ENDPOINT = "https://dysmsapi.aliyuncs.com";
    private static final DateTimeFormatter ISO8601 = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'");

    /** ARCH-010 D1：统一 ObjectMapper 单例（Spring 容器，消除手写拼接的转义风险） */
    private final ObjectMapper objectMapper;

    public AliyunSmsService(ObjectMapper objectMapper) {
        this(objectMapper, HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build());
    }

    /** 测试/定制构造器：HttpClient 可注入（单测避免真实网络请求） */
    AliyunSmsService(ObjectMapper objectMapper, HttpClient httpClient) {
        this.objectMapper = objectMapper;
        this.httpClient = httpClient;
    }

    @Value("${mindsafe.sms.aliyun.access-key-id}")
    private String accessKeyId;

    @Value("${mindsafe.sms.aliyun.access-key-secret}")
    private String accessKeySecret;

    @Value("${mindsafe.sms.aliyun.sign-name}")
    private String signName;

    @Value("${mindsafe.sms.aliyun.template-code}")
    private String templateCode;

    /** doing/102 Phase B：家长安全提醒专用模板（可选；未配置时不误发验证码模板） */
    @Value("${mindsafe.sms.aliyun.alert-template-code:}")
    private String alertTemplateCode;

    private final HttpClient httpClient;

    /**
     * 启动校验（R-04）：选定 aliyun 提供商时四项基础凭证必须非空，否则 fail-fast。
     */
    @PostConstruct
    void validateCredentials() {
        StringBuilder missing = new StringBuilder();
        if (isBlank(accessKeyId)) { missing.append(" access-key-id"); }
        if (isBlank(accessKeySecret)) { missing.append(" access-key-secret"); }
        if (isBlank(signName)) { missing.append(" sign-name"); }
        if (isBlank(templateCode)) { missing.append(" template-code"); }
        if (missing.length() > 0) {
            throw new IllegalStateException(
                    "[FATAL] 短信提供商为 aliyun 但以下凭证未配置：" + missing.toString().trim()
                            + "。请配置 MINDSAFE_SMS_ALIYUN_* 环境变量，或将 MINDSAFE_SMS_PROVIDER 改为 logging。");
        }
        if (isBlank(alertTemplateCode)) {
            log.warn("[SMS] 未配置 MINDSAFE_SMS_ALIYUN_ALERT_TEMPLATE_CODE：toC 家长安全提醒将不会通过真实短信发送（日志可见，不误用验证码模板）");
        }
        log.info("[SMS] 阿里云短信服务已启用 | signName={} | templateCode={} | alertTemplate={}",
                signName, templateCode, isBlank(alertTemplateCode) ? "未配置" : alertTemplateCode);
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    @Override
    public boolean sendVerificationCode(String phone, String code, String purpose) {
        try {
            ObjectNode templateParam = objectMapper.createObjectNode();
            templateParam.put("code", code);
            String body = buildRequestBody(phone, templateCode, objectMapper.writeValueAsString(templateParam));
            return send(phone, body);
        } catch (Exception e) {
            log.error("[SMS] 发送异常 | phone={}", PhoneMasker.mask(phone), e);
            return false;
        }
    }

    /**
     * doing/102 Phase B：家长安全提醒（专用模板，模板变量 {{level}}；未配置专用模板不发送）。
     */
    @Override
    public boolean sendGuardianAlert(String phone, String levelLabel, String message) {
        if (isBlank(alertTemplateCode)) {
            log.error("[SMS] 家长安全提醒未发送：未配置 MINDSAFE_SMS_ALIYUN_ALERT_TEMPLATE_CODE（拒绝误用验证码模板）| phone={} | level={}",
                    PhoneMasker.mask(phone), levelLabel);
            return false;
        }
        try {
            ObjectNode templateParam = objectMapper.createObjectNode();
            templateParam.put("level", levelLabel == null ? "" : levelLabel);
            String body = buildRequestBody(phone, alertTemplateCode, objectMapper.writeValueAsString(templateParam));
            boolean sent = send(phone, body);
            if (sent) {
                log.info("[SMS] 家长安全提醒发送成功 | phone={} | level={}", PhoneMasker.mask(phone), levelLabel);
            }
            return sent;
        } catch (Exception e) {
            log.error("[SMS] 家长安全提醒发送异常 | phone={} | level={}", PhoneMasker.mask(phone), levelLabel, e);
            return false;
        }
    }

    private boolean send(String phone, String body) throws Exception {
        String date = ZonedDateTime.now(ZoneOffset.UTC).format(ISO8601);
        String nonce = UUID.randomUUID().toString();

        String hashedBody = sha256Hex(body);
        String canonicalRequest = "POST\n/\n\ncontent-type:application/json\nhost:dysmsapi.aliyuncs.com\n"
                + "x-acs-action:SendSms\nx-acs-content-sha256:" + hashedBody + "\n"
                + "x-acs-date:" + date + "\nx-acs-signature-nonce:" + nonce + "\nx-acs-version:2017-05-25\n\n"
                + "content-type;host;x-acs-action;x-acs-content-sha256;x-acs-date;x-acs-signature-nonce;x-acs-version\n"
                + hashedBody;

        String stringToSign = "ACS3-HMAC-SHA256\n" + sha256Hex(canonicalRequest);
        String signature = hmacSha256Hex(accessKeySecret, stringToSign);

        String authorization = "ACS3-HMAC-SHA256 Credential=" + accessKeyId
                + ",SignedHeaders=content-type;host;x-acs-action;x-acs-content-sha256;x-acs-date;x-acs-signature-nonce;x-acs-version"
                + ",Signature=" + signature;

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(ENDPOINT))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .header("x-acs-action", "SendSms")
                .header("x-acs-version", "2017-05-25")
                .header("x-acs-date", date)
                .header("x-acs-signature-nonce", nonce)
                .header("x-acs-content-sha256", hashedBody)
                .header("Authorization", authorization)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

        if (response.statusCode() == 200 && response.body().contains("\"OK\"")) {
            log.info("[SMS] 验证码发送成功 | phone={}", PhoneMasker.mask(phone));
            return true;
        } else {
            log.error("[SMS] 发送失败 | phone={} | status={} | body={}",
                    PhoneMasker.mask(phone), response.statusCode(), response.body());
            return false;
        }
    }

    private String buildRequestBody(String phone, String smsTemplateCode, String templateParamJson)
            throws JsonProcessingException {
        ObjectNode body = objectMapper.createObjectNode();
        body.put("PhoneNumbers", phone);
        body.put("SignName", signName);
        body.put("TemplateCode", smsTemplateCode);
        body.put("TemplateParam", templateParamJson);
        return objectMapper.writeValueAsString(body);
    }

    private String sha256Hex(String data) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] hash = digest.digest(data.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(hash);
    }

    private String hmacSha256Hex(String key, String data) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] hash = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(hash);
    }
}

package com.mindsafe.api.controller;

import com.mindsafe.api.security.JwtAuthenticationFilter.TenantContext;
import com.mindsafe.api.security.SecuritySupport;
import com.mindsafe.common.dto.ApiResponse;
import com.mindsafe.common.dto.ErrorCode;
import com.mindsafe.common.exception.BizException;
import com.mindsafe.domain.entity.TocFamilyAccount;
import com.mindsafe.service.toc.TocAuthService;
import com.mindsafe.api.security.TocAuthProvider;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * toC 家庭账号 API（doing/85 TOC-001，toC-AC-1）
 * <p>
 * 手机号验证码注册/登录（匿名，独立于校园体系）；/me 需登录态（标准 JWT，
 * userType=toc_parent）。token 由本层调用 JwtTokenProvider 签发（分层：service 不依赖 api）。
 */
@RestController
@RequestMapping("/api/v1/toc/auth")
public class TocAuthController {

    private final TocAuthService tocAuthService;
    private final TocAuthProvider tocAuthProvider;

    public TocAuthController(TocAuthService tocAuthService, TocAuthProvider tocAuthProvider) {
        this.tocAuthService = tocAuthService;
        this.tocAuthProvider = tocAuthProvider;
    }

    /** 发送验证码（注册/登录共用，匿名） */
    @PostMapping("/send-code")
    public ApiResponse<Map<String, Object>> sendCode(@RequestBody PhoneCodeRequest body) {
        if (body == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请求体不能为空");
        }
        String phone = body.phone();
        try {
            return ApiResponse.ok(tocAuthService.sendCode(phone));
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.PARAM_INVALID, e.getMessage());
        }
    }

    /** 注册：手机号 + 验证码 → 家庭账号 + token */
    @PostMapping("/register")
    public ApiResponse<Map<String, Object>> register(@RequestBody RegisterRequest body) {
        if (body == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请求体不能为空");
        }
        String phone = body.phone();
        String code = body.code();
        try {
            TocFamilyAccount account = tocAuthService.register(phone, code);
            return ApiResponse.ok(tocAuthProvider.buildSession(account));
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.PARAM_INVALID, e.getMessage());
        }
    }

    /** 登录：手机号 + 验证码 → token */
    @PostMapping("/login")
    public ApiResponse<Map<String, Object>> login(@RequestBody RegisterRequest body) {
        if (body == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请求体不能为空");
        }
        String phone = body.phone();
        String code = body.code();
        try {
            TocFamilyAccount account = tocAuthService.login(phone, code);
            return ApiResponse.ok(tocAuthProvider.buildSession(account));
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.PARAM_INVALID, e.getMessage());
        }
    }

    /** 当前账号信息（登录态） */
    @GetMapping("/me")
    public ApiResponse<Map<String, Object>> me(Authentication auth) {
        TenantContext ctx = SecuritySupport.requireContext(auth);
        TocFamilyAccount account = tocAuthService.getById(ctx.userId());
        if (account == null) {
            throw new BizException(ErrorCode.RESOURCE_NOT_FOUND, "账号不存在");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("familyAccountId", account.getFamilyAccountId());
        result.put("phone", maskPhone(account.getPhone()));
        result.put("status", account.getStatus());
        return ApiResponse.ok(result);
    }

    private static String maskPhone(String phone) {
        return phone == null || phone.length() < 7 ? phone
                : phone.substring(0, 3) + "****" + phone.substring(7);
    }

    /** S-011③（doing/93）：请求类型化 record（替代 Map 手工解析） */
    public record PhoneCodeRequest(String phone) {
    }

    public record RegisterRequest(String phone, String code) {
    }
}

package com.mindsafe.api.controller;

import com.mindsafe.api.security.JwtAuthenticationFilter.TenantContext;
import com.mindsafe.api.security.SecuritySupport;
import com.mindsafe.common.dto.ApiResponse;
import com.mindsafe.domain.entity.TocChildProfile;
import com.mindsafe.service.toc.TocAssessmentService;
import com.mindsafe.service.toc.TocFamilyService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

/**
 * toC 孩子「成长观察」评估 API（doing/102 §3.2/§3.4，DOC-131）。
 * <p>
 * 仅家庭账号本人可查询自己孩子；返回 L0~L4 等级、非临床维度摘要、家长建议与预警；
 * 绝不返回原始对话文本；非医疗诊断（响应带 disclaimer）。
 */
@RestController
@RequestMapping("/api/v1/toc/profiles/{profileId}/assessment")
public class TocAssessmentController {

    private final TocFamilyService tocFamilyService;
    private final TocAssessmentService tocAssessmentService;

    public TocAssessmentController(TocFamilyService tocFamilyService,
                                   TocAssessmentService tocAssessmentService) {
        this.tocFamilyService = tocFamilyService;
        this.tocAssessmentService = tocAssessmentService;
    }

    @GetMapping
    public ApiResponse<Map<String, Object>> get(Authentication auth, @PathVariable UUID profileId) {
        UUID familyAccountId = accountId(auth);
        TocChildProfile profile = tocFamilyService.getOwnedProfile(familyAccountId, profileId);
        return ApiResponse.ok(tocAssessmentService.assess(profileId, profile.getNickname()));
    }

    /** toC 完整周报模板（doing/102 Phase B §B3，确定性摘要、无原始对话） */
    @GetMapping("/weekly")
    public ApiResponse<Map<String, Object>> weekly(Authentication auth, @PathVariable UUID profileId) {
        UUID familyAccountId = accountId(auth);
        TocChildProfile profile = tocFamilyService.getOwnedProfile(familyAccountId, profileId);
        return ApiResponse.ok(tocAssessmentService.weeklyReport(profileId, profile.getNickname()));
    }

    private UUID accountId(Authentication auth) {
        TenantContext ctx = SecuritySupport.requireContext(auth);
        return ctx.userId();
    }
}

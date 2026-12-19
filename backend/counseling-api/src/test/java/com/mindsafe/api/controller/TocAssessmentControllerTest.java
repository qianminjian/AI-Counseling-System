package com.mindsafe.api.controller;

import com.mindsafe.api.security.JwtAuthenticationFilter.TenantContext;
import com.mindsafe.common.dto.ErrorCode;
import com.mindsafe.common.exception.BizException;
import com.mindsafe.domain.entity.TocChildProfile;
import com.mindsafe.service.toc.TocAssessmentService;
import com.mindsafe.service.toc.TocFamilyService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** TocAssessmentController 测试（doing/102）：家庭归属校验 + 返回评估数据。 */
class TocAssessmentControllerTest {

    private TocFamilyService familyService;
    private TocAssessmentService assessmentService;
    private TocAssessmentController controller;

    private final UUID familyId = UUID.randomUUID();
    private final UUID profileId = UUID.randomUUID();
    private final Authentication auth = mock(Authentication.class);

    @BeforeEach
    void setUp() {
        familyService = mock(TocFamilyService.class);
        assessmentService = mock(TocAssessmentService.class);
        controller = new TocAssessmentController(familyService, assessmentService);
        when(auth.getDetails()).thenReturn(new TenantContext(null, familyId, "toc_parent"));
    }

    @Test
    @DisplayName("本人家庭档案：归属校验通过 → 返回成长观察")
    void getOwnProfileOk() {
        TocChildProfile profile = new TocChildProfile();
        profile.setProfileId(profileId);
        profile.setFamilyAccountId(familyId);
        profile.setNickname("小明");
        when(familyService.getOwnedProfile(familyId, profileId)).thenReturn(profile);
        when(assessmentService.assess(profileId, "小明")).thenReturn(Map.of("level", "L0", "levelLabel", "平稳成长"));

        var response = controller.get(auth, profileId);

        assertThat(response.code()).isEqualTo(0);
        assertThat(response.data().get("level")).isEqualTo("L0");
    }

    @Test
    @DisplayName("Phase B 周报端点：本人家庭归属校验通过 → 返回完整周报")
    void weeklyOwnProfileOk() {
        TocChildProfile profile = new TocChildProfile();
        profile.setProfileId(profileId);
        profile.setFamilyAccountId(familyId);
        profile.setNickname("小明");
        when(familyService.getOwnedProfile(familyId, profileId)).thenReturn(profile);
        when(assessmentService.weeklyReport(profileId, "小明"))
                .thenReturn(Map.of("level", "L0", "period", Map.of("days", 7), "highlights", java.util.List.of("ok")));

        var response = controller.weekly(auth, profileId);

        assertThat(response.code()).isEqualTo(0);
        assertThat(response.data().get("level")).isEqualTo("L0");
        assertThat(response.data()).containsKeys("period", "highlights");
    }

    @Test
    @DisplayName("跨家庭档案：归属校验拒绝，不查询评估")
    void crossFamilyProfileDenied() {
        when(familyService.getOwnedProfile(familyId, profileId))
                .thenThrow(new BizException(ErrorCode.FORBIDDEN, "无权访问该档案"));

        assertThatThrownBy(() -> controller.get(auth, profileId))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("无权");
        org.mockito.Mockito.verify(assessmentService, org.mockito.Mockito.never()).assess(any(), any());
        org.mockito.Mockito.verify(assessmentService, org.mockito.Mockito.never()).weeklyReport(any(), any());
    }
}

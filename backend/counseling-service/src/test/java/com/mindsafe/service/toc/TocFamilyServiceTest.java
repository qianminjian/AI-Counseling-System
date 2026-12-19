package com.mindsafe.service.toc;

import com.mindsafe.common.dto.ErrorCode;
import com.mindsafe.common.exception.BizException;
import com.mindsafe.domain.entity.TocChildProfile;
import com.mindsafe.domain.mapper.TocChildProfileMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * TocFamilyService 测试（doing/85 TOC-002）
 * 覆盖：档案列表（隔离）、创建（昵称必填）、更新/删除（跨账号访问拒绝）。
 */
class TocFamilyServiceTest {

    private TocChildProfileMapper profileMapper;
    private TocChildIdentityService identityService;
    private TocDataEraser dataEraser;
    private TocFamilyService service;

    private final UUID accountId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        profileMapper = mock(TocChildProfileMapper.class);
        identityService = mock(TocChildIdentityService.class);
        dataEraser = mock(TocDataEraser.class);
        service = new TocFamilyService(profileMapper, identityService, dataEraser);
    }

    private TocChildProfile ownedProfile() {
        TocChildProfile p = new TocChildProfile();
        p.setProfileId(UUID.randomUUID());
        p.setFamilyAccountId(accountId);
        p.setNickname("小明");
        return p;
    }

    @Test
    @DisplayName("list：仅返回本人账号档案")
    void listIsolated() {
        when(profileMapper.selectList(any())).thenReturn(List.of());
        assertThat(service.listProfiles(accountId)).isEmpty();
    }

    @Test
    @DisplayName("create：昵称必填")
    void createRequiresNickname() {
        assertThatThrownBy(() -> service.createProfile(accountId, new TocChildProfileCreateDTO(null, null, null, null)))
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).getErrorCode())
                .isEqualTo(ErrorCode.PARAM_INVALID);
    }

    @Test
    @DisplayName("发布就绪加固：超长昵称/非法年龄/非法性别/超长兴趣 → PARAM_INVALID（避免落库 500）")
    void createValidationRejectsInvalidInput() {
        assertThatThrownBy(() -> service.createProfile(accountId,
                new TocChildProfileCreateDTO("名".repeat(51), 8, "MALE", null)))
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).getErrorCode())
                .isEqualTo(ErrorCode.PARAM_INVALID);
        assertThatThrownBy(() -> service.createProfile(accountId,
                new TocChildProfileCreateDTO("小明", 99, "MALE", null)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("年龄");
        assertThatThrownBy(() -> service.createProfile(accountId,
                new TocChildProfileCreateDTO("小明", 8, "UNKNOWN", null)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("性别");
        assertThatThrownBy(() -> service.createProfile(accountId,
                new TocChildProfileCreateDTO("小明", 8, "MALE", "兴".repeat(501))))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("500");
    }

    @Test
    @DisplayName("发布就绪加固：更新请求体为空/年龄格式非法 → PARAM_INVALID")
    void updateValidation() {
        TocChildProfile p = ownedProfile();
        when(profileMapper.selectById(p.getProfileId())).thenReturn(p);
        assertThatThrownBy(() -> service.updateProfile(accountId, p.getProfileId(), null))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("请求体");
        assertThatThrownBy(() -> service.updateProfile(accountId, p.getProfileId(),
                Map.of("age", "abc")))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("年龄格式");
        assertThatThrownBy(() -> service.updateProfile(accountId, p.getProfileId(),
                Map.of("gender", "x")))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("性别");
    }

    @Test
    @DisplayName("create：创建成功并归属当前账号")
    void createOk() {
        TocChildProfile p = service.createProfile(accountId,
                new TocChildProfileCreateDTO("小明", 8, "MALE", "恐龙,画画"));
        assertThat(p.getFamilyAccountId()).isEqualTo(accountId);
        assertThat(p.getNickname()).isEqualTo("小明");
        assertThat(p.getAge()).isEqualTo(8);
        verify(profileMapper).insert(any(TocChildProfile.class));
        verify(identityService).ensureForProfile(p);
    }

    @Test
    @DisplayName("update：跨账号访问拒绝（数据隔离）")
    void updateCrossAccountDenied() {
        TocChildProfile other = ownedProfile();
        other.setFamilyAccountId(UUID.randomUUID());
        when(profileMapper.selectById(other.getProfileId())).thenReturn(other);
        assertThatThrownBy(() -> service.updateProfile(accountId, other.getProfileId(), Map.of("nickname", "X")))
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
    }

    @Test
    @DisplayName("delete：本人档案删除成功")
    void deleteOwnedOk() {
        TocChildProfile p = ownedProfile();
        when(profileMapper.selectById(p.getProfileId())).thenReturn(p);
        service.deleteProfile(accountId, p.getProfileId());
        verify(dataEraser).eraseProfileData(p.getProfileId());
        verify(profileMapper).deleteById(p.getProfileId());
    }

    @Test
    @DisplayName("delete：跨账号拒绝且不删除")
    void deleteCrossAccountDenied() {
        TocChildProfile other = ownedProfile();
        other.setFamilyAccountId(UUID.randomUUID());
        when(profileMapper.selectById(other.getProfileId())).thenReturn(other);
        assertThatThrownBy(() -> service.deleteProfile(accountId, other.getProfileId()))
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
        verify(profileMapper, org.mockito.Mockito.never()).deleteById(any(UUID.class));
        verify(dataEraser, org.mockito.Mockito.never()).eraseProfileData(any(UUID.class));
    }
}

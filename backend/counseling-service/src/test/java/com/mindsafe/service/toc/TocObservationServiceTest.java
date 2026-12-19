package com.mindsafe.service.toc;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mindsafe.common.tenant.TocTenant;
import com.mindsafe.domain.entity.StudentProfile;
import com.mindsafe.domain.mapper.StudentProfileMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * TocObservationService 测试（doing/102 Phase B §B1）：AUX_TOC_001 输出清洗、画像合并、无原始内容。
 */
class TocObservationServiceTest {

    private StudentProfileMapper profileMapper;
    private ObjectMapper objectMapper;
    private TocObservationService service;
    private final UUID profileId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        profileMapper = mock(StudentProfileMapper.class);
        objectMapper = new ObjectMapper();
        service = new TocObservationService(profileMapper, objectMapper);
    }

    private StudentProfile existingProfile() {
        StudentProfile p = new StudentProfile();
        p.setProfileId(UUID.randomUUID());
        p.setTenantId(TocTenant.TENANT_ID);
        p.setUserId(profileId);
        p.setGrowthTrack("{\"session_frequency\":{\"total_sessions\":2}}");
        p.setPersonalityTraits("{\"dominant_interests\":[\"恐龙\"]}");
        p.setResilience("{\"self_efficacy\":0.8}");
        p.setSocialGraph("{}");
        p.setVersion(3);
        return p;
    }

    @Test
    @DisplayName("合法观察：白名单清洗后合并 growth_track/画像字段，返回可加密 session_summary")
    void validObservationSanitizedAndMerged() throws Exception {
        when(profileMapper.selectOne(any())).thenReturn(existingProfile());
        String raw = """
                {
                  "session_summary": {
                    "main_topic": "knowledge",
                    "emotion_tone": "curious",
                    "summary": "孩子今天开心地聊了恐龙和宇宙，还提出很多为什么。",
                    "topics": ["knowledge", "story", "invalid_topic"]
                  },
                  "observation": {
                    "emotion": {"dominant": "curious", "positive_count": 4, "negative_count": 0},
                    "stressors": ["academic", "unknown_stressor"],
                    "help_seeking": 0.7,
                    "key_person_roles": ["mother", "fake_role"],
                    "self_efficacy": 0.4,
                    "coping_strategies": ["drawing", "hack_method"],
                    "interests": ["宇宙", "恐龙", "http://evil", "这是一个特别特别长的兴趣标签超过限制", "画画", "音乐", "第五个"]
                  }
                }
                """;

        String summaryJson = service.applyObservation(TocTenant.TENANT_ID, profileId, raw);

        assertThat(summaryJson).contains("\"main_topic\":\"knowledge\"")
                .contains("\"emotion_tone\":\"curious\"")
                .contains("\"summary\":\"孩子今天开心地聊了恐龙和宇宙");
        ArgumentCaptor<StudentProfile> updateCaptor = ArgumentCaptor.forClass(StudentProfile.class);
        verify(profileMapper).updateById(updateCaptor.capture());
        StudentProfile update = updateCaptor.getValue();
        assertThat(update.getVersion()).isEqualTo(4);

        JsonNode growth = objectMapper.readTree(update.getGrowthTrack());
        assertThat(growth.path("session_frequency").path("total_sessions").asInt()).isEqualTo(2);
        JsonNode observations = growth.path("toc_observations");
        assertThat(observations.isArray()).isTrue();
        assertThat(observations).hasSize(1);
        JsonNode obs = observations.get(0);
        assertThat(obs.path("emotion").path("dominant").asText()).isEqualTo("curious");
        assertThat(obs.path("stressors").toString()).isEqualTo("[\"academic\"]");
        assertThat(obs.path("coping_strategies").toString()).isEqualTo("[\"drawing\"]");
        assertThat(obs.path("key_person_roles").toString()).isEqualTo("[\"mother\"]");
        assertThat(obs.path("interests")).hasSize(4);
        assertThat(obs.path("interests").toString()).contains("宇宙").contains("恐龙").doesNotContain("http");
        assertThat(obs.has("date")).isTrue();

        JsonNode personality = objectMapper.readTree(update.getPersonalityTraits());
        assertThat(personality.path("dominant_interests").toString()).contains("恐龙").contains("宇宙").contains("画画");
        assertThat(personality.path("_meta").path("dominant_interests").path("provenance").asText())
                .isEqualTo("toc_observation");
        assertThat(personality.path("_meta").path("dominant_interests").path("confidence").asDouble())
                .isGreaterThan(0.0);

        JsonNode resilience = objectMapper.readTree(update.getResilience());
        assertThat(resilience.path("self_efficacy").asDouble()).isEqualTo(0.64);
        assertThat(resilience.path("coping_skills_used").toString()).contains("drawing");

        JsonNode social = objectMapper.readTree(update.getSocialGraph());
        assertThat(social.path("help_seeking").asDouble()).isEqualTo(0.7);
    }

    @Test
    @DisplayName("非法枚举/越界数值回落默认值，不抛异常")
    void invalidEnumsAndNumbersClamp() throws Exception {
        when(profileMapper.selectOne(any())).thenReturn(existingProfile());
        String raw = """
                {"observation":{"emotion":{"dominant":"depressed","positive_count":99,"negative_count":-5},
                "help_seeking":7.5,"self_efficacy":"high","stressors":"not-an-array","interests":["😀😀😀😀😀😀😀😀😀😀😀😀😀😀😀"]}}
                """;

        String summaryJson = service.applyObservation(TocTenant.TENANT_ID, profileId, raw);

        assertThat(summaryJson).isNotNull();
        ArgumentCaptor<StudentProfile> updateCaptor = ArgumentCaptor.forClass(StudentProfile.class);
        verify(profileMapper).updateById(updateCaptor.capture());
        JsonNode obs = objectMapper.readTree(updateCaptor.getValue().getGrowthTrack())
                .path("toc_observations").get(0);
        assertThat(obs.path("emotion").path("dominant").asText()).isEqualTo("unknown");
        assertThat(obs.path("emotion").path("positive_count").asInt()).isEqualTo(20);
        assertThat(obs.path("emotion").path("negative_count").asInt()).isZero();
        assertThat(obs.path("help_seeking").asDouble()).isEqualTo(1.0);
        assertThat(obs.has("self_efficacy")).isFalse();
        assertThat(obs.path("stressors")).isEmpty();
        // 超长兴趣被截断到 12 个码点（不是被丢弃）
        assertThat(obs.path("interests")).hasSize(1);
    }

    @Test
    @DisplayName("非法 JSON / 非 TOC / 空输入：静默返回 null，不写画像")
    void invalidInputsNoop() {
        assertThat(service.applyObservation(TocTenant.TENANT_ID, profileId, "not-json")).isNull();
        assertThat(service.applyObservation(TocTenant.TENANT_ID, profileId, "")).isNull();
        assertThat(service.applyObservation(UUID.randomUUID(), profileId,
                "{\"observation\":{\"interests\":[\"恐龙\"]}}")).isNull();
        assertThat(service.applyObservation(TocTenant.TENANT_ID, null,
                "{\"observation\":{\"interests\":[\"恐龙\"]}}")).isNull();

        verify(profileMapper, never()).selectOne(any());
        verify(profileMapper, never()).updateById(any(StudentProfile.class));
        verify(profileMapper, never()).insert(any(StudentProfile.class));
    }

    @Test
    @DisplayName("画像不存在（如隐私删除后异步竞态）→ 跳过且不重建/不复活数据")
    void missingProfileSkipsWithoutResurrecting() {
        when(profileMapper.selectOne(any())).thenReturn(null);
        String raw = "{\"observation\":{\"interests\":[\"画画\"],\"help_seeking\":0.8}}";

        String result = service.applyObservation(TocTenant.TENANT_ID, profileId, raw);

        assertThat(result).isNull();
        verify(profileMapper, never()).insert(any(StudentProfile.class));
        verify(profileMapper, never()).updateById(any(StudentProfile.class));
    }

    @Test
    @DisplayName("observation 最多保留 20 条（防 JSONB 无限膨胀）")
    void observationsBounded() throws Exception {
        StringBuilder old = new StringBuilder("[");
        for (int i = 0; i < 20; i++) {
            if (i > 0) old.append(',');
            old.append("{\"date\":\"2026-12-01\",\"interests\":[\"旧").append(i).append("\"]}");
        }
        old.append("]");
        StudentProfile p = existingProfile();
        p.setGrowthTrack("{\"toc_observations\":" + old + "}");
        when(profileMapper.selectOne(any())).thenReturn(p);

        service.applyObservation(TocTenant.TENANT_ID, profileId,
                "{\"observation\":{\"interests\":[\"新兴趣\"]}}");

        ArgumentCaptor<StudentProfile> captor = ArgumentCaptor.forClass(StudentProfile.class);
        verify(profileMapper).updateById(captor.capture());
        JsonNode obs = objectMapper.readTree(captor.getValue().getGrowthTrack()).path("toc_observations");
        assertThat(obs).hasSize(20);
        assertThat(obs.get(19).path("interests").toString()).contains("新兴趣");
        assertThat(obs.get(0).path("interests").toString()).doesNotContain("旧0");
    }
}

package com.mindsafe.service.toc;

import com.mindsafe.common.enums.RiskLevel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** TocSupportPolicy 测试（doing/102 Phase B §B4）：等级/模式规范化与安全优先覆盖。 */
class TocSupportPolicyTest {

    @Test
    @DisplayName("等级规范化：非法/空回落 L0；higher 取较高等级")
    void normalizeAndHigher() {
        assertThat(TocSupportPolicy.normalizeLevel(null)).isEqualTo("L0");
        assertThat(TocSupportPolicy.normalizeLevel("bogus")).isEqualTo("L0");
        assertThat(TocSupportPolicy.normalizeLevel(" l2 ")).isEqualTo("L2");
        assertThat(TocSupportPolicy.higher("L1", "L3")).isEqualTo("L3");
        assertThat(TocSupportPolicy.higher("L2", null)).isEqualTo("L2");
        assertThat(TocSupportPolicy.higher(null, null)).isEqualTo("L0");
    }

    @Test
    @DisplayName("当轮风险映射：ORANGE→L3、RED→L4，其余不提升")
    void fromRiskLevel() {
        assertThat(TocSupportPolicy.fromRiskLevel(RiskLevel.RED)).isEqualTo("L4");
        assertThat(TocSupportPolicy.fromRiskLevel(RiskLevel.ORANGE)).isEqualTo("L3");
        assertThat(TocSupportPolicy.fromRiskLevel(RiskLevel.YELLOW)).isNull();
        assertThat(TocSupportPolicy.fromRiskLevel(null)).isNull();
        assertThat(TocSupportPolicy.fromRiskLevel(RiskLevel.GREEN)).isNull();
    }

    @Test
    @DisplayName("会话模式规范化：合法值保留、非法/空回落 companion_chat")
    void normalizeSessionMode() {
        assertThat(TocSupportPolicy.normalizeSessionMode("knowledge")).isEqualTo("knowledge");
        assertThat(TocSupportPolicy.normalizeSessionMode(" SONG ")).isEqualTo("song");
        assertThat(TocSupportPolicy.normalizeSessionMode("story")).isEqualTo("story");
        assertThat(TocSupportPolicy.normalizeSessionMode("hack")).isEqualTo("companion_chat");
        assertThat(TocSupportPolicy.normalizeSessionMode(null)).isEqualTo("companion_chat");
    }

    @Test
    @DisplayName("支持等级指引：L0~L4 文案差异化，L3/L4 明确安全优先且不继续玩法")
    void supportGuidanceLevels() {
        assertThat(TocSupportPolicy.supportGuidance("L0")).contains("平稳成长");
        assertThat(TocSupportPolicy.supportGuidance("L1")).contains("日常关注");
        assertThat(TocSupportPolicy.supportGuidance("L2")).contains("温和支持").contains("不追问");
        assertThat(TocSupportPolicy.supportGuidance("L3")).contains("安全优先").contains("暂停知识问答");
        assertThat(TocSupportPolicy.supportGuidance("L4")).contains("最高安全关注").contains("停止知识问答");
    }

    @Test
    @DisplayName("模式说明：L3/L4 安全优先覆盖 knowledge/song 模式；L2 保留模式和说明")
    void sessionModePromptSafetyOverride() {
        assertThat(TocSupportPolicy.sessionModePrompt("knowledge", "L3")).contains("安全优先").doesNotContain("knowledge：");
        assertThat(TocSupportPolicy.sessionModePrompt("song", "L4")).contains("安全优先").doesNotContain("song：");
        assertThat(TocSupportPolicy.sessionModePrompt("song", "L2")).startsWith("song：").contains("不整段输出受版权保护歌词");
        assertThat(TocSupportPolicy.sessionModePrompt("knowledge", "L0")).startsWith("knowledge：");
        assertThat(TocSupportPolicy.sessionModePrompt("bad", "L0")).startsWith("companion_chat：");
    }
}

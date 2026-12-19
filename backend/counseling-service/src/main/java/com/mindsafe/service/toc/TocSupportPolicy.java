package com.mindsafe.service.toc;

import com.mindsafe.common.enums.RiskLevel;

import java.util.Locale;
import java.util.Set;

/**
 * toC 儿童陪伴支持等级与会话模式策略（doing/102 Phase B，TOC-UP-006）。
 * <p>
 * 纯静态规则，零外部依赖：把成长观察等级（L0~L4）与当轮风险等级映射为
 * TOC_001 提示词内部指引与会话模式说明；等级判定本身仍由 {@link TocAssessmentService}
 * 确定性规则负责，本类不改变等级语义。仅用于 TOC 租户提示词组装，toB 不消费。
 */
public final class TocSupportPolicy {

    public static final String LEVEL_L0 = "L0";
    public static final String LEVEL_L1 = "L1";
    public static final String LEVEL_L2 = "L2";
    public static final String LEVEL_L3 = "L3";
    public static final String LEVEL_L4 = "L4";

    public static final String MODE_COMPANION = "companion_chat";
    public static final String MODE_STORY = "story";
    public static final String MODE_KNOWLEDGE = "knowledge";
    public static final String MODE_SONG = "song";

    private static final Set<String> VALID_MODES = Set.of(MODE_COMPANION, MODE_STORY, MODE_KNOWLEDGE, MODE_SONG);

    private TocSupportPolicy() {
    }

    /** 规范化等级：非法/空一律回落 L0（保守：不额外加压） */
    public static String normalizeLevel(String level) {
        if (level == null) {
            return LEVEL_L0;
        }
        String normalized = level.trim().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case LEVEL_L0, LEVEL_L1, LEVEL_L2, LEVEL_L3, LEVEL_L4 -> normalized;
            default -> LEVEL_L0;
        };
    }

    /** 取两个等级中的较高者（null 视为 L0） */
    public static String higher(String a, String b) {
        return severity(normalizeLevel(a)) >= severity(normalizeLevel(b))
                ? normalizeLevel(a) : normalizeLevel(b);
    }

    /** 当轮风险等级映射：ORANGE→L3，RED→L4，其余 null（不提升） */
    public static String fromRiskLevel(RiskLevel riskLevel) {
        if (riskLevel == null) {
            return null;
        }
        if (riskLevel.severity() >= RiskLevel.RED.severity()) {
            return LEVEL_L4;
        }
        if (riskLevel.severity() >= RiskLevel.ORANGE.severity()) {
            return LEVEL_L3;
        }
        return null;
    }

    public static int severity(String level) {
        return switch (normalizeLevel(level)) {
            case LEVEL_L1 -> 1;
            case LEVEL_L2 -> 2;
            case LEVEL_L3 -> 3;
            case LEVEL_L4 -> 4;
            default -> 0;
        };
    }

    /** 会话模式规范化：缺省/非法一律回落 companion_chat */
    public static String normalizeSessionMode(String mode) {
        if (mode == null || mode.isBlank()) {
            return MODE_COMPANION;
        }
        String normalized = mode.trim().toLowerCase(Locale.ROOT);
        return VALID_MODES.contains(normalized) ? normalized : MODE_COMPANION;
    }

    /**
     * TOC_001 支持等级指引（内部提示词片段，不得向孩子复述等级/评估词汇）。
     */
    public static String supportGuidance(String level) {
        return switch (normalizeLevel(level)) {
            case LEVEL_L4 -> "当前处于最高安全关注等级：安全优先于一切。只做稳定、简短、温暖的陪伴安抚，"
                    + "明确告诉孩子你会请爸爸妈妈或其他可信的大人一起帮忙；停止知识问答、故事、儿歌、游戏等玩法，"
                    + "不追问细节、不做认知训练；如系统未接管，回复仍须保持预审核安全话术的边界。";
            case LEVEL_L3 -> "当前处于安全关注等级：安全优先。先温和接住孩子情绪并鼓励他马上找爸爸妈妈或其他可信的大人；"
                    + "暂停知识问答、故事、儿歌、游戏等玩法，不追问细节、不做认知工作、不讲道理。";
            case LEVEL_L2 -> "当前处于温和支持等级：多倾听、接纳和陪伴，放慢节奏、一次只说一件事，给孩子选择题和留白；"
                    + "不追问原因和隐私，不推进认知训练；可聊轻松的兴趣、故事或玩小游戏，但不做考题式提问。";
            case LEVEL_L1 -> "当前处于日常关注等级：保持正常、轻松、温暖的陪伴聊天，稍微多留意孩子情绪，"
                    + "不刻意谈心情、不贴标签、不做评估式提问。";
            default -> "当前处于平稳成长等级：以孩子想聊的内容为主，自然陪伴聊天、讲故事、聊知识、玩语言小游戏或编儿歌；"
                    + "不主动提及情绪评估或等级。";
        };
    }

    /**
     * 会话模式说明（注入 TOC_001 的 {{session_mode}}）；L3/L4 安全优先覆盖所有玩法模式。
     */
    public static String sessionModePrompt(String mode, String level) {
        String normalized = normalizeSessionMode(mode);
        String levelNorm = normalizeLevel(level);
        if (LEVEL_L3.equals(levelNorm) || LEVEL_L4.equals(levelNorm)) {
            return "安全优先模式（当前等级 " + levelNorm + "）：暂停知识/故事/儿歌/游戏玩法，仅做温和安抚并引导孩子找可信大人；"
                    + "此约束优先于用户选择的任何模式。";
        }
        return switch (normalized) {
            case MODE_STORY -> "story：故事时间——讲原创小故事、故事接龙、角色扮演或想象游戏；"
                    + "不整段复述受版权保护的故事原文，可概括或改编。";
            case MODE_KNOWLEDGE -> "knowledge：知识问答——用适龄、具体、分步骤的方式讲清楚知识，可打比方；"
                    + "不确定就说不确定，不编造，不作医疗/危险建议。";
            case MODE_SONG -> "song：儿歌时间——念经典公有领域童谣短句、一起编原创短儿歌或拍手念节奏；"
                    + "不整段输出受版权保护歌词，不承诺真实歌声合成。";
            default -> "companion_chat：日常陪伴聊天模式——自然聊天、聊兴趣、讲故事、聊知识、玩语言小游戏；"
                    + "不每次把话题拉回心情，不主动提评估。";
        };
    }
}

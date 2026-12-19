package com.mindsafe.service.toc;

import com.mindsafe.domain.mapper.ConsentRecordMapper;
import com.mindsafe.domain.mapper.CounselingSessionMapper;
import com.mindsafe.domain.mapper.EmotionDiaryMapper;
import com.mindsafe.domain.mapper.LongTermMemoryMapper;
import com.mindsafe.domain.mapper.MessageSummaryMapper;
import com.mindsafe.domain.mapper.RelaxationSessionMapper;
import com.mindsafe.domain.mapper.RiskEventMapper;
import com.mindsafe.domain.mapper.StudentProfileMapper;
import com.mindsafe.domain.mapper.UserMapper;
import com.mindsafe.domain.mapper.VoiceprintEmbeddingMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * TocDataEraser 测试（doing/100 §4.5）：隐私删除覆盖 toC 对话全部数据表。
 */
class TocDataEraserTest {

    private MessageSummaryMapper messageSummaryMapper;
    private CounselingSessionMapper counselingSessionMapper;
    private RiskEventMapper riskEventMapper;
    private StudentProfileMapper studentProfileMapper;
    private LongTermMemoryMapper longTermMemoryMapper;
    private ConsentRecordMapper consentRecordMapper;
    private EmotionDiaryMapper emotionDiaryMapper;
    private RelaxationSessionMapper relaxationSessionMapper;
    private VoiceprintEmbeddingMapper voiceprintEmbeddingMapper;
    private UserMapper userMapper;
    private TocDataEraser eraser;

    @BeforeEach
    void setUp() {
        messageSummaryMapper = mock(MessageSummaryMapper.class);
        counselingSessionMapper = mock(CounselingSessionMapper.class);
        riskEventMapper = mock(RiskEventMapper.class);
        studentProfileMapper = mock(StudentProfileMapper.class);
        longTermMemoryMapper = mock(LongTermMemoryMapper.class);
        consentRecordMapper = mock(ConsentRecordMapper.class);
        emotionDiaryMapper = mock(EmotionDiaryMapper.class);
        relaxationSessionMapper = mock(RelaxationSessionMapper.class);
        voiceprintEmbeddingMapper = mock(VoiceprintEmbeddingMapper.class);
        userMapper = mock(UserMapper.class);
        eraser = new TocDataEraser(messageSummaryMapper, counselingSessionMapper, riskEventMapper,
                studentProfileMapper, longTermMemoryMapper, consentRecordMapper, emotionDiaryMapper,
                relaxationSessionMapper, voiceprintEmbeddingMapper, userMapper);
    }

    @Test
    @DisplayName("擦除单个孩子：覆盖全部 10 张表并返回删除行数合计")
    void eraseAllTables() {
        UUID profileId = UUID.randomUUID();
        when(messageSummaryMapper.delete(any())).thenReturn(2);
        when(counselingSessionMapper.delete(any())).thenReturn(3);
        when(riskEventMapper.delete(any())).thenReturn(1);
        when(studentProfileMapper.delete(any())).thenReturn(1);
        when(longTermMemoryMapper.delete(any())).thenReturn(4);
        when(consentRecordMapper.delete(any())).thenReturn(1);
        when(emotionDiaryMapper.delete(any())).thenReturn(2);
        when(relaxationSessionMapper.delete(any())).thenReturn(1);
        when(voiceprintEmbeddingMapper.delete(any())).thenReturn(0);
        when(userMapper.delete(any())).thenReturn(1);

        int total = eraser.eraseProfileData(profileId);

        assertThat(total).isEqualTo(16);
        verify(messageSummaryMapper).delete(any());
        verify(counselingSessionMapper).delete(any());
        verify(riskEventMapper).delete(any());
        verify(studentProfileMapper).delete(any());
        verify(longTermMemoryMapper).delete(any());
        verify(consentRecordMapper).delete(any());
        verify(emotionDiaryMapper).delete(any());
        verify(relaxationSessionMapper).delete(any());
        verify(voiceprintEmbeddingMapper).delete(any());
        verify(userMapper).delete(any());
    }

    @Test
    @DisplayName("null profileId：不触碰任何表，返回 0")
    void nullProfileIdNoop() {
        assertThat(eraser.eraseProfileData(null)).isZero();
        verifyNoInteractions(messageSummaryMapper, counselingSessionMapper, riskEventMapper,
                studentProfileMapper, longTermMemoryMapper, consentRecordMapper, emotionDiaryMapper,
                relaxationSessionMapper, voiceprintEmbeddingMapper, userMapper);
    }
}

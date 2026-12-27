package com.mindsafe.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mindsafe.domain.entity.StudentProfile;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.time.Instant;
import java.util.UUID;

@Mapper
public interface StudentProfileMapper extends BaseMapper<StudentProfile> {

    /**
     * TOC-UP-040：toC 会话观察合并的乐观版本更新（显式 SET JSONB 字段 + version 条件），
     * 并发会话结束同时回写画像时只有一个成功，其余调用方重读重试，避免后写覆盖丢失观察。
     */
    @Update("UPDATE tenant_template.student_profiles SET growth_track = CAST(#{growthTrack} AS jsonb), "
            + "personality_traits = CAST(#{personalityTraits} AS jsonb), resilience = CAST(#{resilience} AS jsonb), "
            + "social_graph = CAST(#{socialGraph} AS jsonb), version = #{version}, last_updated_at = #{updatedAt} "
            + "WHERE profile_id = #{profileId} AND tenant_id = #{tenantId} AND version = #{expectedVersion}")
    int updateTocObservationFields(@Param("profileId") UUID profileId,
                                   @Param("tenantId") UUID tenantId,
                                   @Param("growthTrack") String growthTrack,
                                   @Param("personalityTraits") String personalityTraits,
                                   @Param("resilience") String resilience,
                                   @Param("socialGraph") String socialGraph,
                                   @Param("version") Integer version,
                                   @Param("expectedVersion") Integer expectedVersion,
                                   @Param("updatedAt") Instant updatedAt);
}

package com.mindsafe.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mindsafe.domain.entity.TocChildProfile;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.time.Instant;
import java.util.UUID;

/** toC 孩子档案 Mapper（V42，平台级表） */
public interface TocChildProfileMapper extends BaseMapper<TocChildProfile> {

    /**
     * 档案可编辑字段更新（TOC-UP-015）：显式 SET，允许 age/gender/interests 置 null
     * （MyBatis-Plus updateById 默认 NOT_NULL 策略会跳过 null，清空可选字段后旧值残留）。
     * WHERE 带 family_account_id 归属条件防跨账号误改。
     */
    @Update("UPDATE tenant_template.toc_child_profiles SET nickname = #{nickname}, age = #{age}, "
            + "gender = #{gender}, interests = #{interests}, updated_at = #{updatedAt} "
            + "WHERE profile_id = #{profileId} AND family_account_id = #{familyAccountId}")
    int updateProfileFields(@Param("profileId") UUID profileId,
                            @Param("familyAccountId") UUID familyAccountId,
                            @Param("nickname") String nickname,
                            @Param("age") Integer age,
                            @Param("gender") String gender,
                            @Param("interests") String interests,
                            @Param("updatedAt") Instant updatedAt);
}

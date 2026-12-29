package com.mindsafe.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mindsafe.domain.entity.TrialInviteCode;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.time.Instant;
import java.util.UUID;

@Mapper
public interface TrialInviteCodeMapper extends BaseMapper<TrialInviteCode> {

    /**
     * TOC-052：原子消费邀请码一次（并发仅满足条件的请求影响 1 行，其余返回 0）。
     * 条件与 {@link TrialInviteCode#isUsable()} 对齐：有效 + 未过期 + 未绑定 + 未用尽；
     * 单次码（max_uses=1）同时绑定 userId；used_count 在 SQL 内自增（避免读值+1 丢失更新）。
     */
    @Update("UPDATE tenant_template.trial_invite_codes "
            + "SET used_count = COALESCE(used_count, 0) + 1, "
            + "    used_at = #{usedAt}, "
            + "    bound_user_id = CASE WHEN max_uses = 1 THEN #{userId} ELSE bound_user_id END "
            + "WHERE tenant_id = #{tenantId} "
            + "  AND code = #{code} "
            + "  AND status = 'active' "
            + "  AND (expires_at IS NULL OR expires_at > #{usedAt}) "
            + "  AND bound_user_id IS NULL "
            + "  AND (used_count IS NULL OR max_uses IS NULL OR used_count < max_uses)")
    int consumeOne(@Param("tenantId") UUID tenantId,
                   @Param("code") String code,
                   @Param("userId") UUID userId,
                   @Param("usedAt") Instant usedAt);
}

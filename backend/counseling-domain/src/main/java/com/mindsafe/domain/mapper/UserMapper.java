package com.mindsafe.domain.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mindsafe.domain.entity.User;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.time.Instant;
import java.util.UUID;

@Mapper
public interface UserMapper extends BaseMapper<User> {

    /**
     * toC 影子用户档案同步（doing/100 §4.2）：昵称/性别/年级显式 SET，允许 gender 置 null
     * （MyBatis-Plus updateById 默认 NOT_NULL 策略会跳过 null，导致性别改为「未指定」时旧值残留）。
     * 显式 tenant_id 双重条件；tenantLine 拦截器跳过（SQL 已带 tenant_id，与调用方系统作用域同源同值）。
     */
    @InterceptorIgnore(tenantLine = "true")
    @Update("UPDATE tenant_template.users SET pseudonym = #{pseudonym}, gender = #{gender}, "
            + "grade_code = #{gradeCode}, updated_at = #{updatedAt} "
            + "WHERE user_id = #{userId} AND tenant_id = #{tenantId}")
    int updateTocShadowProfile(@Param("userId") UUID userId,
                               @Param("tenantId") UUID tenantId,
                               @Param("pseudonym") String pseudonym,
                               @Param("gender") String gender,
                               @Param("gradeCode") String gradeCode,
                               @Param("updatedAt") Instant updatedAt);
}

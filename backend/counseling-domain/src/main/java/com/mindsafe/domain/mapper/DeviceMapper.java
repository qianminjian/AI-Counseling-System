package com.mindsafe.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mindsafe.domain.entity.Device;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.time.Instant;
import java.util.UUID;

@Mapper
public interface DeviceMapper extends BaseMapper<Device> {

    /**
     * 恢复出厂状态更新（TOC-UP-027）：显式 SET server_url = NULL
     * （updateById 默认 NOT_NULL 策略会跳过 null，导致恢复出厂后旧 serverUrl 残留）。
     */
    @Update("UPDATE tenant_template.device SET status = #{status}, server_url = NULL, updated_at = #{updatedAt} "
            + "WHERE device_id = #{deviceId}")
    int resetFactoryState(@Param("deviceId") UUID deviceId,
                          @Param("status") String status,
                          @Param("updatedAt") Instant updatedAt);
}

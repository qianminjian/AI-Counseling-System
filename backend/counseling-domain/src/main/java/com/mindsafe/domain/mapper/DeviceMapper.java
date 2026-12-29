package com.mindsafe.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mindsafe.domain.entity.Device;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.time.Instant;
import java.util.UUID;

@Mapper
public interface DeviceMapper extends BaseMapper<Device> {

    /**
     * TOC-054：首次上线注册的并发插入兜底——device_code/SN 撞唯一约束（uk_device_code / uk_device_sn）时
     * 不抛 DuplicateKeyException 而返回 0（ON CONFLICT DO NOTHING），由调用方在事务内锁定重读
     * 已登记设备并按既有规则校验 token（原并发首次上报撞唯一约束落 500）。
     * 列与首次注册路径一致（device_secret/device_token 由 issueCredentials 同事务写入）。
     */
    @Insert("INSERT INTO tenant_template.device "
            + "(device_id, device_code, sn, device_type, firmware_version, server_url, status, "
            + " last_online_at, created_at, updated_at) "
            + "VALUES (#{deviceId}, #{deviceCode}, #{sn}, #{deviceType}, #{firmwareVersion}, #{serverUrl}, "
            + " #{status}, #{lastOnlineAt}, #{createdAt}, #{updatedAt}) "
            + "ON CONFLICT DO NOTHING")
    int insertIfAbsent(Device device);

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

package com.mindsafe.common.tenant;

import java.util.UUID;

/**
 * toC 家庭版保留平台租户常量（doing/100 §3.2 / V50）。
 * <p>
 * toC 家庭账号本身是平台级（tenantId=null）；为复用租户隔离的对话引擎，toC 对话数据
 * 统一落在此保留租户下，隔离键为 {@code student_user_id = 孩子 profileId}（影子 users 记录）。
 * 该 UUID 与 V50 迁移种子行（tenant_code='TOC'）必须保持一致。
 */
public final class TocTenant {

    /** 保留租户固定 UUID（V50__toc_platform_tenant.sql 种子） */
    public static final UUID TENANT_ID = UUID.fromString("90000000-0000-0000-0000-0000000000c0");

    /** 租户编码 */
    public static final String TENANT_CODE = "TOC";

    /** 监护人同意类型（对齐 GuardianConsentService CONSENT_TYPE） */
    public static final String CONSENT_TYPE = "guardian_consent";

    /** toC 监护人同意版本（toC 家庭版条款版本） */
    public static final String CONSENT_VERSION = "toc-v1.0";

    private TocTenant() {
    }
}

package com.mindsafe;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 家长端家庭码注册真实 PostgreSQL + HTTP 集成测试（TOC-UP-048）。
 * <p>
 * 覆盖修复后的安全语义：
 * <ul>
 *   <li>首次家庭码注册成功并签发 token；</li>
 *   <li>已注册手机号追加绑定新孩子：<b>原密码错误必须拒绝</b>（防仅凭同租户家庭码 + 已注册手机号接管既有账号）；</li>
 *   <li>原密码正确时追加绑定第二个孩子，返回同一 parentId；</li>
 *   <li>重复绑定同一孩子转业务错误（400），不落 500。</li>
 * </ul>
 * 不调用登录接口（登录路径依赖 Redis 锁定向；本地隔离 PG 模式无 Redis）。
 */
class ParentAuthFlowIT extends AbstractIntegrationTest {

    @Autowired private TestRestTemplate restTemplate;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private DataSource dataSource;

    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
    }

    private static String uniqueFamilyCode() {
        return ("PA" + UUID.randomUUID().toString().replace("-", "").substring(0, 4)).toUpperCase();
    }

    private static String uniquePhone() {
        long digits = Math.floorMod(UUID.randomUUID().getLeastSignificantBits(), 90_000_000L) + 10_000_000L;
        return "138" + digits;
    }

    private UUID insertStudent(UUID tenantId, String nickname, String familyCode) {
        UUID studentId = UUID.randomUUID();
        jdbc.update("INSERT INTO tenant_template.users "
                        + "(user_id, tenant_id, user_type, pseudonym, status, family_code, created_at, updated_at) "
                        + "VALUES (?, ?, 'student', ?, 'active', ?, now(), now())",
                studentId, tenantId, nickname, familyCode);
        return studentId;
    }

    private ResponseEntity<String> postRegister(String familyCode, String phone, String password, String relation) {
        Map<String, Object> body = new HashMap<>();
        body.put("familyCode", familyCode);
        body.put("phone", phone);
        body.put("password", password);
        body.put("relation", relation);
        return restTemplate.postForEntity("/api/v1/parent/auth/register", body, String.class);
    }

    @Test
    @DisplayName("家庭码注册：原密码错误拒绝追加绑定（防账号接管）；原密码正确可绑定第二个孩子；重复绑定返回 400")
    void parentRegisterRequiresExistingPasswordForSecondChildInRealPostgres() throws Exception {
        UUID tenantId = UUID.randomUUID();
        String codeA = uniqueFamilyCode();
        String codeB = uniqueFamilyCode();
        UUID studentA = insertStudent(tenantId, "集成孩A", codeA);
        UUID studentB = insertStudent(tenantId, "集成孩B", codeB);
        String phone = uniquePhone();
        String password = "parentPass123";

        // 1. 首次注册成功：签发 token + 绑定孩子 A
        ResponseEntity<String> first = postRegister(codeA, phone, password, "father");
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode firstBody = objectMapper.readTree(first.getBody());
        assertThat(firstBody.get("code").asInt()).isEqualTo(0);
        JsonNode firstData = firstBody.get("data");
        String parentId = firstData.get("parentId").asText();
        assertThat(firstData.get("token").asText()).isNotBlank();
        assertThat(firstData.get("children")).hasSize(1);
        assertThat(firstData.get("children").get(0).get("userId").asText()).isEqualTo(studentA.toString());
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM tenant_template.parent_accounts WHERE parent_id = ? AND tenant_id = ? AND phone = ?",
                Integer.class, UUID.fromString(parentId), tenantId, phone)).isEqualTo(1);

        // 2. 同手机号 + 孩子 B 家庭码 + 错误密码：必须拒绝且不追加绑定（修复前会成功并签发既有账号 token）
        ResponseEntity<String> wrong = postRegister(codeB, phone, "wrongPass999", "father");
        assertThat(wrong.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        JsonNode wrongBody = objectMapper.readTree(wrong.getBody());
        assertThat(wrongBody.get("code").asInt()).isEqualTo(10002);
        assertThat(wrongBody.get("message").asText()).contains("已注册");
        assertThat(wrongBody.path("data").isMissingNode() || wrongBody.path("data").isNull()).isTrue();
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM tenant_template.parent_student_links WHERE parent_id = ?",
                Integer.class, UUID.fromString(parentId))).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM tenant_template.parent_accounts WHERE tenant_id = ? AND phone = ?",
                Integer.class, tenantId, phone)).isEqualTo(1);

        // 3. 同手机号 + 原密码 + 孩子 B 家庭码：追加绑定成功，返回同一 parentId 与两个孩子
        ResponseEntity<String> second = postRegister(codeB, phone, password, "mother");
        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode secondBody = objectMapper.readTree(second.getBody());
        assertThat(secondBody.get("code").asInt()).isEqualTo(0);
        JsonNode secondData = secondBody.get("data");
        assertThat(secondData.get("parentId").asText()).isEqualTo(parentId);
        assertThat(secondData.get("children")).hasSize(2);
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM tenant_template.parent_student_links WHERE parent_id = ?",
                Integer.class, UUID.fromString(parentId))).isEqualTo(2);

        // 4. 重复绑定同一孩子（原密码正确）：转业务错误 400，不产生重复关联/500
        ResponseEntity<String> duplicate = postRegister(codeB, phone, password, "mother");
        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        JsonNode duplicateBody = objectMapper.readTree(duplicate.getBody());
        assertThat(duplicateBody.get("code").asInt()).isEqualTo(10002);
        assertThat(duplicateBody.get("message").asText()).contains("已绑定此学生");
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM tenant_template.parent_student_links WHERE parent_id = ?",
                Integer.class, UUID.fromString(parentId))).isEqualTo(2);
    }
}

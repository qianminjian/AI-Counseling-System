# toC 孩子档案更新年龄精确整数校验修复（2026-12-26，DOC-161 / TOC-UP-026）

> 任务来源：负责人「继续推进 ToC 剩余可本地完成的商用准备项」。隔离副本离线验证，不访问生产/真实数据，不安装依赖，不推送/部署/发布。

## 一、问题

`TocFamilyService.parseAge` 对 JSON 数字直接 `Number.intValue()`：
- 请求体 `{"age": 5.9}` 被静默截断为 5 并写入；
- `{"age": 4294967297}` 发生 int 回绕变成 1，绕过 1-18 范围校验。

与前端 `validateTocAge`（TOC-UP-022：非整数拒绝、越界拒绝）语义不一致，且会写入错误年龄影响影子用户年级映射。

## 二、修复

- `backend/counseling-service/src/main/java/com/mindsafe/service/toc/TocFamilyService.java`：`parseAge` 对 `Double/Float` 要求有限且为整数值（否则「年龄格式不正确」），超 int 范围报「年龄需在 1-18 之间」；`BigDecimal` 仅接受标度去零后为整数，`BigInteger`/`Long` 超出 int 范围拒绝；字符串路径保持原校验；合法整数统一走 `requireAgeRange`（1-18）。
- 更新档案路径修复；创建请求 DTO 仍为 `Integer age`（API 契约未变）。无 schema/API 路径变更；无 `.env`/密钥改动。

## 三、验证（隔离 mktemp 副本，离线）

- 红测：`TocFamilyServiceTest.updateRejectsFractionalAndOverflowAge` 修复前失败（5.9 与 4294967297 均未抛错）。
- 绿测：定向 `TocFamilyServiceTest` **11 passed**；后端全量 6 模块 **2639 tests，0 failures，0 errors，0 skipped，BUILD SUCCESS**（46+72+530+1376+603+12）。
- 隔离边界：副本 `/private/tmp/mindsafe-toc-rem-OQWD42`（`mktemp` 新建、realpath 一致、非符号链接），缓存重定向 + `mvn -o` 离线；副本内 3 个外部符号链接来自原树 `.ae-state/.ae-runtime/bin/python*`（未执行，删除仅移除副本内链接、目标仍存在）。清理前校验后删除并确认 **ABSENT**；原树构建产物未触碰。
- 下一步：需负责人批准后推送触发 CI；本报告不构成正式商用发布批准。

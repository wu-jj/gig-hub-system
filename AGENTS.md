# 项目协作规则

- 开始前明确范围与完成条件；先定位后读取，返回必要片段、失败摘要和证据位置。
- 修后只复核改动与关联路径；保留受影响模块必要检查与验证证据，不把未覆盖项写成通过。
- 不自行扩大业务口径或发布范围，不运行指向现网的破坏性命令，不擅自发布、推送或复用凭据。
- 本项目当前为底座（认证 + RBAC）；业务数据权限、审批、订单等业务能力须经明确需求后接入，不把 RBAC 测试等同完整业务隔离验收。
- 不为测试修改生产业务语义；验证使用项目原生 JUnit / Spring Boot 测试，不引入 Postman 工程、模拟服务或额外验证脚本。
- 不创建 .github 及 GitHub Actions 配置，除非用户明确要求。
- 不使用或添加 `X-Dev-*` 之类身份兜底，不添加任意用户名登录、默认管理员或通配授权。
- Git 提交说明简洁，不添加 AI/Codex 归属信息。

## 项目概况

- Java 21 / Spring Boot 3.5.3 / Maven（pom.xml，无 Gradle Wrapper），包根 `com.scxd.gig`，服务端口 8077。
- 主要依赖：Spring Security、Spring Data JPA、Spring Session Data Redis、springdoc-openapi、Resilience4j、fastjson、Lombok、阿里云 OSS。
- 现有模块：`security`（认证、会话、RBAC 用户/角色/权限）、`application`（统一请求/响应与全局异常）、`util`；业务模块为 `organization`/`catalog`（基础资料）、`debug`（调试线）、`repair`（维修线）、`purchase`（采购支线）、`attachment`（MinIO 附件）、`notification`（消息待办）、`audit`（事件流水）、`idempotency`（写动作幂等）、`sequence`（单号）、`storage`（对象存储）。原 `order` 空骨架已删除，调试与维修分别由 `debug`、`repair` 承载。
- 当前无 src/test 测试与 docs/openapi.json；新增功能应补充原生 JUnit / Spring Boot 测试，接口文档由 springdoc 生成（/swagger-ui、/v3/api-docs）。

## 后端约定

- 分层 controller -> service -> repository，构造注入，外部接口使用 DTO；user 模块按 command（query/write）区分读写，沿用该风格。
- 对外响应统一走 `application/response/Response` 包装，异常经 `GlobalControllerAdvice` 处理，业务异常抛 `ServiceException`。
- 数据库为 MySQL（HikariCP 连接池），ORM 用 Spring Data JPA；会话及跨节点共享数据存 Redis（Spring Session Data Redis）。
- 新增数据库表或字段前，先列出名称、用途和现有结构无法满足的原因，取得用户明确同意后再改动。
- 配置目前只有单一 application.yml；其中数据库/Redis 明文密码为遗留问题，不得新增明文敏感配置、不得将其复制或扩散到其他文件，改动相关配置时优先迁移为环境变量注入。
- 修改认证或数据库语义必须运行 `mvn test` 与 `mvn package`，记录明确的未验证环境。

## 认证与授权约定

- 会话基于 Spring Session Redis：`AuthorizationHeaderHttpSessionResolver` 从请求头 `Authorization` 解析会话 ID（兼容 `Bearer ` 前缀），登录成功后通过响应头 `Authorization` 返回会话 ID；会话超时 1h。
- 登录走 `PasswordAuthenticationFilter` / `PasswordAuthenticationProvider` + `WebUserDetailsService`；登出路径 `/logout`，销毁会话并返回 HTTP 200。
- 授权配置在 `security.permit`：`publicUris` 免认证放行，`authenticated-uris` 仅要求登录，其余请求经 `ApiAuthorizationManager` 按 URI-权限（RBAC）校验，默认拒绝。
- 未认证返回 HTTP 401（`Http401AuthenticationEntryPoint`），无权限返回 HTTP 403（`AccessFailedHandler`）；401/403 不可被业务成功码掩盖。
- 保留上述会话解析与默认拒绝语义；不放宽 `publicUris`、`authenticated-uris` 兜底范围，除非用户明确要求。

## 审计日志

- 当前项目无审计模块。如需记录操作审计（谁、在什么时候、对什么、做了什么），须经明确需求后统一接入，不得各模块自行建操作日志表。
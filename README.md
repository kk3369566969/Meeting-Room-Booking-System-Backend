# 会议室预约系统 —— 后端服务（Spring Boot + MyBatis-Plus）

从原 Node.js 单体（`server/service.js`）抽离重构而来，业务规则、接口字段、错误码与响应结构保持一致，
小程序端只需把请求地址指向 `http://localhost:8080`。

## 技术栈

| 组件 | 版本 |
| --- | --- |
| JDK | 17 |
| Spring Boot | 4.2.0（Web / Validation / JSON） |
| MyBatis-Plus | 3.5.19（`mybatis-plus-spring-boot4-starter`） |
| MySQL | 8.x（库名 `meeting_room_booking`） |
| Lombok | 实体 / DTO / VO 简化样板代码 |

## 分层结构

```
com.campus.roombooking
├── MeetingRoomBookingApplication.java   启动类（@MapperScan）
├── common/                              公共能力
│   ├── api/          ApiResponse、ApiError（统一响应体 {ok,data} / {ok,error}）
│   ├── exception/    BizException、GlobalExceptionHandler
│   ├── context/      UserContext（当前登录用户，ThreadLocal）
│   ├── util/         Ids、Digests、TimeUtils（固定东八区）、Validators
│   └── constant/     BizLabels（状态/类别中文文案）
├── config/           BookingProperties（业务参数）、WebMvcConfig、DataInitializer
├── security/         AuthInterceptor（Bearer token 校验）
├── entity/           User、Room、Reservation、RoomBlock、Feedback、Punishment…
├── mapper/           每个实体一个 MyBatis-Plus Mapper（含自定义 SQL）
├── dto/              入参对象，统一 XxxDTO
├── vo/               出参对象，统一 XxxVO
├── service/          业务接口（18 个）
│   └── impl/         业务实现（XxxServiceImpl），含 CheckinService（签到与时段释放）
└── controller/       对外 REST 接口（按领域拆分，16 个）
```

命名约定：**DTO = 入参，VO = 返回前端，entity = 数据库实体**。Controller 不直接返回 entity。

签到相关：`common/util/GeoUtils`（球面距离）、`service/CheckinService`（窗口/照片/距离校验）、`controller/CheckinController`（`/reservations/{id}/checkin`）。时段释放由 `ReservationStatusService.sync` 统一落库，调用点在预约列表、详情、房间日程与新建预约四处。

## 业务规则（与 Node 版一致）

- 可预约窗口：当天起 7 天（`booking.policy.booking-days`），最早可提前 6 天（`booking.policy.max-advance-days`）。
- 开放时段 08:00—22:00，按整点/半点提交，`start < end`。
- 取消：开始前 5 小时可自助取消（`booking.policy.self-cancellation-lead-hours`），过点为管理员权限。
- 容量校验：`attendees <= room.capacity`。
- 冲突检测：同房间同时段有效预约（`pending` 未开始 / `approved` 未结束）不可重叠；停用区间同样占用。
- 幂等：创建预约、提交反馈、创建停用均带 `requestId`，同键同参返回原结果，同键异参报 `IDEMPOTENCY_MISMATCH`。
- 并发：`scope_locks` 表做房间/全局维度串行化，预约写入为单条原子 INSERT。
- 身份核验：`verification != approved` 时房间与预约接口返回 `IDENTITY_REQUIRED`；管理接口需 `admin_grants` 独立授权。
- 脱敏：日程占用条只返回 `{start,end,label}`，不含预约人、电话、用途。
- 签到：开始后 15 分钟内（`booking.policy.checkin-window-minutes`），须同时满足现场拍照与定位在 200 米内（`booking.policy.checkin-radius-meters`）；定位坐标系为 GCJ-02，基准点取 `rooms.latitude/longitude`，未配置坐标时跳过距离校验并打 WARN。
- 时段释放：开始后超过签到窗口仍未签到，状态转 `no_show` 并从冲突判定中排除，时段立即释放。落库时机为「读到即落库」——预约列表、详情、房间日程、新建预约四个入口都会先同步再判定，不依赖定时任务。

## 接口一览

统一前缀 `/api`，除登录与健康检查外均需 `Authorization: Bearer <token>`。

| 领域 | 接口 |
| --- | --- |
| 认证 | `POST /auth/login`、`GET /auth/me`、`POST /auth/logout` |
| 资料 | `PUT /profile/avatar`、`POST /profile/identity`、`GET /profile/identity/history` |
| 会议室 | `GET /rooms?date=`、`GET /rooms/{roomId}?date=` |
| 预约 | `POST /reservations`、`GET /reservations/mine`、`GET /reservations/{id}`、`POST /reservations/{id}/cancel`、`POST /reservations/{id}/checkin`、`GET /reservations/{id}/checkin-photo` |
| 通知 | `GET /notifications`、`POST /notifications/{id}/read`、`POST /notifications/reservation/{reservationId}/read` |
| 反馈 | `POST /feedback`、`GET /feedback/mine` |
| 管理-看板 | `GET /admin/dashboard` |
| 管理-预约 | `GET /admin/reservations`、`GET /admin/reservations/{id}`、`POST /admin/reservations/{id}/review`、`POST /admin/reservations/{id}/cancel` |
| 管理-会议室 | `GET/POST /admin/rooms`、`PUT/DELETE /admin/rooms/{roomId}` |
| 管理-停用 | `POST /admin/room-blocks/preview`、`POST /admin/room-blocks`、`POST /admin/room-blocks/{id}/release` |
| 管理-身份 | `GET /admin/identities`、`POST /admin/identities/{id}/review` |
| 管理-用户 | `GET /admin/users`、`POST /admin/users/{userId}/punish`、`POST /admin/punishments/{id}/release` |
| 管理-反馈 | `GET /admin/feedback`、`POST /admin/feedback/{id}/reply` |
| 兼容入口 | `POST /api`（body: `{action, payload}`，供现有小程序零改动联调） |

每个 Controller 方法均有中文 Javadoc，说明用途、依赖的前置条件和可能的错误码。

## 运行

```bash
# 1. 确保 MySQL 已启动，且已导入原项目的 database/mysql-init.sql
#    已有旧库（2026-12-04 之前建的）再执行一次签到字段迁移：
#    mysql -uroot -p < database/migrations/2026-12-04-checkin.sql
# 2. 配置（可用环境变量覆盖）
#    DB_URL / DB_USERNAME / DB_PASSWORD
# 3. 构建与启动
mvn -DskipTests package
java -jar target/meeting-room-booking-backend-1.0.0.jar
# 4. 健康检查（默认端口 3000，与原 Node 服务一致，小程序端无需改 baseUrl）
curl http://localhost:3000/api/health
```

开发环境内置测试账号（虚构数据）：`demo-student/student123`、`demo-admin/admin123`、
`demo-teacher/teacher123`、`demo-guest/guest123`（未核验身份）。

Windows 下也可以直接双击 `start.bat`：它会检查 JDK、检查 jar 是否存在、检查 3000 端口是否被占用，
出错时停住窗口并给出处置办法，方便非开发同学部署。**该文件必须保持 GBK/ANSI 编码**，
用编辑器另存为 UTF-8 会导致中文乱码、部分行被 cmd 截断。用 IDEA 直接运行
`MeetingRoomBookingApplication` 时不需要它。

## 配置项（application.yml）

```yaml
server:
  port: 3000                        # 与原 Node 服务同端口，小程序端无需改 baseUrl
spring:
  datasource:
    url: ${DB_URL:jdbc:mysql://localhost:3306/meeting_room_booking?...}
    username: ${DB_USERNAME:root}
    password: ${DB_PASSWORD:1234}
booking:
  policy:
    booking-days: 7                 # 可预约天数
    max-advance-days: 6             # 最大提前天数
    self-cancellation-lead-hours: 5 # 自助取消提前量
    checkin-window-minutes: 15      # 签到窗口：开始后多少分钟内有效
    checkin-radius-meters: 200      # 签到定位允许的最大偏差
    punishment: { min-days: 7, max-days: 180 }
    manager: { name: 曹闯老师, qq: "28061535" }
  dev-login: true                   # 生产环境务必置为 false
  seed-on-empty: true               # 空库首次启动自动写入演示数据
```

数据源支持 `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` 环境变量覆盖。

## 日志约定

统一用 Lombok `@Slf4j`，按「能不能据此定位问题」分级：

| 级别 | 用途 | 典型内容 |
| --- | --- | --- |
| INFO | 业务关键节点 | 登录成功、预约提交/创建/取消/审核、停用预览/创建/解除、身份提交与审核、限制施加与解除、反馈提交与回复、会议室增删改 |
| WARN | 业务拒绝或异常路径 | 幂等键冲突、越权、超时取消、时段冲突、容量超限、停用版本失效、重复处理 |
| DEBUG | 高频或无排障价值 | 等锁耗时、幂等重放、通知推送、审计落库、会话签发/吊销 |
| ERROR | 未预期异常 | 仅 `GlobalExceptionHandler`，附堆栈，不返回给客户端 |

几条硬约束：

- **不记录敏感信息**：密码、会话令牌、门禁密码一律不落日志；手机号不打，反馈正文只记长度。
- 401 会话过期属于客户端常态，降到 DEBUG，避免刷屏掩盖真正的业务异常。
- 等锁超过 500ms 自动升级为 WARN，便于发现并发竞争。

想看细粒度链路，把 `application.yml` 里这行打开即可：

```yaml
logging:
  level:
    com.campus.roombooking.service.impl: debug
```

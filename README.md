# LabBook · 高校实验室共享设备预约系统

一个能直接跑起来的垂直领域后端：学生按 30 分钟粒度预约实验室设备，贵重设备走管理员审批，到点签到，爽约扣信用分，信用分跌破 60 分自动暂停预约资格。

界面是时间轴排期表：左边设备列表，右边当天 28 个时段格子，已占用的格子标红，自己的预约标蓝，点两下就能圈出一段预约。

---

## 一、为什么这个项目值得写

同一个时间段只能被一个人占用，这是所有人都会遇到的并发问题，但多数小项目是用一句 `if` 判重解决的 —— 两个请求同时通过判断就会写进两条重叠预约。

这个项目的做法是把「区间重叠」退化成「同一格被插入两次」：一次预约先被切成若干个 30 分钟格子，每格单独落一行，再靠 `(equipment_id, slot_start)` 唯一索引让数据库自己拒绝第二个写入者。并用真实的并发脚本验证过：两个线程同时抢同一时段，一个 200、一个 409。

除了并发，还有四块是能讲清楚的设计：预约状态机、信用分与爽约惩罚、管理员审批流、定时任务（爽约判定与自动完成）。

---

## 二、技术栈

| 分层 | 选型 | 说明 |
| --- | --- | --- |
| 语言/框架 | JDK 17 + Spring Boot 3.3.5 | |
| 持久化 | Spring Data JPA + H2（文件模式） | 换 MySQL 只改 `spring.datasource.url`，建表交给 `ddl-auto` |
| 鉴权 | 自写拦截器 + 本地 Token 表 | 不引 Spring Security，40 行讲得清 |
| 密码 | spring-security-crypto 的 BCrypt | 只取工具类，不引整套框架 |
| 前端 | 原生 HTML + CSS + JS | 零构建，直接由 Spring 托管静态文件 |
| 测试 | JUnit 5 + MockMvc + PowerShell 脚本 + CDP 浏览器 e2e | 四层验证 |

---

## 三、领域模型（5 张表）

| 表 | 关键字段 | 说明 |
| --- | --- | --- |
| `app_user` | username(unique)、password_hash、role、credit_score | 学生 / 教师 / 管理员，信用分默认 100 |
| `equipment` | code(unique)、name、category、location、status、requires_approval | 不存"当前占用"，占用只由格表表达 |
| `booking` | equipment_id、user_id、start_time、end_time、status、@Version | 预约单，`end_time` 不含右端 |
| `booking_slot` | equipment_id + slot_start（**唯一索引**）、booking_id | 一次预约切成 N 行，防双订的地基 |
| `credit_log` | user_id、booking_id、delta、reason、balance_after | 每一次加减分的流水，可追溯 |

---

## 四、核心设计

### 1. 时段栅格 + 唯一索引：并发正确性交给数据库

- 营业时段 08:00–22:00，每 30 分钟一格，一天 28 格；
- 提交预约时先校验（对齐、在工作时段内、不跨日、单次 ≤4 小时、最多提前 14 天），再把区间切成格；
- 每格落一行 `booking_slot`，唯一索引 `uk_slot_equipment_start(equipment_id, slot_start)`；
- 插入前会先查一遍已占用的格，给出「09:30 刚被别人预约了」这种精确提示（**查询负责体验**），
  但**正确性只认唯一索引**：并发进来时后到者会撞 `DataIntegrityViolationException`，转成 409「该时段刚被别人抢走」。

### 2. 预约状态机

```
PENDING ──→ APPROVED ──→ CHECKED_IN ──→ COMPLETED
   │            │
   ├─→ REJECTED └─→ NO_SHOW
   └─→ CANCELED ←──┘
```

迁移规则写在枚举的 `canTransitionTo` 里，接口层只管调用，避免出现「已签到的预约被取消」这种没法解释的数据。
只有 `PENDING / APPROVED / CHECKED_IN` 占着时段，取消、驳回、完成后才释放格子。

### 3. 信用分与爽约

| 事件 | 分值 |
| --- | --- |
| 初始 | 100 |
| 按时完成 | +2（上限 100） |
| 迟到取消（开始前 2 小时内） | -3 |
| 到点未签到（宽限 15 分钟） | -10 |
| 低于 60 分 | 禁止发起新预约（403） |

每次加减分都写一条 `credit_log`，用户端能查到「哪一次预约扣的分」。

### 4. 管理员审批

`requires_approval = true` 的设备（显微镜、离心机、GPU 工作站）提交后是 `PENDING`，需要管理员审批；
普通设备（示波器、3D 打印机）提交后直接 `APPROVED`。驳回会释放时段并记录驳回理由。

### 5. 定时任务

每 5 分钟扫一次：

- `APPROVED` 且开始时间已过 15 分钟 → 置 `NO_SHOW`、释放格、扣 10 分；
- `CHECKED_IN` 且结束时间已过 → 自动 `COMPLETED`、释放格、加 2 分。

每条预约单独开一个事务（`TransactionTemplate`），一条失败不影响其他。

---

## 五、API 速查

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/api/auth/login` | `{username, password}` → token + 角色 + 信用分 |
| POST | `/api/auth/logout` | 注销 |
| GET | `/api/auth/me` | 当前用户 |
| GET | `/api/equipments?keyword=` | 设备列表（支持名称/编号/类别模糊搜索） |
| GET | `/api/equipments/{id}` | 设备详情 |
| POST | `/api/bookings` | `{equipmentId,start,end,purpose}` 新建预约 |
| GET | `/api/bookings/my?status=&page=&size=` | 我的预约 |
| GET | `/api/bookings/schedule?equipmentId=&date=` | 某设备某天的排期（28 格 + 预约块） |
| POST | `/api/bookings/{id}/cancel` | 取消 |
| POST | `/api/bookings/{id}/check-in` | 签到 |
| POST | `/api/bookings/{id}/complete` | 完成 |
| GET | `/api/admin/bookings/pending` | 待审批列表 |
| POST | `/api/admin/bookings/{id}/approve` \| `/reject` | 审批 |
| POST | `/api/admin/equipments/{id}/status` | 冻结/恢复设备 |
| GET | `/api/stats` | 全局统计（使用率、爽约数、平均信用分） |
| GET | `/api/credits/me` | 我的信用分与流水 |

统一响应：`{"code":0,"message":"ok","data":...}`；业务错误码与 HTTP 状态码一致（400/401/403/404/409）。

---

## 六、运行

```powershell
# 编译
mvn -B -DskipTests package

# 启动（默认 8081，避免和另一个作品冲突）
java -jar target\lab-booking-0.0.1-SNAPSHOT.jar
```

打开 <http://127.0.0.1:8081/>，演示账号：

| 账号 | 密码 | 角色 |
| --- | --- | --- |
| alice | 123456 | 学生（林小艾） |
| bob | 123456 | 学生（陈博） |
| admin | admin123 | 设备管理员 |

H2 控制台：<http://127.0.0.1:8081/h2-console>（JDBC URL 见 `application.yml`）。

---

## 七、测试证据

四层验证，全部可复跑：

| 层 | 命令 | 规模 | 结果 |
| --- | --- | --- | --- |
| 单元测试 | `mvn test` | SlotGridTest 12 + BookingStatusTest 5 = 17 | 全绿 |
| 接口回归 | `mvn test` | BookingApiTest 13（MockMvc 走真实拦截器） | 全绿 |
| 接口冒烟 | `powershell scripts\smoke-test.ps1` | 72 项断言（含真实并发） | 72 PASS / 0 FAIL |
| 浏览器 e2e | `node scripts\browser-e2e.js` | 21 项断言（CDP 驱动真实 Chrome） | 21 PASS / 0 FAIL |

**JUnit 合计 30 项。**

冒烟脚本覆盖：

- 三个账号登录、错误密码 401、无 token 401；
- 设备列表与中文关键字搜索；
- 排期 28 格、状态从 `FREE` 变成 `PENDING_OTHER` / `MINE`；
- 需审批 → `PENDING`，免审批 → `APPROVED`；
- 别人抢同时段 409、自己重复 409、同一时间约第二台设备 409；
- 未到时间签到 400、待审批签到 409、未签到直接完成 409；
- 取消后格子释放；
- 管理员审批、重复审批 409、学生调管理员接口 403；
- 7 类非法时间（未对齐 / 反向 / 开门前 / 关门后 / 超时长 / 过去 / 超 14 天）全部 400；
- 冻结设备后不可预约；
- **两个线程同时抢同一时段：一个 200、一个 409**；
- 统计与信用分字段；
- 收尾清理。

浏览器 e2e 覆盖：登录 → 选设备 → 切日期 → 点两格圈出区间 → 填用途提交 → 看到「待审批」→ 切管理员审批 → 切回学生看到「已通过」→ 签到被拒（还没到时间）→ 取消 → 格子全释放。

---

## 八、已知取舍

1. **单机内存限流**：分片级令牌桶换成按用户的固定窗口，多实例部署要换 Redis；
2. **定时任务没有分布式锁**：多实例会重复扫，靠状态判断幂等，生产要用 ShedLock；
3. **不支持跨天预约**：跨天要拆成两次，明确报错而不是悄悄截断；
4. **信用分为 0–100 的简单模型**：没有申诉、没有人工恢复；
5. **H2 文件库**：单机可用，生产换 MySQL 并加索引调优；
6. **排期只查一天**：周视图需要新的聚合接口。

## 九、后续能加什么

- 设备分组与实验室维度（一栋楼多台设备，按房间筛选）；
- 候补队列（满员后排队，有人取消自动通知）；
- 评价与设备使用报告；
- MySQL + Docker Compose 一键起；
- GitHub Actions 跑 `mvn test` 挂构建徽章。

---

## 十、目录结构

```
lab-booking/
├── src/main/java/com/example/lab/
│   ├── auth/        登录、Token、拦截器、登录防爆破
│   ├── common/      统一返回、业务异常、全局异常处理、ThreadLocal 上下文
│   ├── config/      Web 配置、种子数据
│   ├── equipment/   设备
│   ├── booking/     预约、时段栅格、状态机、排期聚合
│   ├── credit/      信用分与流水
│   └── admin/       管理员接口
├── src/main/resources/static/index.html   演示页（零构建）
├── src/test/java/                          JUnit（30 项）
├── scripts/
│   ├── smoke-test.ps1                     接口冒烟（72 项）
│   ├── Par.cs                             并发测试用的双线程发请求助手
│   └── browser-e2e.js                     浏览器端到端（21 项）
└── docs/
    ├── RESUME.md      这个项目怎么写进简历
    ├── INTERVIEW.md   这个项目的面试问答
    └── AUDIT.md       自审记录
```

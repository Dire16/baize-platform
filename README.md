# 白泽（baize-platform）

> **晓万物之情，定万象之规** · 业务本体图谱：**白泽图**  
> 面向国有企业集团及所属单位的通用业务协同、合规执行与企业过程改进能力平台

---

## 一、第 1 周已落地底座清单

- **后端模块化单体 (`baize-backend`)**：Java 17+ / Spring Boot 3.3.5 / Spring Security (Stateless JWT) / MyBatis-Plus / Flyway 10 / PostgreSQL 16
  - 严格按架构方案拆分为 `security`、`ontology`、`adapter`、`rule`、`action`、`agent`、`extraction`、`audit` 包结构
  - **Flyway 12 张核心表 DDL**（[V1__init_core_12_tables.sql](baize-backend/src/main/resources/db/migration/V1__init_core_12_tables.sql)，自动兼容是否安装 `pgvector` 扩展）
  - **初始演示数据**（[V2__seed_demo_data.sql](baize-backend/src/main/resources/db/migration/V2__seed_demo_data.sql)，含 4 个预设角色、多场站与水务本体实例、老师傅经验卡、5 类知识库含机密财务库、强制 RULES、双方案沙盘与初始审计记录）
  - **四维权限硬拦截器 (`FourDimPermissionGuard`) & 三层动态视图投影 (`ViewProjectionService`)**：
    - ① 数据源权限校验
    - ② 场站/本人行级 ABAC 硬隔离（跨场站直接红牌拦截并记入审计账本）
    - ③ 分类知识库 KB-ACL 硬拦截（未授权探查财务机密库返回 `KB_BUSINESS_AUTH_DENIED`）
    - ④ Action 二次鉴权 + 职责分离 SoD（集团监管严禁越级改一线单，返回 `PERM_SOD_VIOLATION`）
- **前端统一门户 (`baize-frontend`)**：Vue 3 + TypeScript + Vite + Pinia + Vue Router + Tailwind CSS + Element Plus
  - 已引入 **白泽品牌图标 Logo**（`public/baize-logo.png` 作为 Favicon，`src/assets/baize-logo.png` 作为侧边栏品牌徽标）
  - Apple Sequoia × Material 3 极简通透毛玻璃视觉 + 高对比度深红底白字越权拦截条
  - 内置 4 个预设角色一键切换、动态按权显隐菜单与四维越权拦截实时联调面板

---

## 二、本地快速启动指南

### 1. 配置本地 PostgreSQL 密码

假设你已在本地 PostgreSQL 创建好数据库 `baize_platform`（若未建库可执行 `CREATE DATABASE baize_platform;`）：

```bash
cd baize-backend/src/main/resources
cp application-local.yml.example application-local.yml
```

编辑 `application-local.yml` 填入你的本地 PostgreSQL 密码（`application-local.yml` 已加入 `.gitignore`，不会被提交到 Git）。

> 如需用 Docker 一键启动含 `pgvector` 的 PostgreSQL 16，也可以在仓库根目录运行 `docker compose up -d`。

### 2. 启动后端（Spring Boot 3，端口 `18080`）

```bash
cd baize-backend
mvn spring-boot:run
```

启动后 Flyway 自动执行待应用的迁移。V15 开始记录规章历史，升级和验证步骤见[白泽 P0 验收](docs/白泽-P0验收.md)。

### 3. 启动前端（Vue 3 + Vite，端口 `15173`）

```bash
cd baize-frontend
npm install
npm run dev
```

浏览器打开 `http://localhost:15173` 并使用账号密码登录。仓库默认关闭演示快切，未入库的 application-local.yml 和环境变量可能覆盖此值。仅在隔离演示库启动后端时设置 BAIZE_DEMO_QUICK_SWITCH=true。结束后显式设为 false 并重启后端。

### 4. 演示与回归

- 在「演示 → 公交派单」确认重开会归档上轮未结束的演示事件。继续同一张单时，直接点角色姓名。
- 未配置模型也能办理。张调度可在「事件与工单中心 → 我的待办」中选择待派公交事件，点「人工派单」。详情、待办卡和本轮分析失败提示也有入口。人工确认执行与模型辅助派单相同的权限、规章和资源校验。
- 后端离线回归使用 Java 17 和独立 PostgreSQL 空库。按[交接文档第 7 节](docs/白泽-剩余开发任务与智能体交接.md#7-回归命令与交付要求)设置 isolated 配置。真实模型萃取和外部联调单独验收。
- 前端在 baize-frontend 目录执行 npm run build。浏览器回归需要已安装的 Chrome、Playwright 和带种子数据的独立测试后端。具体步骤见[事件与工单中心验收](docs/白泽-事件与工单中心验收.md)。

# Baize (白泽) Enterprise UI Design System (`DESIGN.md`)

> Single source of truth for all frontend pages and AI-assisted UI generation in **白泽 · 国企通用业务协同与合规执行底座**.
> Style Direction: **Crisp Enterprise Precision** (inspired by Linear / Stripe / Vercel Light Workbench — high clarity, hairline borders, neutral surfaces, restrained single-accent color, zero decorative clutter).

---

## 1. Visual Theme & Atmosphere

- **Tone**: Authoritative, calm, structured, high-density-yet-breathable enterprise workbench.
- **Core Principle**: **Surface & border hierarchy over blur & gradients.** Never stack frosted glass on frosted glass. Use crisp solid white surfaces (`#FFFFFF`) over a quiet neutral canvas (`#F7F8FA`) separated by `1px` hairlines (`#E5E7EB`).
- **Anti-Patterns (Strictly Banned)**:
  - Multi-color radial gradient ambient blobs behind working tables/forms.
  - Rainbow badge soup (more than 2 accent colors on a single card).
  - Glossy gradient pill buttons (`rounded-full` + `linear-gradient`) for standard CRUD actions.
  - Mixed corner radii within the same component family.
  - Unstructured walls of helper text; keep subtitles concise (1 line).

---

## 2. Color Palette & Semantic Tokens

All UI components MUST reference CSS variables defined in `baize-frontend/src/style.css` (or matching Tailwind slate/blue neutral tokens). Never invent random accent colors.

### Neutral Surfaces & Borders (Cool Slate Neutral)
| Role | Token | Hex | Usage |
|---|---|---|---|
| App Canvas | `--bz-bg-canvas` | `#F7F8FA` | Page background |
| Elevated Surface | `--bz-bg-surface` | `#FFFFFF` | Cards, panels, tables, modals |
| Subtle Surface | `--bz-bg-subtle` | `#F3F4F6` | Inset trays, table header, segmented track |
| Hover Surface | `--bz-bg-hover` | `#F8FAFC` | Row hover, ghost button hover |
| Border Default | `--bz-border` | `#E5E7EB` | Cards, dividers, inputs |
| Border Strong | `--bz-border-strong` | `#D1D5DB` | Secondary buttons, active borders |

### Typography Ink
| Role | Token | Hex | Usage |
|---|---|---|---|
| Primary Ink | `--bz-text-primary` | `#0F172A` | Headings, primary labels, key metrics |
| Secondary Ink | `--bz-text-secondary` | `#475569` | Body copy, descriptions, table cells |
| Muted Ink | `--bz-text-muted` | `#64748B` | Captions, metadata, helper labels |
| Subtle Ink | `--bz-text-subtle` | `#94A3B8` | Placeholders, disabled text |

### Brand Accent (Single Primary Accent Lock)
| Role | Token | Hex | Usage |
|---|---|---|---|
| Brand Primary | `--bz-accent` | `#1D4ED8` | Primary CTA, active tab indicator, selected state |
| Brand Hover | `--bz-accent-hover` | `#1E40AF` | Primary CTA hover |
| Brand Soft Bg | `--bz-accent-soft` | `#EFF6FF` | Selected row, active pill tint |
| Brand Soft Border | `--bz-accent-border` | `#BFDBFE` | Active card ring / focus outline |

### Semantic Status (Status Indicators ONLY — Never Decorative)
- **Success / Online**: Dot `#10B981`, Text `#047857`, Bg `#ECFDF5`, Border `#A7F3D0`
- **Warning / Attention**: Dot `#F59E0B`, Text `#B45309`, Bg `#FFFBEB`, Border `#FDE68A`
- **Danger / Compliance Rule Redline**: Dot `#EF4444`, Text `#B91C1C`, Bg `#FEF2F2`, Border `#FECACA`

---

## 3. Typography Rules

- **Primary Font Stack**: `-apple-system, BlinkMacSystemFont, "Inter", "PingFang SC", "Hiragino Sans GB", "Microsoft YaHei", sans-serif`
- **Monospace Stack** (codes, endpoints, JSON, schema keys): `"JetBrains Mono", "SFMono-Regular", Consolas, "Liberation Mono", Menlo, monospace`
- **Scale**:
  - Page Title (`h2`): `16px`, `font-semibold (600)`, `tracking-[-0.015em]`, `#0F172A`
  - Section / Card Title: `13.5px–14px`, `font-semibold (600)`, `#0F172A`
  - Body / Table Cell: `12.5px–13px`, `font-normal (400)`, `#334155`, `leading-relaxed`
  - Meta / Badge / Mono Code: `11px–11.5px`, `font-medium (500)`
  - All numeric counters, latencies, and KPIs MUST apply `.tabular` (`font-variant-numeric: tabular-nums`).

---

## 4. Shape, Radius & Elevation Lock

| Element | Radius | Border / Shadow |
|---|---|---|
| Workspace Panel / Container | `12px` (`rounded-xl`) | `1px solid #E5E7EB`, `shadow-[0_1px_2px_rgba(15,23,42,0.04)]` |
| Content Card | `10px` (`rounded-[10px]`) | `1px solid #E5E7EB`, hover `border-[#CBD5E1]` + subtle lift |
| Buttons & Inputs | `8px` (`rounded-lg`) | Flat crisp styling — **no pill buttons** for form/table/card actions |
| Tags & Code Chips | `6px` (`rounded-md`) | `1px solid` neutral `#E2E8F0` on `#F8FAFC` by default |
| Modals | `14px` (`rounded-[14px]`) | Solid `#FFFFFF` `.glass-modal` over `.modal-scrim` (mandatory) |

---

## 5. Component Standards

### Buttons (Strictly 3 Variants)
1. **Primary (`.bz-btn-primary`)**: Solid `#1D4ED8`, white text, `rounded-lg`, `h-8` (compact) or `h-9` (modal), single primary action per toolbar/card.
2. **Secondary (`.bz-btn-secondary`)**: White background, `1px solid #D1D5DB`, `#334155` text, `rounded-lg`, hover `#F8FAFC`.
3. **Ghost (`.bz-btn-ghost`)**: Transparent background, `#475569` text, hover `#F1F5F9` + `#0F172A`.

### Segmented Control / Tabs
- Prefer clean bottom-border underline tabs (`border-b-2 border-[#1D4ED8]`) for top-level page views, and compact `#F3F4F6` segmented switches (`rounded-lg`, `p-0.5`, active white card `rounded-md shadow-xs`) for secondary view modes.

### Tags & Metadata Badges
- Technical tags (protocol, authType, schema field keys) use **neutral slate** (`bg-slate-100 text-slate-700 border border-slate-200/80`).
- Reserve colored chips exclusively for **connection status** (online/offline) and **mandatory redline rules**.

### Tables
- Clean `#F8FAFC` sticky header with `11.5px font-semibold text-slate-500`, `1px solid #E5E7EB` bottom border.
- Row height comfortable (`py-3 px-4`), crisp hover `#F8FAFC`, selected row `#EFF6FF` with `2px` left accent bar.

---

## 6. Copy Budget & Anti-AI-Slop Rules（文案预算与信息降噪红线）

> 核心目标：消除 AI 生成页面常见的“满屏解释性废话、重复计数、冗余横幅、多行说明堆砌”，让企业工作台回归 **低噪音、高扫读效率**。

### 6.1 绝对禁止（Anti-Verbose Blacklist）
- **禁止冗余页头副标题**：页面主标题（`h2`）和二级工具栏标题默认**不写副标题**；禁止用一句话重复下面 Tab 或按钮已经表达清楚的功能（如“统一管理外部系统接口、轻托管台账模型……”）。确有业务必要时，限单行且 `≤ 18` 个汉字。
- **禁止 AI 解释腔与系统自白**：严禁在正文、预览卡片或提示条里堆砌“已为您智能解析……”“支持……可随时……”“提交时触发后端四维二次鉴权并落盘写入审计账本”等长段自白文案，统一改用**短标签 / 状态点 / Tooltip** 表达。
- **禁止暴露底层表名**：禁止在面向业务人员的工具栏标题旁堆叠数据库物理表名（如 `sys_connector_config`、`onto_link_type`）。
- **禁止计数重复**：当下方 Tab 标签已显示数量角标时，上方页头禁止再平铺一整行重复的 KPI 计数条；页头只保留无法从 Tab 直接看出的**健康度/状态汇总**（如 `AI 就绪 6/7`）。
- **禁止行内标签墙**：表格行内禁止并排塞入多组多标签字段（如同时展示 3 个别名 Tag + 2 个字段 Schema Tag + 接入模式 Tag + 状态 Tag）。

### 6.2 单元素文案字数预算（Hard Copy Budget）
| 界面元素 | 上限约束 | 说明 |
|---|---|---|
| 页面/区块标题 | `≤ 10` 字 | 直接写业务名词，不加修饰语 |
| Tab 名称 | `≤ 6` 字 | 可附 1 个纯数字角标 |
| 按钮文案 | `2–6` 字 | 动宾短语（如 `新建元本体`、`导出`、`编辑`） |
| 卡片描述 | `0–1` 行 | 元数据已自明时直接省略，不硬凑描述 |
| 卡片/行内标签 | `≤ 2` 个 | 其余属性收进详情面板或 Tooltip |
| AI 输出 / 预览块 | 结构化优先 | 采用「状态点 + 关键字段 + 可折叠详情」，禁止大段解释性独白 |

### 6.3 渐进式披露（Progressive Disclosure）
- **低频操作收纳**：每个工具栏最多直接展示 **3 个控件**（1 个主按钮 + 1~2 个次按钮）；导入/导出、辅助工具等次级操作统一收纳进 `更多` 下拉菜单。
- **次要细节后置**：字段明细、别名列表、规则说明、底层 JSON 统一放入右侧详情面板、抽屉、弹窗或悬浮 `title` 提示，不撑高主列表行高。

---

## 7. Layout & Anti-Squeeze Budgets（布局防挤压与防变形铁律）

> 标准桌面视口 `1280px` 下，扣除左侧 `218px` 导航栏与外边距（约 `254px`），主工作区 `<main>` 可用宽度仅约 **`1026px`**。所有分栏与表格必须按 **`1026px` 安全基线** 设计，确保零挤压、零断字变形。

### 7.1 主从分栏（Master-Detail）防挤压规范
- **分栏表格列数上限**：当表格与右侧详情/预览面板并排展示时，表格**最多保留 4–5 列**（核心对象标识、简短模式/状态、1–2 个窄数字列、操作列）；高宽度数组字段（别名、字段 Schema、长描述）**严禁**放在分栏表格中，统一移至右侧详情面板，或在用户**收起右侧面板（全宽模式）**时自动展开显示。
- **右侧检查器宽度锁**：右侧详情/预览面板在 `xl+` 视口采用固定宽度 `w-[390px]` ~ `w-[420px]`（`shrink-0`），并提供**收起/展开**切换按钮，保证左侧表格随时可切回 100% 全宽。
- **窄容器表单单列律**：任何宽度 `< 480px` 的面板或侧栏内的表单，**必须使用单列布局**（或垂直堆叠 Label + 控件），禁止强行使用 `sm:grid-cols-2` 并在 Label 同一行塞入长类型标签导致文字撞车变形。

### 7.2 单元格与控件防变形约束
- 状态标签、短模式标签、数字列、操作按钮必须加 `whitespace-nowrap shrink-0`，严禁中文逐字竖排折行。
- 弹性名称列必须加 `min-w-0` 与 `truncate`（配原生 `title` 展示全文），严禁长英文 `typeCode` / URL 撑破容器。
- 表格必须使用干净的 `table-fixed` 或明确列宽分配，优先消除不必要的横向滚动条。

---

## 8. Agent Execution Checklist

Before finishing any UI change:
1. Verify **at most 1 primary button** per card/toolbar, and **at most 3 direct controls** per section toolbar (overflow into a dropdown menu).
2. Verify **zero redundant subtitles, zero AI-speak walls of text, and zero duplicated KPI counts**.
3. Verify **no rainbow badges** (technical metadata stays neutral gray/slate; at most 2 tags per card/row).
4. Verify **anti-squeeze at 1280px desktop width** (`~1026px` main content width): split tables have `≤ 5` columns, narrow panes (`< 480px`) use single-column forms, and no labels/badges wrap vertically.
5. Verify **consistent corner radius** (`12px` panel / `10px` card / `8px` button & input / `6px` tag).
6. Verify **all modals** use `.modal-scrim` + solid white `.glass-modal` with no illegal Tailwind opacity modifiers (e.g. `/97`).
7. Verify **Build passes** (`npm run build`) and visually verify rendered layout at desktop width.

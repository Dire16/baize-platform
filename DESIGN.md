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

## 6. Agent Execution Checklist

Before finishing any UI change:
1. Verify **at most 1 primary button** per card/toolbar.
2. Verify **no rainbow badges** (technical metadata stays neutral gray/slate).
3. Verify **consistent corner radius** (`12px` panel / `10px` card / `8px` button & input / `6px` tag).
4. Verify **all modals** use `.modal-scrim` + solid white `.glass-modal` with no illegal Tailwind opacity modifiers (e.g. `/97`).
5. Verify **Build passes** (`npm run build`) and visually verify rendered layout at desktop width.

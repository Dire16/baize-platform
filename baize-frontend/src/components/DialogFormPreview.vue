<template>
  <div
    class="flex flex-col overflow-hidden"
    :class="frameless ? 'bg-slate-50/50' : 'bz-surface bg-slate-50/60'"
  >
    <!-- Compact Preview Toolbar -->
    <div
      class="px-3.5 py-2 bg-white border-b border-slate-200 flex items-center justify-between gap-2 shrink-0"
    >
      <div class="flex items-center gap-2 min-w-0">
        <span class="w-1.5 h-1.5 rounded-full bg-emerald-500 shrink-0"></span>
        <span class="text-[12px] font-semibold text-slate-900 truncate">
          {{ compact ? '对话预览' : '对话表单预览' }}
        </span>
        <span v-if="!compact && mode !== 'ontology'" class="bz-tag text-[10.5px] shrink-0">
          {{ modeLabel }}
        </span>
      </div>

      <!-- Dynamic System Role Perspective Switcher (Ontology role projection) -->
      <div v-if="mode === 'ontology' && effectiveRoles.length > 0" class="flex items-center gap-1.5 shrink-0">
        <div
          v-if="!compact && effectiveRoles.length <= 4"
          class="bz-segmented text-[10.5px] shrink-0"
        >
          <button
            v-for="r in effectiveRoles"
            :key="r.roleCode"
            type="button"
            class="bz-seg-btn px-2 py-0.5 flex items-center gap-1"
            :class="{ active: selectedRole === r.roleCode }"
            :title="`${r.roleName} (${r.roleCode})`"
            @click="selectPreviewRole(r.roleCode)"
          >
            <span
              v-if="hasExplicitRoleViewConfig"
              class="w-1.5 h-1.5 rounded-full shrink-0"
              :class="isRoleConfiguredVisible(r.roleCode) ? 'bg-emerald-500' : 'bg-slate-300'"
            ></span>
            <span class="max-w-[78px] truncate">{{ r.roleName }}</span>
          </button>
        </div>
        <select
          v-else
          :value="selectedRole"
          class="bz-input h-6 px-2 text-[11px] font-medium text-slate-700 max-w-[172px] cursor-pointer"
          title="切换系统角色视角预览不同元本体视图"
          @change="selectPreviewRole(($event.target as HTMLSelectElement).value)"
        >
          <option v-for="r in effectiveRoles" :key="r.roleCode" :value="r.roleCode">
            {{ r.roleName }}{{ hasExplicitRoleViewConfig ? (isRoleConfiguredVisible(r.roleCode) ? ' ✓' : ' (不可见)') : '' }}
          </option>
        </select>
      </div>
      <span v-else class="text-[11px] text-slate-400 shrink-0 whitespace-nowrap">实时同步</span>
    </div>

    <!-- JSON Syntax Warning Banner (non-blocking) -->
    <div
      v-if="parseError"
      class="mx-3.5 mt-2.5 rounded-lg bg-amber-50 border border-amber-200 px-3 py-1.5 text-[11.5px] text-amber-800 shrink-0"
    >
      JSON 未闭合：{{ parseError }}
    </div>

    <!-- Stream Body -->
    <div class="p-3.5 space-y-2.5 overflow-y-auto flex-1 min-h-0">
      <!-- Concise Simulated User Prompt -->
      <div class="flex justify-end">
        <div class="max-w-[90%] rounded-lg rounded-tr-sm bg-blue-700 text-white px-3 py-1.5 text-[12px] leading-snug">
          {{ simulatedUserPrompt }}
        </div>
      </div>

      <!-- Compact Semantic / Rule Status Strip (hidden when Inspector already displays detail tab) -->
      <div
        v-if="mode === 'ontology' && !hideSemanticCard"
        class="rounded-lg border px-3 py-2 flex items-center justify-between gap-2 text-[11.5px]"
        :class="ontologySemanticReady ? 'bg-white border-slate-200' : 'bg-amber-50/70 border-amber-200'"
      >
        <span class="flex items-center gap-1.5 font-medium text-slate-700 truncate">
          <span
            class="w-1.5 h-1.5 rounded-full shrink-0"
            :class="ontologySemanticReady ? 'bg-emerald-500' : 'bg-amber-500'"
          ></span>
          {{ ontologySemanticReady ? 'AI 语义路由就绪' : '待补全场景描述与别名' }}
        </span>
        <span class="text-[11px] text-slate-400 tabular shrink-0 whitespace-nowrap">
          {{ (ontologyData?.aliases || []).length }} 个别名
        </span>
      </div>

      <!-- Action Trigger Intents (compact) -->
      <div
        v-if="mode === 'action' && (actionData?.triggerIntents || []).length > 0"
        class="rounded-lg bg-white border border-slate-200 px-3 py-2 flex flex-wrap items-center gap-1.5"
      >
        <span class="text-[11px] text-slate-400 shrink-0">触发词</span>
        <span
          v-for="intent in (actionData?.triggerIntents || []).slice(0, 5)"
          :key="intent"
          class="bz-tag text-[10.5px]"
        >
          {{ intent }}
        </span>
      </div>

      <!-- Mandatory Rules Alert Strip (concise) -->
      <div v-if="boundRules.length > 0" class="glass-rule px-3 py-2 flex flex-wrap items-center gap-1.5">
        <span class="rule-badge">合规红线</span>
        <span v-for="rc in boundRules" :key="rc" class="rule-inline-tag">
          {{ rc }}
        </span>
      </div>

      <!-- SIMULATION MODE: Dual-Plan Comparison Card -->
      <div v-if="mode === 'simulation' && simPlans.length > 0" class="bz-card p-3 space-y-2.5">
        <div class="flex items-center justify-between gap-2">
          <span class="text-[12px] font-semibold text-slate-900 truncate">沙盘比选方案</span>
          <span class="text-[10.5px] font-mono text-slate-400 shrink-0">{{ simCode }}</span>
        </div>

        <div class="grid gap-2" :class="compact ? 'grid-cols-1' : 'grid-cols-1 xl:grid-cols-2'">
          <div
            v-for="(plan, idx) in simPlans"
            :key="plan.planId || idx"
            class="p-2.5 flex flex-col justify-between gap-2 transition cursor-pointer"
            :class="selectedPlanId === (plan.planId || `PLAN_${idx}`) ? 'glass-sim-best' : 'bz-card'"
            @click="selectPlan(plan.planId || `PLAN_${idx}`)"
          >
            <div class="space-y-1.5">
              <div class="flex items-start justify-between gap-1.5">
                <div class="font-semibold text-[12px] text-slate-900 leading-snug">
                  {{ plan.title || `方案 ${idx + 1}` }}
                </div>
                <span
                  class="bz-tag shrink-0"
                  :class="idx === 0 ? 'bz-tag-accent' : ''"
                >
                  {{ idx === 0 ? '推荐' : '备选' }}
                </span>
              </div>

              <div
                v-if="plan.metrics && plan.metrics.length > 0"
                class="grid gap-1.5 text-center"
                :style="{ gridTemplateColumns: `repeat(${Math.min(plan.metrics.length, 3)}, minmax(0, 1fr))` }"
              >
                <div
                  v-for="(mt, mIdx) in plan.metrics"
                  :key="mIdx"
                  class="rounded-md bg-white border border-slate-200/80 py-1 px-1"
                >
                  <div class="text-[10px] text-slate-400 truncate">{{ mt.label }}</div>
                  <div class="text-[11.5px] font-semibold tabular" :class="metricTone(mt.expr, mIdx)">
                    {{ formatMetricVal(mt.expr, mt.unit) }}
                  </div>
                </div>
              </div>
            </div>

            <div class="flex items-center justify-between gap-2 pt-1.5 border-t border-slate-100 text-[10.5px]">
              <span
                class="truncate"
                :class="plan.checkRules && plan.checkRules.length > 0 ? 'text-emerald-700' : 'text-amber-700'"
              >
                {{
                  plan.checkRules && plan.checkRules.length > 0
                    ? `红线：${plan.checkRules.join('、')}`
                    : '备选降级方案'
                }}
              </span>
              <span
                class="font-medium shrink-0 whitespace-nowrap"
                :class="selectedPlanId === (plan.planId || `PLAN_${idx}`) ? 'text-blue-700' : 'text-slate-400'"
              >
                {{ selectedPlanId === (plan.planId || `PLAN_${idx}`) ? '已选定' : '选用' }}
              </span>
            </div>
          </div>
        </div>
      </div>

      <!-- DYNAMIC FORM CARD -->
      <div class="bz-card p-3 space-y-2.5">
        <div class="flex items-start justify-between gap-2 pb-2 border-b border-slate-100">
          <div class="min-w-0">
            <div class="text-[12.5px] font-semibold text-slate-900 truncate">
              {{ formTitle }}
            </div>
            <div class="text-[11px] text-slate-400 mt-0.5 truncate">
              {{ targetSystemLabel }}
            </div>
          </div>
          <span
            v-if="mode === 'ontology'"
            class="bz-tag tabular shrink-0"
            :class="isSelectedRoleHidden ? 'bz-tag-status-warn' : ''"
            :title="
              isSelectedRoleHidden
                ? `角色「${selectedRoleName}」未配置此元本体可见权限`
                : `当前角色「${selectedRoleName}」可见 ${previewFields.length} / ${totalFieldCount} 个字段`
            "
          >
            {{ isSelectedRoleHidden ? '该角色不可见' : `${previewFields.length}/${totalFieldCount} 字段` }}
          </span>
          <span v-else-if="boundRules.length > 0" class="rule-badge shrink-0">{{ boundRules[0] }}</span>
        </div>

        <!-- L3 Process Optimization Pills -->
        <div v-if="processBadges.length > 0" class="flex flex-wrap gap-1.5">
          <span v-for="b in processBadges" :key="b" class="bz-tag bz-tag-status-ok">
            {{ b }}
          </span>
        </div>

        <!-- Hidden for Selected Role Notice -->
        <div
          v-if="mode === 'ontology' && isSelectedRoleHidden"
          class="rounded-lg border border-dashed border-amber-200 bg-amber-50/50 px-3.5 py-5 text-center space-y-1"
        >
          <div class="text-[12px] font-semibold text-amber-800">
            「{{ selectedRoleName }}」暂不可见此元本体
          </div>
          <div class="text-[11px] text-amber-700/80">
            当前元本体已按系统角色配置视图隔离，可在角色视图配置中勾选该角色开启可见
          </div>
        </div>

        <!-- Dynamic Form Fields Grid (Single column in narrow panes to prevent label/tag squeeze) -->
        <div
          v-else-if="previewFields.length > 0"
          class="grid gap-2.5"
          :class="compact ? 'grid-cols-1' : 'grid-cols-1 sm:grid-cols-2'"
        >
          <div v-for="f in previewFields" :key="f.key" class="min-w-0">
            <label class="text-[11px] text-slate-600 flex items-center justify-between gap-2 mb-1">
              <span class="font-medium truncate">
                <span v-if="f.required" class="text-red-500 mr-0.5">*</span>
                {{ f.label }}
              </span>
              <span
                class="text-[10px] font-mono shrink-0 whitespace-nowrap"
                :class="
                  f.tagTone === 'rule'
                    ? 'text-red-600 font-medium'
                    : f.tagTone === 'sim'
                      ? 'text-blue-700 font-medium'
                      : 'text-slate-400'
                "
                :title="f.tagTitle"
              >
                {{ f.tag }}
              </span>
            </label>
            <input
              type="text"
              :value="f.sampleValue"
              readonly
              class="bz-input w-full h-8 px-2.5 text-[12px] bg-slate-50 text-slate-700 truncate"
            />
          </div>
        </div>
        <div
          v-else
          class="rounded-lg border border-dashed border-slate-200 p-4 text-center text-[11.5px] text-slate-400"
        >
          暂无字段定义
        </div>

        <!-- Role Authorized Actions (Ontology mode) -->
        <div
          v-if="mode === 'ontology' && roleAuthorizedActions.length > 0"
          class="flex flex-wrap items-center gap-1.5 pt-1"
        >
          <span class="text-[11px] text-slate-400 shrink-0">授权动作</span>
          <span v-for="act in roleAuthorizedActions" :key="act" class="bz-tag font-mono text-[10px]">
            {{ act }}
          </span>
        </div>

        <!-- Footer -->
        <div class="flex items-center justify-between gap-2 pt-2 border-t border-slate-100">
          <span class="text-[11px] text-slate-400 truncate" :title="sodNotice">
            {{ sodNotice }}
          </span>
          <button
            type="button"
            class="bz-btn-primary h-7 px-3 text-[11.5px] shrink-0"
            @click="triggerDemoSubmit"
          >
            {{ demoSubmitted ? '已校验 · 重置' : '模拟提交' }}
          </button>
        </div>

        <!-- Simulated Receipt -->
        <div
          v-if="demoSubmitted"
          class="glass-success px-3 py-1.5 text-[11.5px] text-emerald-800 flex items-center justify-between gap-2 animate-in"
        >
          <span class="truncate">预览校验通过（四维鉴权 + 审计留痕）</span>
          <span class="font-mono font-semibold shrink-0">OK</span>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, watch } from 'vue'

export interface FieldDef {
  key?: string
  name?: string
  label?: string
  required?: boolean
  type?: string
  searchable?: boolean
  unit?: string
  enumValues?: { value: string; label: string }[]
  defaultValue?: string
}

export interface PreviewSystemRole {
  roleCode: string
  roleName: string
  roleCategory?: string
  sodReadonly?: boolean
}

export interface OntologyPreviewInput {
  typeCode?: string
  typeName?: string
  industryDomain?: string
  adapterMode?: string
  sceneDescription?: string
  aliases?: string[]
  fieldSchema?: FieldDef[]
  roleViewConfig?: Record<string, { visible?: boolean; visibleFields?: string[]; actions?: string[] }>
}

export interface ActionPreviewInput {
  actionCode?: string
  actionName?: string
  targetObjectType?: string
  adapterMode?: string
  sceneDescription?: string
  triggerIntents?: string[]
  formSchema?: { fields?: FieldDef[]; collectionOnly?: boolean; autoFields?: string[] }
  boundRuleCodes?: string[]
  processRuleConfig?: Record<string, unknown>
  sodForbiddenRoles?: string[]
}

export interface SimPlanInput {
  planId?: string
  title?: string
  resourceQuery?: Record<string, unknown>
  metrics?: { label: string; expr: string; unit?: string }[]
  checkRules?: string[]
  bindAction?: string
  prefillMapping?: Record<string, unknown>
}

export interface SimulationPreviewInput {
  simCode?: string
  simName?: string
  industryDomain?: string
  triggerObjectType?: string
  strategyConfig?: {
    simCode?: string
    triggerObject?: string
    plans?: SimPlanInput[]
  }
}

const props = defineProps<{
  mode: 'ontology' | 'action' | 'simulation'
  ontologyData?: OntologyPreviewInput | null
  actionData?: ActionPreviewInput | null
  simulationData?: SimulationPreviewInput | null
  linkedAction?: ActionPreviewInput | null
  systemRoles?: PreviewSystemRole[]
  activeRoleCode?: string
  parseError?: string | null
  compact?: boolean
  frameless?: boolean
  hideSemanticCard?: boolean
}>()

const emit = defineEmits<{
  (e: 'update:activeRoleCode', roleCode: string): void
}>()

const effectiveRoles = computed<PreviewSystemRole[]>(() => {
  const list: PreviewSystemRole[] = []
  const seen = new Set<string>()
  for (const r of props.systemRoles || []) {
    if (r.roleCode && !seen.has(r.roleCode)) {
      seen.add(r.roleCode)
      list.push(r)
    }
  }
  const cfgKeys = Object.keys(props.ontologyData?.roleViewConfig || {})
  for (const code of cfgKeys) {
    if (code && !seen.has(code)) {
      seen.add(code)
      list.push({ roleCode: code, roleName: code })
    }
  }
  return list
})

const selectedRole = ref('')
const selectedPlanId = ref('PLAN_A')
const demoSubmitted = ref(false)

watch(
  () => [props.activeRoleCode, effectiveRoles.value.map((r) => r.roleCode).join(',')],
  () => {
    const roles = effectiveRoles.value
    if (props.activeRoleCode && roles.some((r) => r.roleCode === props.activeRoleCode)) {
      selectedRole.value = props.activeRoleCode
      return
    }
    if (!selectedRole.value || !roles.some((r) => r.roleCode === selectedRole.value)) {
      const configuredFirst = roles.find((r) => isRoleConfiguredVisible(r.roleCode))
      selectedRole.value = configuredFirst?.roleCode || roles[0]?.roleCode || ''
    }
  },
  { immediate: true }
)

function selectPreviewRole(roleCode: string) {
  selectedRole.value = roleCode
  emit('update:activeRoleCode', roleCode)
}

const hasExplicitRoleViewConfig = computed(() => {
  return Object.keys(props.ontologyData?.roleViewConfig || {}).length > 0
})

function isRoleConfiguredVisible(roleCode: string): boolean {
  const cfg = props.ontologyData?.roleViewConfig
  if (!cfg || Object.keys(cfg).length === 0) return true
  const entry = cfg[roleCode]
  if (!entry) return false
  return entry.visible !== false
}

const isSelectedRoleHidden = computed(() => {
  if (props.mode !== 'ontology' || !selectedRole.value) return false
  if (!hasExplicitRoleViewConfig.value) return false
  return !isRoleConfiguredVisible(selectedRole.value)
})

const selectedRoleName = computed(() => {
  const found = effectiveRoles.value.find((r) => r.roleCode === selectedRole.value)
  return found?.roleName || selectedRole.value || '当前角色'
})

const simPlans = computed<SimPlanInput[]>(() => {
  return props.simulationData?.strategyConfig?.plans || []
})

watch(
  () => simPlans.value.map((p) => p.planId).join(','),
  () => {
    if (simPlans.value.length > 0) {
      selectedPlanId.value = simPlans.value[0].planId || 'PLAN_0'
    }
    demoSubmitted.value = false
  },
  { immediate: true }
)

watch(
  () => [props.mode, props.actionData?.actionCode, props.ontologyData?.typeCode, props.simulationData?.simCode],
  () => {
    demoSubmitted.value = false
  }
)

const activeSimPlan = computed<SimPlanInput | null>(() => {
  if (simPlans.value.length === 0) return null
  return (
    simPlans.value.find((p, idx) => (p.planId || `PLAN_${idx}`) === selectedPlanId.value) ||
    simPlans.value[0]
  )
})

const simCode = computed(() => props.simulationData?.simCode || props.simulationData?.strategyConfig?.simCode || 'SIM_CONFIG')

const modeLabel = computed(() => {
  if (props.mode === 'ontology') return '本体投影'
  if (props.mode === 'simulation') return '沙盘推演'
  return '动作表单'
})

const ontologySemanticReady = computed(() => {
  const desc = (props.ontologyData?.sceneDescription || '').trim()
  const aliases = props.ontologyData?.aliases || []
  return desc.length > 0 && aliases.length > 0
})

const simulatedUserPrompt = computed(() => {
  if (props.mode === 'ontology') {
    const aliases = props.ontologyData?.aliases || []
    const name = props.ontologyData?.typeName || props.ontologyData?.typeCode || '业务对象'
    return aliases.length > 0 ? `查询「${aliases[0]}」最新状态` : `查看「${name}」台账`
  }
  if (props.mode === 'simulation') {
    const isWater = (props.simulationData?.industryDomain || '').toUpperCase() === 'WATER'
    return isWater ? '北一泵站水压骤降，对比处置方案并派单' : '车辆早高峰停运，对比方案并准备派单'
  }
  const intents = props.actionData?.triggerIntents || []
  if (intents.length > 0) return `办理「${intents[0]}」`
  const actName = props.actionData?.actionName || props.actionData?.actionCode || '业务表单'
  return `发起「${actName}」`
})

const boundRules = computed<string[]>(() => {
  if (props.mode === 'action') {
    return props.actionData?.boundRuleCodes || []
  }
  if (props.mode === 'simulation') {
    const set = new Set<string>()
    for (const p of simPlans.value) {
      ;(p.checkRules || []).forEach((r) => set.add(r))
    }
    ;(props.linkedAction?.boundRuleCodes || []).forEach((r) => set.add(r))
    return Array.from(set)
  }
  return []
})

const formTitle = computed(() => {
  if (props.mode === 'ontology') {
    return props.ontologyData?.typeName || props.ontologyData?.typeCode || '元本体表单'
  }
  if (props.mode === 'simulation') {
    return props.linkedAction?.actionName || activeSimPlan.value?.bindAction || '沙盘联动派工单'
  }
  return props.actionData?.actionName || props.actionData?.actionCode || '动态业务表单'
})

const targetSystemLabel = computed(() => {
  const mode =
    props.mode === 'ontology'
      ? props.ontologyData?.adapterMode
      : props.mode === 'simulation'
        ? props.linkedAction?.adapterMode || 'HOSTED_LEDGER'
        : props.actionData?.adapterMode
  if (mode === 'HTTP_REST') return '写回目标：外部 REST 接口'
  if (mode === 'MOCK_LEGACY') return '写回目标：外部系统连接器'
  return '写回目标：白泽轻托管库'
})

const processBadges = computed<string[]>(() => {
  const cfg =
    props.mode === 'action'
      ? props.actionData?.processRuleConfig
      : props.mode === 'simulation'
        ? props.linkedAction?.processRuleConfig
        : undefined
  if (!cfg) return []
  const badges: string[] = []
  if (cfg.greenChannelEnabled) badges.push('L3 绿通直通')
  if (cfg.parallelSpareLock) badges.push('L3 并联锁备件')
  if (cfg.abRoleTransfer) badges.push('L3 AB角转办')
  return badges
})

const sodNotice = computed(() => {
  const forbidden =
    props.mode === 'action'
      ? props.actionData?.sodForbiddenRoles
      : props.mode === 'simulation'
        ? props.linkedAction?.sodForbiddenRoles
        : undefined
  if (forbidden && forbidden.length > 0) {
    return `SoD 禁止：${forbidden.join(', ')}`
  }
  return '四维鉴权 · 审计留痕'
})

const roleAuthorizedActions = computed<string[]>(() => {
  if (props.mode !== 'ontology' || isSelectedRoleHidden.value) return []
  const cfg = props.ontologyData?.roleViewConfig?.[selectedRole.value]
  return Array.isArray(cfg?.actions) ? cfg.actions : []
})

const totalFieldCount = computed(() => {
  if (props.mode === 'ontology') {
    return (props.ontologyData?.fieldSchema || []).length
  }
  return previewFields.value.length
})

const previewFields = computed(() => {
  if (props.mode === 'ontology') {
    if (isSelectedRoleHidden.value) return []
    const allFields = props.ontologyData?.fieldSchema || []
    const roleEntry = props.ontologyData?.roleViewConfig?.[selectedRole.value]
    const roleVisible = roleEntry?.visibleFields
    const filtered =
      Array.isArray(roleVisible)
        ? allFields.filter((f) => roleVisible.includes(String(f.key || f.name || '')))
        : allFields

    return filtered.map((f) => {
      const key = String(f.key || f.name || 'field')
      const shortTag = f.type ? `${f.type}${f.unit ? `(${f.unit})` : ''}` : key
      const fullTag = f.type
        ? `${key} · ${f.type}${f.unit ? ` · ${f.unit}` : ''}${f.searchable ? ' · 可检索' : ''}`
        : key
      return {
        key,
        label: f.label || key,
        required: !!f.required,
        tag: shortTag,
        tagTitle: fullTag,
        tagTone: 'default' as const,
        sampleValue: inferSampleValue(key, f.label || key, props.ontologyData?.industryDomain)
      }
    })
  }

  if (props.mode === 'action') {
    const rawFields = props.actionData?.formSchema?.fields || []
    return rawFields.map((f) => {
      const key = String(f.name || f.key || 'field')
      const isRuleField =
        key.toLowerCase().includes('soc') ||
        key.toLowerCase().includes('handover') ||
        key.toLowerCase().includes('pressure')
      const tag = isRuleField && boundRules.value.length > 0 ? boundRules.value[0] : f.required ? '必填' : '选填'
      return {
        key,
        label: f.label || key,
        required: !!f.required,
        tag,
        tagTitle: `${key} · ${tag}`,
        tagTone: isRuleField && boundRules.value.length > 0 ? ('rule' as const) : ('default' as const),
        sampleValue: f.defaultValue || inferSampleValue(key, f.label || key)
      }
    })
  }

  // simulation mode
  const plan = activeSimPlan.value
  const isWater = (props.simulationData?.industryDomain || '').toUpperCase() === 'WATER'
  const baseFields = props.linkedAction?.formSchema?.fields || [
    { name: 'incidentCode', label: '关联异常事件', required: true },
    { name: 'selectedPlan', label: '选定处置方案', required: true },
    { name: 'backupAssetCode', label: isWater ? '备用机组' : '顶班备用车', required: true },
    { name: 'assigneeCode', label: '处置责任人', required: true }
  ]

  const mapped = baseFields.map((f) => {
    const key = String(f.name || f.key || 'field')
    const isPlanField = key.toLowerCase().includes('plan') || key.toLowerCase().includes('backup')
    let val = inferSampleValue(key, f.label || key, props.simulationData?.industryDomain)
    if (plan && key.toLowerCase().includes('plan')) {
      val = plan.title || plan.planId || val
    } else if (plan && key.toLowerCase().includes('backup') && plan.planId === 'PLAN_B') {
      val = isWater ? '降压保供等待维修' : '拉大发车间隔'
    }
    const tag = isPlanField ? `${plan?.planId || '联动'}` : '预填'
    return {
      key,
      label: f.label || key,
      required: !!f.required,
      tag,
      tagTitle: `${key} · ${tag}`,
      tagTone: isPlanField ? ('sim' as const) : ('default' as const),
      sampleValue: val
    }
  })

  if (plan && !mapped.some((m) => m.key.toLowerCase().includes('plan'))) {
    mapped.splice(1, 0, {
      key: '_selectedPlan',
      label: '选定处置方案',
      required: true,
      tag: plan.planId || '联动',
      tagTitle: '沙盘方案联动字段',
      tagTone: 'sim' as const,
      sampleValue: plan.title || plan.planId || '方案 A'
    })
  }
  return mapped
})

function selectPlan(planId: string) {
  selectedPlanId.value = planId
  demoSubmitted.value = false
}

function triggerDemoSubmit() {
  demoSubmitted.value = !demoSubmitted.value
}

function formatMetricVal(expr: string, unit?: string) {
  const clean = String(expr || '0').replace(/#ctx\.\w+\s*\*\s*0/g, '0')
  return `${clean}${unit ? ' ' + unit : ''}`
}

function metricTone(expr: string, idx: number) {
  const s = String(expr || '')
  if (s === '0' || s.includes('* 0')) return 'text-emerald-700'
  if (idx === 1 && Number(s) > 20) return 'text-red-600'
  return 'text-slate-800'
}

function inferSampleValue(key: string, label: string, domain?: string): string {
  const k = (key + ' ' + label).toLowerCase()
  const isWater = (domain || '').toUpperCase() === 'WATER'
  if (k.includes('incident')) return isWater ? 'INC-WATER-2026-003' : 'INC-WEST-2026-001'
  if (k.includes('soc')) return '86%'
  if (k.includes('pressure')) return '0.24 MPa'
  if (k.includes('backup')) return isWater ? 'PUMP-N1-03（达标备泵）' : '粤A·88295（SOC 86%）'
  if (k.includes('asset') || k.includes('plate') || k.includes('pump')) return isWater ? 'PUMP-N1-02' : '粤A·88210'
  if (k.includes('line') || k.includes('zone')) return isWater ? '北区高地供水管网' : 'K12 路早高峰主干线'
  if (k.includes('faultcode')) return isWater ? 'SCADA-PRS-LOW' : 'BMS-HVIL-04'
  if (k.includes('fault') || k.includes('summary')) return isWater ? '2# 离心泵变频器过温' : '雨天高压互锁告警'
  if (k.includes('passenger')) return isWater ? '1200 户' : '42 人'
  if (k.includes('cost')) return isWater ? '340 元' : '120 元'
  if (k.includes('assignee') || k.includes('owner')) return '李师傅（机务维修）'
  if (k.includes('applicant')) return '张调度（城西场站）'
  if (k.includes('leavetype')) return '年休假（余 5 天）'
  if (k.includes('date') || k.includes('range')) return '下周三 至 下周五（3天）'
  if (k.includes('handover')) return '刘副调度（二班替班）'
  if (k.includes('progress')) return 'MSD 触点复检达标'
  if (k.includes('experience')) return '同步沉淀至实战经验卡'
  if (k.includes('note')) return '重点排查后舱插接件'
  return `示例：${label}`
}
</script>

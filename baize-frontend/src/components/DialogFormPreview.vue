<template>
  <div class="bz-surface bg-slate-50/70 flex flex-col overflow-hidden">
    <!-- Simulated Chat Window Header -->
    <div class="px-4 py-2.5 bg-white border-b border-slate-200 flex flex-wrap items-center justify-between gap-2 shrink-0">
      <div class="flex items-center gap-2 min-w-0">
        <span class="w-2 h-2 rounded-full bg-emerald-500 shrink-0"></span>
        <span class="text-[12.5px] font-semibold text-slate-900">白泽对话框 · 实时预览</span>
        <span class="bz-tag text-[10.5px]">{{ modeLabel }}</span>
      </div>

      <!-- Role Perspective Switcher (for Ontology 3-layer projection preview) -->
      <div v-if="mode === 'ontology'" class="bz-segmented text-[10.5px]">
        <button
          v-for="r in previewRoles"
          :key="r.code"
          type="button"
          class="bz-seg-btn px-2 py-0.5"
          :class="{ active: selectedRole === r.code }"
          @click="selectedRole = r.code"
        >
          {{ r.label }}
        </button>
      </div>
      <span v-else class="text-[11px] text-slate-400">随编排实时渲染</span>
    </div>

    <!-- JSON Syntax Warning Banner (non-blocking) -->
    <div v-if="parseError" class="mx-4 mt-3 rounded-lg bg-amber-50 border border-amber-200 px-3 py-2 text-[11.5px] text-amber-800">
      JSON 正在编辑中（暂未闭合）：{{ parseError }}
    </div>

    <!-- Simulated Dialog Stream -->
    <div class="p-4 space-y-3 overflow-y-auto flex-1">
      <!-- Simulated User Trigger Bubble -->
      <div class="flex justify-end">
        <div class="max-w-[85%] rounded-lg rounded-tr-sm bg-blue-700 text-white px-3.5 py-2 text-[12px]">
          {{ simulatedUserPrompt }}
        </div>
      </div>

      <!-- Assistant Bubble Intro -->
      <div class="bz-card p-3 text-[12px] text-slate-700 space-y-2">
        <div class="leading-relaxed" v-html="simulatedAssistantIntro"></div>

        <!-- Ontology AI Semantic Routing Preview Strip -->
        <div
          v-if="mode === 'ontology'"
          class="rounded-lg border px-2.5 py-2 space-y-1.5"
          :class="
            ontologySemanticReady
              ? 'bg-slate-50 border-slate-200'
              : 'bg-amber-50/70 border-amber-200'
          "
        >
          <div class="flex items-center justify-between gap-2">
            <span class="text-[11px] font-semibold text-slate-700 flex items-center gap-1.5">
              <span
                class="w-1.5 h-1.5 rounded-full"
                :class="ontologySemanticReady ? 'bg-emerald-500' : 'bg-amber-500'"
              ></span>
              AI 语义路由元数据
            </span>
            <span class="text-[10.5px] font-medium" :class="ontologySemanticReady ? 'text-emerald-700' : 'text-amber-700'">
              {{ ontologySemanticReady ? '可被自然语言识别' : '待补全场景描述或口语别名' }}
            </span>
          </div>
          <p v-if="ontologyData?.sceneDescription" class="text-[11px] text-slate-600 leading-relaxed">
            {{ ontologyData.sceneDescription }}
          </p>
          <div v-if="(ontologyData?.aliases || []).length > 0" class="flex flex-wrap gap-1">
            <span
              v-for="alias in ontologyData?.aliases || []"
              :key="alias"
              class="bz-tag text-[10px]"
            >
              {{ alias }}
            </span>
          </div>
        </div>

        <!-- Action Trigger Intents Preview Strip -->
        <div
          v-if="mode === 'action' && (actionData?.triggerIntents || []).length > 0"
          class="rounded-lg bg-slate-50 border border-slate-200 px-2.5 py-2 space-y-1"
        >
          <div class="text-[11px] font-semibold text-slate-700">自然语言触发意图短语</div>
          <div class="flex flex-wrap gap-1">
            <span
              v-for="intent in actionData?.triggerIntents || []"
              :key="intent"
              class="bz-tag text-[10px]"
            >
              {{ intent }}
            </span>
          </div>
        </div>

        <!-- Mandatory Rules Alert Strip (when bound rules exist) -->
        <div v-if="boundRules.length > 0" class="glass-rule p-2.5 space-y-1">
          <div class="flex flex-wrap items-center gap-1.5">
            <span class="rule-badge">合规红线 RULES</span>
            <span
              v-for="rc in boundRules"
              :key="rc"
              class="rule-inline-tag"
            >
              {{ rc }}
            </span>
          </div>
          <div class="text-[11px] text-orange-900/85">
            提交下方表单时，Java SpEL 沙箱将按绑定规章实时执行刚性红线校验。
          </div>
        </div>
      </div>

      <!-- SIMULATION MODE: Dual-Plan Comparison Card -->
      <div v-if="mode === 'simulation' && simPlans.length > 0" class="glass-card p-3 space-y-2.5 bg-white/90">
        <div class="flex flex-wrap items-center justify-between gap-2">
          <div class="flex items-center gap-1.5">
            <span class="text-[10.5px] font-semibold px-2 py-0.5 rounded-full bg-blue-50 text-blue-700 border border-blue-200/80">
              配置化沙盘推演 · 决策前量化比选
            </span>
            <span class="text-[10.5px] font-mono text-slate-400">{{ simCode }}</span>
          </div>
          <span class="text-[10.5px] text-slate-400">点选方案可实时联动下方预填表单</span>
        </div>

        <div class="grid grid-cols-1 xl:grid-cols-2 gap-2.5">
          <div
            v-for="(plan, idx) in simPlans"
            :key="plan.planId || idx"
            class="p-3 flex flex-col justify-between gap-2 transition cursor-pointer"
            :class="selectedPlanId === (plan.planId || `PLAN_${idx}`) ? 'glass-sim-best' : 'glass-card bg-white/80'"
            @click="selectPlan(plan.planId || `PLAN_${idx}`)"
          >
            <div class="space-y-1.5">
              <div class="flex items-start justify-between gap-1.5">
                <div class="font-semibold text-[12px] text-slate-900 leading-snug">
                  {{ plan.title || `处置方案 ${idx + 1}` }}
                </div>
                <span
                  class="text-[10px] font-semibold px-2 py-0.5 rounded-full shrink-0"
                  :class="idx === 0 ? 'bg-blue-600 text-white' : 'bg-slate-100 text-slate-500'"
                >
                  {{ idx === 0 ? '推荐' : '备选' }}
                </span>
              </div>

              <div v-if="plan.resourceQuery" class="text-[10.5px] text-slate-600 bg-white/85 rounded-[8px] px-2 py-1 border border-slate-200/60 font-mono truncate">
                资源查询：{{ plan.resourceQuery.objectType || 'Asset' }} · {{ plan.resourceQuery.filter || 'ABAC 同场站过滤' }}
              </div>

              <div v-if="plan.metrics && plan.metrics.length > 0" class="grid gap-1.5 text-center" :style="{ gridTemplateColumns: `repeat(${Math.min(plan.metrics.length, 3)}, minmax(0, 1fr))` }">
                <div
                  v-for="(mt, mIdx) in plan.metrics"
                  :key="mIdx"
                  class="rounded-[8px] bg-white/95 border border-slate-100 py-1 px-1"
                >
                  <div class="text-[10px] text-slate-400 truncate">{{ mt.label }}</div>
                  <div class="text-[12px] font-bold tabular" :class="metricTone(mt.expr, mIdx)">
                    {{ formatMetricVal(mt.expr, mt.unit) }}
                  </div>
                </div>
              </div>

              <div
                class="text-[10.5px] font-medium px-2 py-1 rounded-[8px]"
                :class="
                  plan.checkRules && plan.checkRules.length > 0
                    ? 'bg-emerald-50 text-emerald-800 border border-emerald-200/70'
                    : 'bg-amber-50 text-amber-800 border border-amber-200/80'
                "
              >
                {{
                  plan.checkRules && plan.checkRules.length > 0
                    ? `已绑定红线校验：${plan.checkRules.join('、')}`
                    : '备选降级方案（需同步运营备案）'
                }}
              </div>
            </div>

            <div class="flex justify-end pt-1 border-t border-slate-100">
              <span
                class="px-2.5 py-0.5 rounded-full text-[10.5px] font-medium"
                :class="
                  selectedPlanId === (plan.planId || `PLAN_${idx}`)
                    ? 'bg-blue-600 text-white'
                    : 'bg-white text-slate-600 border border-slate-200'
                "
              >
                {{ selectedPlanId === (plan.planId || `PLAN_${idx}`) ? '✓ 已选定此方案' : '点击切换方案' }}
              </span>
            </div>
          </div>
        </div>
      </div>

      <!-- DYNAMIC FORM CARD (shown in ALL 3 modes: ontology / action / simulation) -->
      <div class="bz-card p-3.5 space-y-3">
        <div class="flex flex-wrap items-center justify-between gap-2 pb-2.5 border-b border-slate-100">
          <div>
            <div class="text-[13px] font-semibold text-slate-900 flex items-center gap-1.5 flex-wrap">
              <span>{{ formTitle }}</span>
              <span v-if="mode === 'simulation'" class="bz-tag bz-tag-accent">沙盘联动</span>
            </div>
            <div class="text-[11px] text-slate-500 mt-0.5">
              目标写回：{{ targetSystemLabel }}
              <span v-if="mode === 'ontology'" class="ml-1.5 text-slate-700 font-medium tabular">
                · 当前角色可见 {{ previewFields.length }}/{{ totalFieldCount }} 字段
              </span>
            </div>
          </div>
          <span v-if="boundRules.length > 0" class="rule-badge">{{ boundRules[0] }}</span>
        </div>

        <!-- L3 Process Optimization Pills (when configured on Action) -->
        <div v-if="processBadges.length > 0" class="flex flex-wrap gap-1.5">
          <span
            v-for="b in processBadges"
            :key="b"
            class="bz-tag bz-tag-status-ok"
          >
            {{ b }}
          </span>
        </div>

        <!-- Dynamic Form Fields Grid -->
        <div v-if="previewFields.length > 0" class="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
          <div v-for="f in previewFields" :key="f.key">
            <label class="text-[11px] text-slate-600 flex items-center justify-between gap-1 mb-1">
              <span class="font-medium truncate">
                <span v-if="f.required" class="text-red-500 mr-0.5">*</span>
                {{ f.label }}
              </span>
              <span
                class="text-[10px] px-1.5 py-0.2 rounded shrink-0"
                :class="f.tagTone === 'rule' ? 'bg-red-50 text-red-700 font-medium' : f.tagTone === 'sim' ? 'bg-blue-50 text-blue-700 font-medium' : 'bg-slate-100 text-slate-500'"
              >
                {{ f.tag }}
              </span>
            </label>
            <input
              type="text"
              :value="f.sampleValue"
              readonly
              class="bz-input w-full px-2.5 py-1.5 text-[12px] bg-slate-50 text-slate-700"
            />
          </div>
        </div>
        <div v-else class="rounded-lg border border-dashed border-slate-200 p-4 text-center text-[11.5px] text-slate-400">
          暂无字段定义，配置 <code>fieldSchema</code> 或 <code>formSchema.fields</code> 后将实时生成表单预览。
        </div>

        <!-- Role Authorized Actions (Ontology mode) -->
        <div v-if="mode === 'ontology' && roleAuthorizedActions.length > 0" class="flex flex-wrap items-center gap-1.5 pt-1">
          <span class="text-[11px] text-slate-400">角色授权 Action：</span>
          <span
            v-for="act in roleAuthorizedActions"
            :key="act"
            class="bz-tag font-mono text-[10.5px]"
          >
            {{ act }}
          </span>
        </div>

        <!-- Footer: Security Notice + Simulated Action Button -->
        <div class="flex flex-wrap items-center justify-between gap-2 pt-2.5 border-t border-slate-100">
          <span class="text-[11px] text-slate-400">
            {{ sodNotice }}
          </span>
          <button
            type="button"
            class="bz-btn-primary h-7 px-3 text-[11.5px]"
            @click="triggerDemoSubmit"
          >
            {{ demoSubmitted ? '✓ 模拟校验通过（重置）' : '确认并写回（模拟预览）' }}
          </button>
        </div>

        <!-- Simulated Receipt Banner -->
        <div v-if="demoSubmitted" class="glass-success px-3 py-2 text-[11.5px] text-emerald-800 flex items-center justify-between gap-2 animate-in">
          <span>✓ 预览交互正常：真实工作台将执行四维二次鉴权 + SpEL 校验后落盘并写入审计账本。</span>
          <span class="font-mono font-semibold shrink-0">PREVIEW-OK</span>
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

export interface OntologyPreviewInput {
  typeCode?: string
  typeName?: string
  industryDomain?: string
  adapterMode?: string
  sceneDescription?: string
  aliases?: string[]
  fieldSchema?: FieldDef[]
  roleViewConfig?: Record<string, { visibleFields?: string[]; actions?: string[] }>
}

export interface ActionPreviewInput {
  actionCode?: string
  actionName?: string
  targetObjectType?: string
  adapterMode?: string
  sceneDescription?: string
  triggerIntents?: string[]
  formSchema?: { fields?: FieldDef[] }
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
  parseError?: string | null
}>()

const previewRoles = [
  { code: 'DEPOT_DISPATCHER', label: '调度员' },
  { code: 'FIELD_MECHANIC', label: '维修员' },
  { code: 'GROUP_SUPERVISOR', label: '集团监管' },
  { code: 'CONFIG_ADMIN', label: '管理员' }
]

const selectedRole = ref('DEPOT_DISPATCHER')
const selectedPlanId = ref('PLAN_A')
const demoSubmitted = ref(false)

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
  if (props.mode === 'ontology') return '元本体投影预览'
  if (props.mode === 'simulation') return '沙盘 + 联动表单预览'
  return '动态表单 Schema 预览'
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
    if (aliases.length > 0) {
      return `帮我查一下「${aliases[0]}」（${name}）相关的最新记录与处置状态`
    }
    return `帮我查看并办理「${name}」相关工单台账`
  }
  if (props.mode === 'simulation') {
    const isWater = (props.simulationData?.industryDomain || '').toUpperCase() === 'WATER'
    return isWater
      ? '北一泵站出口压力骤降告警，给我双方案对比并准备抢修派单'
      : '早高峰车辆突发告警停运，给我两套处置方案量化对比并准备派单'
  }
  const intents = props.actionData?.triggerIntents || []
  if (intents.length > 0) {
    return `请帮我「${intents[0]}」，并自动核对规章预填表单`
  }
  const actName = props.actionData?.actionName || props.actionData?.actionCode || '业务表单'
  return `请帮我发起「${actName}」并预填相关字段`
})

const simulatedAssistantIntro = computed(() => {
  if (props.mode === 'ontology') {
    const roleObj = previewRoles.find((r) => r.code === selectedRole.value)
    return `已按 <strong>${roleObj?.label || '当前角色'}</strong> 权限完成「<strong>${props.ontologyData?.typeName || props.ontologyData?.typeCode || '元本体'}</strong>」三层动态视图投影，对话框将加载如下表单：`
  }
  if (props.mode === 'simulation') {
    return `已触发零代码沙盘 <strong>${props.simulationData?.simName || simCode.value}</strong>，完成资源检索、SpEL 指标测算与规章红线校验，选定方案自动同步下方表单：`
  }
  return `已根据元数据契约 <code>${props.actionData?.actionCode || 'ACTION'}</code> 为您实时渲染动态表单并完成字段智能预填：`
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
    return `${props.ontologyData?.typeName || props.ontologyData?.typeCode || '元本体'} · 对话办理表单`
  }
  if (props.mode === 'simulation') {
    return props.linkedAction?.actionName || activeSimPlan.value?.bindAction || '沙盘联动处置派工单'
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
  if (mode === 'HTTP_REST') return '正式 ERP / 外部 REST API 适配器'
  if (mode === 'MOCK_LEGACY') return '外部业务系统连接器（OA / SCADA）'
  return '白泽内置轻托管本体库（PostgreSQL JSONB）'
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
  if (cfg.greenChannelEnabled) badges.push('L3 合规绿通直通（0秒审批）')
  if (cfg.parallelSpareLock) badges.push('L3 串联改并联（派单同步预锁备件）')
  if (cfg.abRoleTransfer) badges.push('L3 AB 角超时自动转办')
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
    return `二次鉴权 + SoD 校验（禁止：${forbidden.join(', ')}）`
  }
  return '提交时触发后端四维二次鉴权与审计存证'
})

const roleAuthorizedActions = computed<string[]>(() => {
  if (props.mode !== 'ontology') return []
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
    const allFields = props.ontologyData?.fieldSchema || []
    const roleVisible = props.ontologyData?.roleViewConfig?.[selectedRole.value]?.visibleFields
    const filtered =
      Array.isArray(roleVisible) && roleVisible.length > 0
        ? allFields.filter((f) => roleVisible.includes(String(f.key || f.name || '')))
        : allFields

    return filtered.map((f) => {
      const key = String(f.key || f.name || 'field')
      const typeTag = f.type
        ? `${f.type}${f.unit ? ` · ${f.unit}` : ''}${f.searchable ? ' · 可查' : ''}`
        : Array.isArray(roleVisible) && roleVisible.length > 0
          ? '三层投影可见'
          : '本体字段'
      return {
        key,
        label: f.label || key,
        required: !!f.required,
        tag: typeTag,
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
      return {
        key,
        label: f.label || key,
        required: !!f.required,
        tag: isRuleField && boundRules.value.length > 0 ? boundRules.value[0] : f.required ? '智能预填' : '选填',
        tagTone: isRuleField && boundRules.value.length > 0 ? ('rule' as const) : ('default' as const),
        sampleValue: f.defaultValue || inferSampleValue(key, f.label || key)
      }
    })
  }

  // simulation mode: show linked action fields + dynamic plan linkage
  const plan = activeSimPlan.value
  const isWater = (props.simulationData?.industryDomain || '').toUpperCase() === 'WATER'
  const baseFields = props.linkedAction?.formSchema?.fields || [
    { name: 'incidentCode', label: '关联异常事件', required: true },
    { name: 'selectedPlan', label: '沙盘选定处置方案', required: true },
    { name: 'backupAssetCode', label: isWater ? '切换备用机组' : '顶班备用资源', required: true },
    { name: 'assigneeCode', label: '指派处置责任人', required: true }
  ]

  const mapped = baseFields.map((f) => {
    const key = String(f.name || f.key || 'field')
    const isPlanField = key.toLowerCase().includes('plan') || key.toLowerCase().includes('backup')
    let val = inferSampleValue(key, f.label || key, props.simulationData?.industryDomain)
    if (plan && key.toLowerCase().includes('plan')) {
      val = plan.title || plan.planId || val
    } else if (plan && key.toLowerCase().includes('backup') && plan.planId === 'PLAN_B') {
      val = isWater ? '暂不切备泵（降压保供等待维修）' : '不占用备用车（拉大发车间隔）'
    }
    return {
      key,
      label: f.label || key,
      required: !!f.required,
      tag: isPlanField ? `沙盘联动 ${plan?.planId || ''}` : '智能预填',
      tagTone: isPlanField ? ('sim' as const) : ('default' as const),
      sampleValue: val
    }
  })

  // Ensure plan selection field is always visible in simulation form preview
  if (plan && !mapped.some((m) => m.key.toLowerCase().includes('plan'))) {
    mapped.splice(1, 0, {
      key: '_selectedPlan',
      label: '沙盘选定处置方案',
      required: true,
      tag: `沙盘联动 ${plan.planId || ''}`,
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
  if (k.includes('pressure')) return '0.24 MPa（触发低压红线）'
  if (k.includes('backup')) return isWater ? 'PUMP-N1-03（3#达标备用泵）' : '粤A·88295（SOC 86% 达标）'
  if (k.includes('asset') || k.includes('plate') || k.includes('pump')) return isWater ? 'PUMP-N1-02' : '粤A·88210'
  if (k.includes('line') || k.includes('zone')) return isWater ? '北区高地供水管网' : 'K12 路早高峰主干线'
  if (k.includes('faultcode')) return isWater ? 'SCADA-PRS-LOW' : 'BMS-HVIL-04'
  if (k.includes('fault') || k.includes('summary')) return isWater ? '2# 离心泵变频器过温降频' : '雨天高压互锁告警停运'
  if (k.includes('passenger')) return isWater ? '1200 户' : '42 人'
  if (k.includes('cost')) return isWater ? '340 元' : '120 元'
  if (k.includes('assignee') || k.includes('owner')) return '李师傅（机务资深维修工）'
  if (k.includes('applicant')) return '张调度（城西场站）'
  if (k.includes('leavetype')) return '年休假（剩余 5 天）'
  if (k.includes('date') || k.includes('range')) return '下周三 至 下周五（3天）'
  if (k.includes('handover')) return '刘副调度（城西二班替班）'
  if (k.includes('progress')) return '已完成 MSD 触点吹干复检，绝缘阻值达标'
  if (k.includes('experience')) return '勾选：同步沉淀至老师傅实战经验卡'
  if (k.includes('note')) return '已核实非电池包进水，重点排查后舱插接件'
  return `示例：${label}`
}
</script>

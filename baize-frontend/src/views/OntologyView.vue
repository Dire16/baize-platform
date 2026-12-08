<template>
  <div class="flex flex-col gap-3 flex-1 min-h-0">
    <!-- Header with Segmented Tabs -->
    <div class="glass-panel px-4 py-3 flex flex-wrap items-center justify-between gap-3 shrink-0">
      <div>
        <h2 class="text-[16px] font-semibold text-slate-900">本体与能力编排台</h2>
        <p class="text-[12px] text-slate-500">
          全系统基石：真实管理双模适配器、白泽图元本体、动态表单 Schema 与沙盘配置，所见即所得实时预览对话框表单
        </p>
      </div>
      <div class="glass-segmented flex items-center text-[12.5px]">
        <button type="button" class="seg-btn px-3 py-1.5" :class="tab === 'connectors' ? 'active' : 'text-slate-600'" @click="tab = 'connectors'">
          多源连接器
        </button>
        <button type="button" class="seg-btn px-3 py-1.5" :class="tab === 'ontology' ? 'active' : 'text-slate-600'" @click="tab = 'ontology'">
          白泽图元本体 ({{ dbTypes.length }})
        </button>
        <button type="button" class="seg-btn px-3 py-1.5" :class="tab === 'schema' ? 'active' : 'text-slate-600'" @click="tab = 'schema'">
          Schema 与沙盘配置
        </button>
      </div>
    </div>

    <!-- Tab 1: Dual-Mode Connectors + Native Hosted Banner -->
    <div v-if="tab === 'connectors'" class="space-y-3 overflow-y-auto pb-2 flex-1">
      <div class="glass-sim-best p-4 flex flex-wrap items-center justify-between gap-3">
        <div class="space-y-1 max-w-2xl">
          <div class="flex items-center gap-2 flex-wrap">
            <span class="text-[11px] font-bold px-2.5 py-0.5 rounded-full bg-blue-600 text-white">
              🏠 双模本体底座
            </span>
            <span class="text-[11.5px] font-semibold" :class="erpSwitched ? 'text-emerald-700' : 'text-blue-700'">
              {{
                erpSwitched
                  ? '当前 Incident 适配器：HTTP_REST 集团正式 ERP 适配器（已持久化）'
                  : '当前 Incident 适配器：HOSTED_LEDGER 白泽内置轻托管（PostgreSQL JSONB）'
              }}
            </span>
            <span class="text-[11px] px-2 py-0.5 rounded-full bg-white/80 text-slate-600 border border-slate-200">
              轻托管实例 {{ hostedCount }} 条 · 外部连接实例 {{ externalCount }} 条
            </span>
          </div>
          <div class="text-[12.5px] text-slate-700">
            针对无 ERP 基层场站采用内置轻托管，未来单位上线正式 ERP 时点击右侧按钮即可<strong>真实切换底层适配器并写审计账本</strong>，所有 Rules、权限与老师傅经验 100% 零损耗继承。
          </div>
        </div>
        <button
          type="button"
          class="apple-btn-primary px-4 py-2 text-[12px] font-medium shrink-0 disabled:opacity-50"
          :disabled="switchingAdapter"
          @click="toggleErpAdapter"
        >
          {{ switchingAdapter ? '切换持久化中...' : erpSwitched ? '切回「内置轻托管」模式' : '一键切换正式 ERP 适配器' }}
        </button>
      </div>

      <div class="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-3">
        <div v-for="c in connectors" :key="c.connectorCode" class="glass-card glass-card-hover p-4 space-y-2.5 flex flex-col justify-between">
          <div class="space-y-2">
            <div class="flex items-center justify-between gap-2">
              <span class="font-semibold text-[14px] text-slate-900">{{ c.name }}</span>
              <span class="text-[11px] px-2 py-0.5 rounded-full bg-emerald-50 text-emerald-700 border border-emerald-200 font-medium shrink-0">
                {{ probeMap[c.connectorCode] ? `在线 · ${probeMap[c.connectorCode].latencyMs}ms` : '已挂载' }}
              </span>
            </div>
            <div class="text-[12px] text-slate-600 space-y-1">
              <div>接入协议：<strong class="text-slate-800">{{ c.proto }}</strong></div>
              <div>通道能力：{{ c.mode }}</div>
              <div>安全隔离：{{ c.masking }}</div>
              <div>
                绑定模式：<code class="text-[11px] px-1.5 py-0.5 rounded bg-slate-100 text-blue-700">{{ c.adapterMode }}</code>
              </div>
            </div>
          </div>
          <div class="pt-2 border-t border-slate-100 flex items-center justify-between">
            <span class="text-[11px] font-mono text-slate-400">{{ c.connectorCode }}</span>
            <button
              type="button"
              class="glass-pill px-3 py-1 text-[11.5px] font-medium text-blue-700 hover:bg-blue-50"
              @click="probeConnector(c.connectorCode)"
            >
              🔍 连通性探针
            </button>
          </div>
        </div>
      </div>
    </div>

    <!-- Tab 2: Meta-Ontology CRUD + Side-by-Side Live Dialog Form Preview -->
    <div v-else-if="tab === 'ontology'" class="grid grid-cols-1 xl:grid-cols-12 gap-3 flex-1 min-h-0 overflow-hidden">
      <!-- Left: Meta-Ontology List -->
      <div class="xl:col-span-7 glass-panel p-4 flex flex-col gap-3 min-h-0">
        <div class="flex flex-wrap items-center justify-between gap-2 shrink-0">
          <div>
            <div class="text-[14px] font-semibold text-slate-900">
              白泽图元本体（PostgreSQL 实存 {{ dbTypes.length }} 类）
            </div>
            <div class="text-[11.5px] text-slate-500">点击任意行，右侧即时预览该元本体在工作台对话框中加载的表单效果</div>
          </div>
          <div class="flex flex-wrap items-center gap-1.5">
            <button type="button" class="apple-btn-primary px-3 py-1.5 text-[11.5px] font-medium" @click="openCreateTypeModal">
              + 新建元本体
            </button>
            <button type="button" class="glass-pill px-3 py-1.5 text-[11.5px] font-medium text-blue-700 hover:bg-blue-50" @click="exportTemplatePack">
              📦 导出模板包
            </button>
            <label class="glass-pill px-3 py-1.5 text-[11.5px] font-medium text-emerald-700 hover:bg-emerald-50 cursor-pointer">
              📥 导入
              <input type="file" accept=".json" class="hidden" @change="handleImportTemplate" />
            </label>
          </div>
        </div>

        <div class="glass-card overflow-auto flex-1">
          <table class="w-full text-left border-collapse text-[12px]">
            <thead class="sticky top-0 bg-slate-50/95 backdrop-blur-sm z-10">
              <tr class="border-b border-slate-200/70 text-slate-500">
                <th class="py-2.5 px-3">元对象</th>
                <th class="py-2.5 px-3">双模适配器</th>
                <th class="py-2.5 px-3">实例</th>
                <th class="py-2.5 px-3">字段 Schema</th>
                <th class="py-2.5 px-3 text-right">操作</th>
              </tr>
            </thead>
            <tbody class="divide-y divide-slate-100">
              <tr
                v-for="t in dbTypes"
                :key="t.typeCode"
                class="cursor-pointer transition"
                :class="previewTypeCode === t.typeCode ? 'bg-blue-50/65' : 'hover:bg-white/60'"
                @click="previewTypeCode = t.typeCode"
              >
                <td class="py-2.5 px-3">
                  <div class="font-mono font-semibold text-blue-700">{{ t.typeCode }}</div>
                  <div class="text-slate-800 font-medium">{{ t.typeName }}</div>
                  <div class="text-[10.5px] text-slate-400">{{ t.industryDomain }}</div>
                </td>
                <td class="py-2.5 px-3 whitespace-nowrap">
                  <span
                    class="text-[10.5px] px-2 py-0.5 rounded-full font-semibold"
                    :class="t.adapterMode === 'HOSTED_LEDGER' ? 'bg-blue-50 text-blue-700' : 'bg-emerald-50 text-emerald-700'"
                  >
                    {{ t.adapterMode }}
                  </span>
                </td>
                <td class="py-2.5 px-3 font-semibold tabular text-slate-800">{{ t.instanceCount ?? 0 }}</td>
                <td class="py-2.5 px-3">
                  <div class="flex flex-wrap gap-1 max-w-[190px]">
                    <span
                      v-for="f in (t.fieldSchema || []).slice(0, 3)"
                      :key="f.key"
                      class="text-[10px] px-1.5 py-0.5 rounded bg-slate-100 text-slate-600 font-mono"
                    >
                      {{ f.key }}
                    </span>
                    <span v-if="(t.fieldSchema || []).length > 3" class="text-[10px] text-slate-400">
                      +{{ t.fieldSchema.length - 3 }}
                    </span>
                  </div>
                </td>
                <td class="py-2.5 px-3 text-right whitespace-nowrap">
                  <button
                    type="button"
                    class="glass-pill px-2.5 py-1 text-[11px] font-medium text-blue-700 hover:bg-blue-50"
                    @click.stop="openEditTypeModal(t)"
                  >
                    编辑
                  </button>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>

      <!-- Right: Live Dialog Form Simulation Preview for Selected Meta-Ontology -->
      <div class="xl:col-span-5 flex flex-col min-h-0">
        <DialogFormPreview
          class="flex-1 min-h-0"
          mode="ontology"
          :ontology-data="selectedPreviewType"
        />
      </div>
    </div>

    <!-- Tab 3: Live Action Schema & Simulation Strategy Studio (JSON + Live Dialog Preview) -->
    <div v-else class="grid grid-cols-1 lg:grid-cols-12 gap-3 flex-1 min-h-0 overflow-hidden">
      <!-- Left: Selector List -->
      <div class="lg:col-span-3 glass-panel p-3 flex flex-col gap-3 overflow-y-auto">
        <div>
          <div class="text-[11.5px] font-semibold text-slate-500 px-1 mb-1.5">Action 动态表单契约（{{ actionSchemas.length }}）</div>
          <div class="space-y-1.5">
            <div
              v-for="a in actionSchemas"
              :key="a.actionCode"
              class="glass-card glass-card-hover p-2.5 cursor-pointer"
              :class="selectedKind === 'action' && selectedCode === a.actionCode ? 'ring-2 ring-blue-500/40 bg-white' : ''"
              @click="selectSchema('action', a.actionCode)"
            >
              <div class="font-semibold text-[12px] text-slate-900">{{ a.actionName }}</div>
              <div class="text-[10.5px] font-mono text-blue-700 mt-0.5 truncate">{{ a.actionCode }}</div>
              <div class="text-[10.5px] text-slate-500 mt-0.5">
                对象：{{ a.targetObjectType }} · 规章：{{ (a.boundRuleCodes || []).join(', ') || '无' }}
              </div>
            </div>
          </div>
        </div>

        <div>
          <div class="text-[11.5px] font-semibold text-slate-500 px-1 mb-1.5">零代码双方案沙盘策略（{{ simStrategies.length }}）</div>
          <div class="space-y-1.5">
            <div
              v-for="s in simStrategies"
              :key="s.simCode"
              class="glass-card glass-card-hover p-2.5 cursor-pointer"
              :class="selectedKind === 'sim' && selectedCode === s.simCode ? 'ring-2 ring-blue-500/40 bg-white' : ''"
              @click="selectSchema('sim', s.simCode)"
            >
              <div class="font-semibold text-[12px] text-slate-900">{{ s.simName }}</div>
              <div class="text-[10.5px] font-mono text-indigo-700 mt-0.5">{{ s.simCode }} · v{{ s.version }}</div>
              <div class="text-[10.5px] text-slate-500 mt-0.5">行业域：{{ s.industryDomain }} · 触发：{{ s.triggerObjectType }}</div>
            </div>
          </div>
        </div>
      </div>

      <!-- Right: Split JSON Editor + Live Dialog Form/Simulation Preview -->
      <div class="lg:col-span-9 glass-panel p-3.5 flex flex-col gap-3 min-h-0">
        <div class="flex flex-wrap items-center justify-between gap-2 shrink-0">
          <div>
            <div class="font-semibold text-[13.5px] text-slate-900">
              {{ selectedKind === 'action' ? 'Action 动态表单编排' : '零代码沙盘策略编排' }}：
              <code class="text-blue-700">{{ selectedCode || '-' }}</code>
            </div>
            <div class="text-[11px] text-slate-500">左侧修改 JSON，右侧实时预览工作台对话框里的沙盘与动态表单形态</div>
          </div>
          <div class="flex items-center gap-2">
            <div class="glass-segmented flex items-center text-[11px]">
              <button type="button" class="seg-btn px-2.5 py-1" :class="studioLayout === 'split' ? 'active' : 'text-slate-600'" @click="studioLayout = 'split'">
                分屏预览
              </button>
              <button type="button" class="seg-btn px-2.5 py-1" :class="studioLayout === 'json' ? 'active' : 'text-slate-600'" @click="studioLayout = 'json'">
                仅 JSON
              </button>
              <button type="button" class="seg-btn px-2.5 py-1" :class="studioLayout === 'preview' ? 'active' : 'text-slate-600'" @click="studioLayout = 'preview'">
                仅对话预览
              </button>
            </div>
            <button
              type="button"
              class="apple-btn-primary px-4 py-1.5 text-[12px] font-semibold disabled:opacity-50"
              :disabled="savingSchema || !selectedCode"
              @click="saveCurrentJson"
            >
              {{ savingSchema ? '保存中...' : '保存并生效' }}
            </button>
          </div>
        </div>

        <div
          class="grid gap-3 flex-1 min-h-0"
          :class="studioLayout === 'split' ? 'grid-cols-1 xl:grid-cols-2' : 'grid-cols-1'"
        >
          <!-- JSON Editor -->
          <textarea
            v-if="studioLayout !== 'preview'"
            v-model="editorJson"
            spellcheck="false"
            class="w-full h-full min-h-[260px] rounded-[14px] bg-slate-900 text-sky-100 p-3.5 text-[11.5px] font-mono leading-relaxed focus:outline-none focus:ring-2 focus:ring-blue-500 resize-none"
          />

          <!-- Live Dialog Form & Simulation Preview -->
          <DialogFormPreview
            v-if="studioLayout !== 'json'"
            class="h-full min-h-[260px]"
            :mode="selectedKind === 'action' ? 'action' : 'simulation'"
            :action-data="selectedKind === 'action' ? liveParsedAction : null"
            :simulation-data="selectedKind === 'sim' ? liveParsedSim : null"
            :linked-action="selectedKind === 'sim' ? linkedActionForSim : null"
            :parse-error="liveJsonError"
          />
        </div>
      </div>
    </div>

    <!-- Modal: Create / Edit ObjectType with Real-Time Side-by-Side Form Preview -->
    <div
      v-if="typeModalOpen"
      class="fixed inset-0 z-50 flex items-center justify-center modal-scrim p-4"
      @click.self="typeModalOpen = false"
    >
      <div class="w-full max-w-6xl glass-modal p-5 space-y-4 max-h-[92vh] flex flex-col animate-in">
        <div class="flex items-center justify-between border-b border-slate-100 pb-3 shrink-0">
          <div>
            <h3 class="text-[15.5px] font-semibold text-slate-900">
              {{ editingExistingType ? `编辑元本体：${typeForm.typeCode}` : '新建白泽图元本体对象' }}
            </h3>
            <p class="text-[11.5px] text-slate-500">左侧配置元模型字段与角色视图投影，右侧实时展示工作台对话框里的表单模样</p>
          </div>
          <button type="button" class="text-slate-400 hover:text-slate-700 text-lg" @click="typeModalOpen = false">✕</button>
        </div>

        <div class="grid grid-cols-1 lg:grid-cols-12 gap-4 overflow-y-auto flex-1 pr-0.5">
          <!-- Left: Form + JSON -->
          <div class="lg:col-span-6 space-y-3">
            <div class="grid grid-cols-1 sm:grid-cols-2 gap-2.5 text-[12px]">
              <label class="space-y-1">
                <span class="font-medium text-slate-700">元对象编码（typeCode）</span>
                <input
                  v-model="typeForm.typeCode"
                  :disabled="editingExistingType"
                  placeholder="例如 WaterPump / Equipment"
                  class="w-full rounded-[10px] border border-slate-200 px-3 py-1.5 font-mono disabled:bg-slate-100"
                />
              </label>
              <label class="space-y-1">
                <span class="font-medium text-slate-700">元对象名称（typeName）</span>
                <input
                  v-model="typeForm.typeName"
                  placeholder="例如 加压泵站机组"
                  class="w-full rounded-[10px] border border-slate-200 px-3 py-1.5"
                />
              </label>
              <label class="space-y-1">
                <span class="font-medium text-slate-700">所属行业域</span>
                <select v-model="typeForm.industryDomain" class="w-full rounded-[10px] border border-slate-200 px-3 py-1.5 bg-white">
                  <option value="GENERAL">GENERAL（全集团通用）</option>
                  <option value="TRANSIT">TRANSIT（公交运营）</option>
                  <option value="WATER">WATER（水务泵站）</option>
                  <option value="PARK">PARK（园区维保）</option>
                </select>
              </label>
              <label class="space-y-1">
                <span class="font-medium text-slate-700">双模适配器</span>
                <select v-model="typeForm.adapterMode" class="w-full rounded-[10px] border border-slate-200 px-3 py-1.5 bg-white">
                  <option value="HOSTED_LEDGER">HOSTED_LEDGER（内置轻托管）</option>
                  <option value="MOCK_LEGACY">MOCK_LEGACY（模拟外部连接器）</option>
                  <option value="HTTP_REST">HTTP_REST（正式 ERP/REST API）</option>
                </select>
              </label>
            </div>

            <div class="space-y-1 text-[12px]">
              <div class="font-medium text-slate-700">字段元定义（fieldSchema JSON 数组）</div>
              <textarea
                v-model="typeForm.fieldSchemaText"
                rows="6"
                spellcheck="false"
                class="w-full rounded-[12px] bg-slate-900 text-sky-100 p-3 font-mono text-[11.5px]"
              />
            </div>

            <div class="space-y-1 text-[12px]">
              <div class="font-medium text-slate-700">三层角色视图投影（roleViewConfig JSON 对象）</div>
              <textarea
                v-model="typeForm.roleViewConfigText"
                rows="6"
                spellcheck="false"
                class="w-full rounded-[12px] bg-slate-900 text-amber-100 p-3 font-mono text-[11.5px]"
              />
            </div>
          </div>

          <!-- Right: Live Dialog Form Preview -->
          <div class="lg:col-span-6 flex flex-col min-h-[360px]">
            <DialogFormPreview
              class="flex-1"
              mode="ontology"
              :ontology-data="modalLiveOntologyPreview.data"
              :parse-error="modalLiveOntologyPreview.error"
            />
          </div>
        </div>

        <div class="flex justify-end gap-2 pt-2 border-t border-slate-100 shrink-0">
          <button type="button" class="glass-pill px-4 py-1.5 text-[12.5px] text-slate-600" @click="typeModalOpen = false">
            取消
          </button>
          <button type="button" class="apple-btn-primary px-5 py-1.5 text-[12.5px] font-semibold" @click="submitObjectType">
            保存至 PostgreSQL
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, computed, onMounted } from 'vue'
import http, { extractIntercept, type ApiResponse } from '@/api/http'
import { useAuthStore } from '@/stores/auth'
import DialogFormPreview, {
  type ActionPreviewInput,
  type OntologyPreviewInput,
  type SimulationPreviewInput
} from '@/components/DialogFormPreview.vue'

interface OntoType {
  typeCode: string
  typeName: string
  industryDomain: string
  adapterMode: string
  instanceCount?: number
  fieldSchema: { key: string; label: string }[]
  roleViewConfig: Record<string, { visibleFields?: string[]; actions?: string[] }>
}

interface ConnectorItem {
  connectorCode: string
  name: string
  proto: string
  mode: string
  masking: string
  adapterMode: string
  boundType: string
  status: string
}

interface ActionSchemaItem extends ActionPreviewInput {
  actionCode: string
  actionName: string
  targetObjectType: string
  adapterMode: string
  formSchema: { fields?: { name?: string; key?: string; label?: string; required?: boolean }[] }
  boundRuleCodes: string[]
  processRuleConfig: Record<string, unknown>
  sodForbiddenRoles: string[]
}

interface SimStrategyItem extends SimulationPreviewInput {
  simCode: string
  simName: string
  industryDomain: string
  triggerObjectType: string
  version: number
}

const auth = useAuthStore()
const tab = ref<'connectors' | 'ontology' | 'schema'>('connectors')
const studioLayout = ref<'split' | 'json' | 'preview'>('split')

const erpSwitched = ref(false)
const switchingAdapter = ref(false)
const hostedCount = ref(0)
const externalCount = ref(0)
const connectors = ref<ConnectorItem[]>([])
const probeMap = reactive<Record<string, { latencyMs: number; checkedAt: string }>>({})

const dbTypes = ref<OntoType[]>([])
const previewTypeCode = ref('')
const actionSchemas = ref<ActionSchemaItem[]>([])
const simStrategies = ref<SimStrategyItem[]>([])

const selectedKind = ref<'action' | 'sim'>('action')
const selectedCode = ref('')
const editorJson = ref('')
const savingSchema = ref(false)

const typeModalOpen = ref(false)
const editingExistingType = ref(false)
const typeForm = reactive({
  typeCode: '',
  typeName: '',
  industryDomain: 'GENERAL',
  adapterMode: 'HOSTED_LEDGER',
  fieldSchemaText: '[]',
  roleViewConfigText: '{}'
})

const selectedPreviewType = computed<OntologyPreviewInput | null>(() => {
  const found = dbTypes.value.find((t) => t.typeCode === previewTypeCode.value) || dbTypes.value[0]
  return found || null
})

// Live reactive JSON parsing for Tab 3 (Schema & Simulation Studio)
const liveParsedState = computed(() => {
  if (!editorJson.value.trim()) return { data: null as Record<string, unknown> | null, error: null as string | null }
  try {
    return { data: JSON.parse(editorJson.value) as Record<string, unknown>, error: null }
  } catch (e) {
    return { data: null, error: e instanceof Error ? e.message : 'JSON 格式不完整' }
  }
})

const liveJsonError = computed(() => liveParsedState.value.error)

const liveParsedAction = computed<ActionPreviewInput | null>(() => {
  if (selectedKind.value !== 'action') return null
  if (liveParsedState.value.data) return liveParsedState.value.data as ActionPreviewInput
  return actionSchemas.value.find((a) => a.actionCode === selectedCode.value) || null
})

const liveParsedSim = computed<SimulationPreviewInput | null>(() => {
  if (selectedKind.value !== 'sim') return null
  if (liveParsedState.value.data) return liveParsedState.value.data as SimulationPreviewInput
  return simStrategies.value.find((s) => s.simCode === selectedCode.value) || null
})

const linkedActionForSim = computed<ActionPreviewInput | null>(() => {
  if (selectedKind.value !== 'sim') return null
  const plans = liveParsedSim.value?.strategyConfig?.plans || []
  const bindCode = plans.find((p) => p.bindAction)?.bindAction || 'ACTION_DISPATCH_WORKORDER'
  return actionSchemas.value.find((a) => a.actionCode === bindCode) || actionSchemas.value[0] || null
})

// Live reactive preview inside the Create/Edit ObjectType modal
const modalLiveOntologyPreview = computed(() => {
  let fieldSchema: { key: string; label: string }[] = []
  let roleViewConfig: Record<string, { visibleFields?: string[]; actions?: string[] }> = {}
  let err: string | null = null
  try {
    fieldSchema = JSON.parse(typeForm.fieldSchemaText || '[]')
  } catch {
    err = 'fieldSchema JSON 尚未闭合'
  }
  try {
    roleViewConfig = JSON.parse(typeForm.roleViewConfigText || '{}')
  } catch {
    err = err ? `${err}；roleViewConfig JSON 尚未闭合` : 'roleViewConfig JSON 尚未闭合'
  }
  return {
    data: {
      typeCode: typeForm.typeCode || 'NewObject',
      typeName: typeForm.typeName || '新建元本体对象',
      industryDomain: typeForm.industryDomain,
      adapterMode: typeForm.adapterMode,
      fieldSchema: Array.isArray(fieldSchema) ? fieldSchema : [],
      roleViewConfig: roleViewConfig && typeof roleViewConfig === 'object' ? roleViewConfig : {}
    } as OntologyPreviewInput,
    error: err
  }
})

async function loadAll() {
  try {
    const [connRes, typesRes, schemaRes, simRes] = await Promise.all([
      http.get<ApiResponse<{
        erpSwitched: boolean
        hostedInstanceCount: number
        externalInstanceCount: number
        connectors: ConnectorItem[]
      }>>('/ontology/connectors'),
      http.get<ApiResponse<OntoType[]>>('/ontology/types'),
      http.get<ApiResponse<ActionSchemaItem[]>>('/ontology/schemas'),
      http.get<ApiResponse<SimStrategyItem[]>>('/ontology/simulations')
    ])

    const cData = connRes.data.data
    erpSwitched.value = !!cData.erpSwitched
    hostedCount.value = cData.hostedInstanceCount || 0
    externalCount.value = cData.externalInstanceCount || 0
    connectors.value = cData.connectors || []

    dbTypes.value = typesRes.data.data || []
    if (!previewTypeCode.value && dbTypes.value.length > 0) {
      previewTypeCode.value = dbTypes.value[0].typeCode
    }

    actionSchemas.value = schemaRes.data.data || []
    simStrategies.value = simRes.data.data || []

    if (!selectedCode.value && actionSchemas.value.length > 0) {
      selectSchema('action', actionSchemas.value[0].actionCode)
    }
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) auth.setIntercept(intercept)
  }
}

async function probeConnector(connectorCode: string) {
  try {
    const res = await http.post<ApiResponse<{ latencyMs: number; checkedAt: string; message: string }>>(
      '/ontology/connectors/probe',
      { connectorCode }
    )
    probeMap[connectorCode] = {
      latencyMs: res.data.data.latencyMs,
      checkedAt: res.data.data.checkedAt
    }
    auth.showToast(`${connectorCode} 探针通过（延迟 ${res.data.data.latencyMs}ms）`, 'success')
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) auth.setIntercept(intercept)
  }
}

async function toggleErpAdapter() {
  switchingAdapter.value = true
  try {
    const targetMode = erpSwitched.value ? 'HOSTED_LEDGER' : 'HTTP_REST'
    const res = await http.put<ApiResponse<{ adapterMode: string; traceId: string }>>(
      '/ontology/types/Incident/adapter-mode',
      { adapterMode: targetMode }
    )
    erpSwitched.value = res.data.data.adapterMode === 'HTTP_REST'
    await loadAll()
    auth.showToast(
      `已持久化切换为 ${res.data.data.adapterMode}（审计号 ${res.data.data.traceId}），Rules/权限/经验零损耗继承！`,
      'success'
    )
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) auth.setIntercept(intercept)
  } finally {
    switchingAdapter.value = false
  }
}

function openCreateTypeModal() {
  editingExistingType.value = false
  typeForm.typeCode = ''
  typeForm.typeName = ''
  typeForm.industryDomain = 'WATER'
  typeForm.adapterMode = 'HOSTED_LEDGER'
  typeForm.fieldSchemaText = JSON.stringify(
    [
      { key: 'assetCode', label: '资产/机组编号' },
      { key: 'pressureMpa', label: '出口水压(MPa)' },
      { key: 'backupAsset', label: '备用切换机组' },
      { key: 'assigneeCode', label: '指派抢修责任人' }
    ],
    null,
    2
  )
  typeForm.roleViewConfigText = JSON.stringify(
    {
      DEPOT_DISPATCHER: { visibleFields: ['assetCode', 'pressureMpa', 'backupAsset', 'assigneeCode'], actions: ['ACTION_DISPATCH_WORKORDER'] },
      FIELD_MECHANIC: { visibleFields: ['assetCode', 'pressureMpa'], actions: ['ACTION_REPAIR_FEEDBACK'] },
      CONFIG_ADMIN: { visibleFields: ['assetCode', 'pressureMpa', 'backupAsset', 'assigneeCode'], actions: ['ACTION_DISPATCH_WORKORDER'] }
    },
    null,
    2
  )
  typeModalOpen.value = true
}

function openEditTypeModal(t: OntoType) {
  editingExistingType.value = true
  typeForm.typeCode = t.typeCode
  typeForm.typeName = t.typeName
  typeForm.industryDomain = t.industryDomain
  typeForm.adapterMode = t.adapterMode
  typeForm.fieldSchemaText = JSON.stringify(t.fieldSchema || [], null, 2)
  typeForm.roleViewConfigText = JSON.stringify(t.roleViewConfig || {}, null, 2)
  typeModalOpen.value = true
}

async function submitObjectType() {
  if (!typeForm.typeCode.trim() || !typeForm.typeName.trim()) {
    auth.showToast('请填写元对象编码与名称', 'amber')
    return
  }
  let fieldSchema: unknown
  let roleViewConfig: unknown
  try {
    fieldSchema = JSON.parse(typeForm.fieldSchemaText || '[]')
    roleViewConfig = JSON.parse(typeForm.roleViewConfigText || '{}')
  } catch {
    auth.showToast('fieldSchema 或 roleViewConfig 不是合法 JSON，请检查格式', 'danger')
    return
  }

  try {
    const payload = {
      typeCode: typeForm.typeCode.trim(),
      typeName: typeForm.typeName.trim(),
      industryDomain: typeForm.industryDomain,
      adapterMode: typeForm.adapterMode,
      fieldSchema,
      roleViewConfig
    }
    if (editingExistingType.value) {
      await http.put(`/ontology/types/${encodeURIComponent(payload.typeCode)}`, payload)
    } else {
      await http.post('/ontology/types', payload)
    }
    typeModalOpen.value = false
    previewTypeCode.value = payload.typeCode
    await loadAll()
    auth.showToast(`元本体 [${payload.typeCode}] 已写入 PostgreSQL！`, 'success')
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) auth.setIntercept(intercept)
    else auth.showToast('保存元本体失败，请检查权限或参数', 'danger')
  }
}

function selectSchema(kind: 'action' | 'sim', code: string) {
  selectedKind.value = kind
  selectedCode.value = code
  if (kind === 'action') {
    const target = actionSchemas.value.find((a) => a.actionCode === code)
    editorJson.value = target ? JSON.stringify(target, null, 2) : '{}'
  } else {
    const target = simStrategies.value.find((s) => s.simCode === code)
    editorJson.value = target ? JSON.stringify(target, null, 2) : '{}'
  }
}

async function saveCurrentJson() {
  if (!selectedCode.value) return
  let parsed: Record<string, unknown>
  try {
    parsed = JSON.parse(editorJson.value)
  } catch {
    auth.showToast('JSON 语法有误，请修正后再保存', 'danger')
    return
  }
  savingSchema.value = true
  try {
    if (selectedKind.value === 'action') {
      await http.put(`/ontology/schemas/${encodeURIComponent(selectedCode.value)}`, parsed)
    } else {
      await http.put(`/ontology/simulations/${encodeURIComponent(selectedCode.value)}`, parsed)
    }
    await loadAll()
    selectSchema(selectedKind.value, selectedCode.value)
    auth.showToast(`配置 [${selectedCode.value}] 已持久化并记入审计账本！`, 'success')
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) auth.setIntercept(intercept)
    else auth.showToast('保存配置失败', 'danger')
  } finally {
    savingSchema.value = false
  }
}

async function exportTemplatePack() {
  try {
    const res = await http.get<ApiResponse<Record<string, unknown>>>('/ontology/template/export')
    const blob = new Blob([JSON.stringify(res.data.data, null, 2)], { type: 'application/json;charset=utf-8' })
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = `白泽图-集团场景复用模板包-${new Date().toISOString().slice(0, 10)}.json`
    a.click()
    URL.revokeObjectURL(url)
    auth.showToast('已导出真实白泽图元本体 + 规章 + 沙盘模板包 JSON！', 'success')
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) auth.setIntercept(intercept)
  }
}

async function handleImportTemplate(e: Event) {
  const input = e.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) return
  try {
    const text = await file.text()
    const parsed = JSON.parse(text)
    const res = await http.post<ApiResponse<{
      importedObjectTypes: number
      importedActions: number
      importedSimulations: number
      importedRules: number
    }>>('/ontology/template/import', parsed)
    const d = res.data.data
    await loadAll()
    auth.showToast(
      `导入成功：元本体 ${d.importedObjectTypes} / Action ${d.importedActions} / 沙盘 ${d.importedSimulations} / 规章 ${d.importedRules}`,
      'success'
    )
  } catch {
    auth.showToast('模板包导入失败：请确认文件为合法的白泽 JSON 模板包', 'danger')
  } finally {
    input.value = ''
  }
}

onMounted(loadAll)
</script>

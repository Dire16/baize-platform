<template>
  <div class="flex flex-col gap-3 flex-1 min-h-0">
    <!-- Header with Preset Switcher + Persisted Draft Count -->
    <div class="glass-panel p-4 flex flex-wrap items-center justify-between gap-3 shrink-0">
      <div>
        <div class="flex items-center gap-2 flex-wrap">
          <h2 class="text-[16px] font-semibold text-slate-900">萃取工作台</h2>
          <span class="text-[11px] font-semibold px-2.5 py-0.5 rounded-full bg-blue-50 text-blue-700 border border-blue-200">
            仅配置管理员可见 · 公司 deep 模型萃取 + SpEL 沙箱扫描 + 单事务发布
          </span>
        </div>
        <p class="text-[12px] text-slate-500 mt-0.5">
          真实上传 Excel 脏数据体检或编辑一线调研素材 → AI 萃取 80% 四合一草稿 → 人工 20% 核对签发直通「白泽图」本体库
        </p>
      </div>
      <div class="glass-segmented flex items-center text-[12px] flex-wrap">
        <button
          v-for="p in presets"
          :key="p.id"
          type="button"
          class="seg-btn px-3 py-1.5"
          :class="activePresetId === p.id ? 'active' : 'text-slate-600'"
          @click="applyPreset(p)"
        >
          {{ p.tabLabel }}
        </button>
      </div>
    </div>

    <!-- Two-Column Workbench -->
    <div class="grid grid-cols-1 lg:grid-cols-12 gap-3 flex-1 min-h-0 overflow-y-auto pb-2">
      <!-- Left: Editable Raw Materials + Real Excel Upload -->
      <div class="lg:col-span-5 glass-panel p-4 flex flex-col justify-between gap-3">
        <div class="space-y-3">
          <div class="flex items-center justify-between gap-2">
            <h3 class="text-[14px] font-semibold text-slate-900">一、一线调研原始素材（可编辑 / 可真上传）</h3>
            <select
              v-model="form.industryDomain"
              class="text-[11.5px] rounded-full border border-slate-200 bg-white px-2.5 py-0.5 text-slate-700 font-medium"
            >
              <option value="WATER">行业域：WATER（水务）</option>
              <option value="TRANSIT">行业域：TRANSIT（公交）</option>
              <option value="GENERAL">行业域：GENERAL（通用）</option>
            </select>
          </div>

          <div class="glass-card p-3 space-y-1.5">
            <div class="flex items-center justify-between text-[12px] font-semibold text-blue-800">
              <span>{{ form.audioName || '一线跟岗访谈转写文本' }}</span>
              <span class="text-[10.5px] px-2 py-0.5 rounded-full bg-emerald-50 text-emerald-700">可自由修改</span>
            </div>
            <textarea
              v-model="form.audioText"
              rows="3"
              class="w-full text-[12px] text-slate-700 leading-relaxed bg-slate-50/80 rounded-[10px] p-2.5 border border-slate-200/70 focus:outline-none focus:ring-2 focus:ring-blue-400"
            />
          </div>

          <div class="glass-rule p-3 space-y-1.5">
            <div class="flex items-center justify-between text-[12px] font-semibold text-orange-900">
              <span>{{ form.docName || '集团红头文件原文条款' }}</span>
              <span class="rule-inline-tag">待编译为 SpEL Rule</span>
            </div>
            <textarea
              v-model="form.docText"
              rows="3"
              class="w-full text-[12px] text-slate-700 leading-relaxed bg-white/90 rounded-[10px] p-2.5 border border-orange-200/80 focus:outline-none focus:ring-2 focus:ring-orange-400"
            />
          </div>

          <div class="glass-card p-3 space-y-2">
            <div class="flex items-center justify-between gap-2">
              <span class="text-[12px] font-semibold text-slate-800">{{ form.schemaName || '表结构 DDL / 基层 Excel 台账' }}</span>
              <label class="glass-pill px-2.5 py-1 text-[11px] font-semibold text-emerald-700 hover:bg-emerald-50 cursor-pointer border-emerald-200">
                {{ uploadingExcel ? '体检中...' : '上传真实 Excel/CSV 体检' }}
                <input type="file" accept=".xlsx,.xls,.csv" class="hidden" :disabled="uploadingExcel" @change="handleExcelUpload" />
              </label>
            </div>
            <textarea
              v-model="form.schemaText"
              rows="2"
              class="w-full text-[11.5px] font-mono text-slate-700 bg-slate-50/90 rounded-[10px] p-2.5 border border-slate-200/70 focus:outline-none"
            />

            <!-- Real Excel Inspection Report -->
            <div v-if="excelReport" class="rounded-[10px] bg-emerald-50/80 border border-emerald-200 p-2.5 text-[11.5px] space-y-1">
              <div class="font-semibold text-emerald-900 flex items-center justify-between">
                <span>EasyExcel 脏数据体检完成：{{ excelReport.fileName }}</span>
                <span>有效 {{ excelReport.validRows }} / 总 {{ excelReport.totalDataRows }} 行</span>
              </div>
              <div class="text-emerald-800">
                清理空行 {{ excelReport.blankRowCount }} · 去重 {{ excelReport.duplicateCount }} · 自动补齐场站 {{ excelReport.autoFilledDepotCount }}
              </div>
              <ul class="list-disc pl-4 text-[11px] text-emerald-900/90 space-y-0.5 max-h-20 overflow-y-auto">
                <li v-for="(iss, idx) in excelReport.issues" :key="idx">{{ iss }}</li>
              </ul>
            </div>
          </div>
        </div>

        <button
          type="button"
          class="apple-btn-primary w-full py-2.5 text-[13px] font-semibold flex items-center justify-center gap-2 disabled:opacity-50"
          :disabled="extracting"
          @click="runExtract"
        >
          <span>{{ extracting ? '正在调用公司 deep 模型萃取四合一草稿...' : 'AI 一键萃取四合一配置草稿（持久化至草稿箱）' }}</span>
        </button>
      </div>

      <!-- Right: 4-in-1 Persisted Draft Review + Live Impact Scan + Publish -->
      <div class="lg:col-span-7 glass-panel p-4 flex flex-col justify-between gap-3">
        <!-- Persisted Draft Switcher Bar -->
        <div class="flex flex-wrap items-center justify-between gap-2 pb-2 border-b border-slate-200/70">
          <div class="text-[12.5px] font-semibold text-slate-800">
            数据库草稿箱（{{ dbDrafts.length }} 条）
          </div>
          <select
            v-if="dbDrafts.length > 0"
            v-model="selectedDraftCode"
            class="text-[11.5px] rounded-[10px] border border-slate-200 bg-white px-2.5 py-1 text-slate-700 max-w-sm"
            @change="selectDraftByCode(selectedDraftCode)"
          >
            <option v-for="d in dbDrafts" :key="d.draftCode" :value="d.draftCode">
              [{{ d.status }}] {{ d.draftCode }} · {{ d.draftTitle }}
            </option>
          </select>
        </div>

        <div v-if="!activeDraft" class="flex-1 flex flex-col items-center justify-center text-center p-8 space-y-3">
          <div class="w-12 h-12 rounded-[16px] bg-blue-50 border border-blue-100 flex items-center justify-center text-blue-600 text-[13px] font-bold">
            草稿
          </div>
          <div class="text-[15px] font-semibold text-slate-800">点击左侧「AI 一键萃取」生成结构化配置草稿</div>
          <p class="text-[12.5px] text-slate-500 max-w-md">
            后端将调用公司 <strong>deep</strong> 模型把访谈、红头文件与表头/Excel 萃取为四合一草稿，支持人工微调、真实 SpEL 影响面扫描与单事务发布。
          </p>
        </div>

        <template v-else>
          <div class="space-y-3 overflow-y-auto pr-0.5 flex-1">
            <div class="flex flex-wrap items-center justify-between gap-2">
              <div>
                <h3 class="text-[14px] font-semibold text-slate-900">{{ activeDraft.draftTitle }}</h3>
                <div class="text-[11px] font-mono text-slate-500">
                  {{ activeDraft.draftCode }} · 行业域 {{ activeDraft.industryDomain }}
                  <span v-if="lastExtractMeta"> · 模型 {{ lastExtractMeta.model }} ({{ lastExtractMeta.elapsedMs }}ms)</span>
                </div>
              </div>
              <span
                class="text-[11.5px] px-3 py-0.5 rounded-full font-semibold"
                :class="activeDraft.status === 'PUBLISHED' ? 'bg-emerald-100 text-emerald-800' : 'bg-amber-50 text-amber-800 border border-amber-200'"
              >
                {{ activeDraft.status === 'PUBLISHED' ? '已事务发布生效' : '草稿态 · 待人工核对签发' }}
              </span>
            </div>

            <!-- 1. Ontology Object Types -->
            <div class="glass-card p-3 space-y-1.5">
              <div class="font-semibold text-[13px] text-slate-900">1. 业务本体元模型草稿（发布将写入 onto_object_type）</div>
              <div v-if="draftObjectTypes.length" class="space-y-1.5">
                <div v-for="(ot, idx) in draftObjectTypes" :key="idx" class="rounded-[10px] bg-slate-50/90 px-3 py-2 text-[12px]">
                  <span class="font-mono font-semibold text-blue-700">{{ ot.typeCode }}</span>
                  <span class="mx-1.5 text-slate-400">→</span>
                  <strong class="text-slate-800">{{ ot.typeName }}</strong>
                  <span class="ml-2 text-[10.5px] px-2 py-0.5 rounded-full bg-blue-50 text-blue-700">{{ ot.adapterMode || 'HOSTED_LEDGER' }}</span>
                </div>
              </div>
              <div v-else class="text-[12px] text-slate-500">复用现有标准元本体（Incident / Asset）</div>
            </div>

            <!-- 2. Editable SpEL Rule + Real Impact Scan -->
            <div class="glass-rule p-3.5 space-y-2.5">
              <div class="flex flex-wrap items-center justify-between gap-2">
                <div class="font-semibold text-[13px] text-orange-950 flex items-center gap-2">
                  <span>2. 红头文件编译为可执行 SpEL Rule</span>
                  <span class="rule-badge">{{ editableRule.ruleCode }}</span>
                </div>
                <div class="flex items-center gap-2">
                  <button
                    type="button"
                    class="glass-pill px-2.5 py-1 text-[11px] font-medium text-slate-700 hover:bg-white"
                    @click="saveDraftEdits"
                  >
                    保存人工微调
                  </button>
                  <button
                    type="button"
                    class="glass-pill px-3 py-1 text-[11.5px] font-semibold text-orange-800 hover:bg-orange-50 border-orange-200 disabled:opacity-50"
                    :disabled="scanningImpact"
                    @click="runImpactScan"
                  >
                    {{ scanningImpact ? '扫描中...' : '测算新规影响面（SpEL真扫描）' }}
                  </button>
                </div>
              </div>

              <div class="space-y-1">
                <div class="text-[11px] text-orange-900/80 font-medium">规章名称：{{ editableRule.ruleName }}（可在下方直接人工修正 SpEL 表达式）</div>
                <input
                  v-model="editableRule.spelExpression"
                  class="w-full rounded-[10px] bg-slate-900 text-amber-200 px-3 py-2 font-mono text-[11.5px] focus:outline-none focus:ring-2 focus:ring-orange-400"
                />
              </div>

              <!-- Real Impact Scan Result -->
              <div
                v-if="impactResult"
                class="rounded-[10px] bg-white/95 border border-orange-300 px-3 py-2.5 text-[12px] text-orange-950 space-y-1.5"
              >
                <div class="font-semibold">
                  实测影响面扫描（耗时 <span class="text-blue-700">{{ impactResult.elapsedMs }}ms</span> · 扫描在途单 {{ impactResult.scannedOpenTickets }} 条 · 命中
                  <span class="text-red-600">{{ impactResult.hitCount }}</span> 条）：
                </div>
                <div v-if="impactResult.error" class="text-red-600 font-medium">{{ impactResult.error }}</div>
                <div v-else-if="impactResult.affectedInstances && impactResult.affectedInstances.length > 0" class="space-y-1">
                  <div
                    v-for="hit in impactResult.affectedInstances"
                    :key="hit.instanceCode"
                    class="text-[11.5px] bg-orange-50/80 rounded px-2.5 py-1 flex items-center justify-between"
                  >
                    <span><strong>{{ hit.instanceCode }}</strong> · {{ hit.title }}</span>
                    <span class="text-slate-500">{{ hit.depotName }}</span>
                  </div>
                </div>
                <div v-else class="text-[11.5px] text-emerald-700">当前在途未闭环事件中暂无违反该新规的冲突单据，可安全发布。</div>
              </div>
            </div>

            <!-- 3. Dual-Plan Simulation Config -->
            <div class="glass-card p-3 space-y-2">
              <div class="flex items-center justify-between gap-2">
                <div class="font-semibold text-[13px] text-slate-900">3. 零代码双方案对比策略草稿（发布将写入 simulation_strategy）</div>
                <button
                  type="button"
                  class="text-[11px] text-blue-600 hover:underline shrink-0"
                  @click="showRawDraftJson = !showRawDraftJson"
                >
                  {{ showRawDraftJson ? '收起完整草稿 JSON' : '展开完整草稿 JSON 结构' }}
                </button>
              </div>
              <div class="text-[12px] text-slate-700">
                <code class="text-blue-700 font-semibold mr-2">{{ draftSimulation.simCode || 'SIM_AUTO' }}</code>
                {{ draftSimulation.summary || draftSimulation.simName || '已生成标准 JSON + SpEL 双方案对比配置' }}
              </div>
              <JsonCodeViewerEditor
                v-if="showRawDraftJson"
                :model-value="formattedDraftPayloadJson"
                label="四合一萃取草稿完整 JSON（支持放大与折叠结构树）"
                default-mode="tree"
                readonly
                body-height-class="h-[280px] min-h-[280px]"
              />
            </div>

            <!-- 4. Hosted Excel Instances Preview -->
            <div v-if="draftHostedCount > 0" class="glass-card p-3 border-emerald-200/80 bg-emerald-50/40 text-[12px] text-emerald-900">
              <strong>4. 无数字化 Excel 轻托管待入库实例：</strong>共 {{ draftHostedCount }} 条体检通过数据，点击发布将同步写入 <code>onto_object_instance</code> 活本体库。
            </div>

            <!-- 5. Live Dialog Form & Simulation Preview (WYSIWYG before publish) -->
            <div class="space-y-1.5">
              <div class="flex items-center justify-between">
                <span class="font-semibold text-[13px] text-slate-900">发布前预览：工作台对话框加载效果模拟图</span>
                <button
                  type="button"
                  class="text-[11px] text-blue-600 hover:underline"
                  @click="showDialogPreview = !showDialogPreview"
                >
                  {{ showDialogPreview ? '收起预览' : '展开预览' }}
                </button>
              </div>
              <DialogFormPreview
                v-if="showDialogPreview"
                :mode="draftSimulationPreview ? 'simulation' : 'ontology'"
                :simulation-data="draftSimulationPreview"
                :ontology-data="draftOntologyPreview"
              />
            </div>
          </div>

          <div class="pt-2.5 border-t border-slate-200/70 flex flex-wrap items-center justify-between gap-2 shrink-0">
            <span class="text-[11.5px] text-slate-500">单一数据库事务发布，全程写入 PostgreSQL 审计账本</span>
            <div class="flex items-center gap-2">
              <button
                v-if="activeDraft.status === 'PUBLISHED'"
                type="button"
                class="glass-pill px-4 py-2 text-[12px] font-semibold text-blue-700 hover:bg-blue-50"
                @click="router.push('/ontology')"
              >
                去「本体编排台」核验 →
              </button>
              <button
                type="button"
                class="apple-btn-primary px-5 py-2 text-[12.5px] font-semibold disabled:opacity-50"
                :disabled="publishing"
                @click="publishDraft"
              >
                {{ publishing ? '事务发布中...' : activeDraft.status === 'PUBLISHED' ? '重新发布覆盖生效' : '核对无误 · 一键事务发布生效' }}
              </button>
            </div>
          </div>
        </template>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import http, { extractIntercept, type ApiResponse } from '@/api/http'
import { useAuthStore } from '@/stores/auth'
import DialogFormPreview, {
  type OntologyPreviewInput,
  type SimulationPreviewInput
} from '@/components/DialogFormPreview.vue'
import JsonCodeViewerEditor from '@/components/JsonCodeViewerEditor.vue'

interface PresetPack {
  id: string
  tabLabel: string
  industryDomain: string
  badge: string
  audioName: string
  audioText: string
  docName: string
  docText: string
  schemaName: string
  schemaText: string
}

interface DraftRecord {
  draftCode: string
  draftTitle: string
  industryDomain: string
  status: string
  draftPayload: Record<string, unknown>
  impactScanResult?: Record<string, unknown>
}

interface ExcelReport {
  fileName: string
  totalDataRows: number
  validRows: number
  blankRowCount: number
  duplicateCount: number
  autoFilledDepotCount: number
  issues: string[]
  cleanedRows: Record<string, unknown>[]
  schemaSummary: string
}

interface ImpactResult {
  valid?: boolean
  error?: string
  elapsedMs: number
  scannedOpenTickets: number
  hitCount: number
  affectedInstances: { instanceCode: string; title: string; depotName: string }[]
}

const auth = useAuthStore()
const router = useRouter()

const presets = ref<PresetPack[]>([])
const activePresetId = ref('water')

const form = reactive({
  industryDomain: 'WATER',
  audioName: '',
  audioText: '',
  docName: '',
  docText: '',
  schemaName: '',
  schemaText: ''
})

const uploadingExcel = ref(false)
const excelReport = ref<ExcelReport | null>(null)

const extracting = ref(false)
const scanningImpact = ref(false)
const publishing = ref(false)

const dbDrafts = ref<DraftRecord[]>([])
const selectedDraftCode = ref('')
const activeDraft = ref<DraftRecord | null>(null)
const showDialogPreview = ref(true)
const showRawDraftJson = ref(false)
const lastExtractMeta = ref<{ model: string; elapsedMs: number } | null>(null)
const impactResult = ref<ImpactResult | null>(null)

const editableRule = reactive({
  ruleCode: 'RULE-AUTO-01',
  ruleName: '',
  spelExpression: ''
})

const draftObjectTypes = computed(() => {
  const list = activeDraft.value?.draftPayload?.objectTypes
  return Array.isArray(list) ? (list as { typeCode: string; typeName: string; adapterMode?: string }[]) : []
})

const draftSimulation = computed(() => {
  const sim = activeDraft.value?.draftPayload?.simulation
  return (sim && typeof sim === 'object' ? sim : {}) as { simCode?: string; simName?: string; summary?: string }
})

const draftHostedCount = computed(() => {
  const list = activeDraft.value?.draftPayload?.hostedInstances
  return Array.isArray(list) ? list.length : 0
})

const formattedDraftPayloadJson = computed(() => {
  try {
    return JSON.stringify(activeDraft.value?.draftPayload || {}, null, 2)
  } catch {
    return '{}'
  }
})

const draftSimulationPreview = computed<SimulationPreviewInput | null>(() => {
  const sim = activeDraft.value?.draftPayload?.simulation as Record<string, unknown> | undefined
  if (!sim || typeof sim !== 'object') return null
  const cfg = sim.strategyConfig as SimulationPreviewInput['strategyConfig'] | undefined
  if (!cfg?.plans || cfg.plans.length === 0) return null
  return {
    simCode: String(sim.simCode || 'SIM_DRAFT'),
    simName: String(sim.simName || activeDraft.value?.draftTitle || '沙盘草稿'),
    industryDomain: String(sim.industryDomain || activeDraft.value?.industryDomain || 'TRANSIT'),
    triggerObjectType: String(sim.triggerObjectType || 'Incident'),
    strategyConfig: cfg
  }
})

const draftOntologyPreview = computed<OntologyPreviewInput | null>(() => {
  const first = draftObjectTypes.value[0] as (OntologyPreviewInput & { fieldSchema?: { key: string; label: string }[] }) | undefined
  if (!first) return null
  return {
    typeCode: first.typeCode,
    typeName: first.typeName,
    industryDomain: activeDraft.value?.industryDomain || 'GENERAL',
    adapterMode: first.adapterMode || 'HOSTED_LEDGER',
    fieldSchema: first.fieldSchema || [
      { key: 'assetCode', label: '资产编号' },
      { key: 'faultSummary', label: '异常描述' }
    ]
  }
})

function applyPreset(p: PresetPack) {
  activePresetId.value = p.id
  form.industryDomain = p.industryDomain
  form.audioName = p.audioName
  form.audioText = p.audioText
  form.docName = p.docName
  form.docText = p.docText
  form.schemaName = p.schemaName
  form.schemaText = p.schemaText
  excelReport.value = null
}

function bindDraftToEditor(d: DraftRecord) {
  activeDraft.value = d
  selectedDraftCode.value = d.draftCode
  const rule = (d.draftPayload?.rule || {}) as Record<string, unknown>
  editableRule.ruleCode = String(rule.ruleCode || 'RULE-AUTO-01')
  editableRule.ruleName = String(rule.ruleName || d.draftTitle)
  editableRule.spelExpression = String(rule.spelExpression || '')
  const prevScan = d.impactScanResult as ImpactResult | undefined
  impactResult.value = prevScan && typeof prevScan.elapsedMs === 'number' ? prevScan : null
}

function selectDraftByCode(code: string) {
  const found = dbDrafts.value.find((d) => d.draftCode === code)
  if (found) bindDraftToEditor(found)
}

async function handleExcelUpload(e: Event) {
  const input = e.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) return
  uploadingExcel.value = true
  try {
    const fd = new FormData()
    fd.append('file', file)
    const res = await http.post<ApiResponse<ExcelReport>>('/extraction/upload-excel', fd, {
      headers: { 'Content-Type': 'multipart/form-data' }
    })
    excelReport.value = res.data.data
    form.schemaName = `已体检：${res.data.data.fileName}`
    form.schemaText = res.data.data.schemaSummary
    auth.showToast(`Excel 体检完成：有效 ${res.data.data.validRows} 行！`, 'success')
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) auth.setIntercept(intercept)
    else auth.showToast('Excel 解析失败，请确认文件格式 (.xlsx / .csv)', 'danger')
  } finally {
    uploadingExcel.value = false
    input.value = ''
  }
}

async function runExtract() {
  extracting.value = true
  try {
    const res = await http.post<ApiResponse<DraftRecord & { llmUsed: boolean; model: string; elapsedMs: number }>>(
      '/extraction/extract',
      {
        presetId: activePresetId.value,
        industryDomain: form.industryDomain,
        audioText: form.audioText,
        docText: form.docText,
        schemaText: form.schemaText,
        cleanedRows: excelReport.value?.cleanedRows || []
      }
    )
    const created = res.data.data
    lastExtractMeta.value = { model: created.model, elapsedMs: created.elapsedMs }
    await refreshDrafts()
    selectDraftByCode(created.draftCode)
    auth.showToast(
      `四合一草稿 [${created.draftCode}] 已生成落库（模型：${created.model}，耗时 ${created.elapsedMs}ms）`,
      'success'
    )
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) auth.setIntercept(intercept)
    else auth.showToast('AI 萃取失败，请检查后端日志', 'danger')
  } finally {
    extracting.value = false
  }
}

async function saveDraftEdits() {
  if (!activeDraft.value) return
  try {
    const payloadCopy = JSON.parse(JSON.stringify(activeDraft.value.draftPayload || {}))
    payloadCopy.rule = {
      ...(payloadCopy.rule || {}),
      ruleCode: editableRule.ruleCode,
      ruleName: editableRule.ruleName,
      spelExpression: editableRule.spelExpression
    }
    const res = await http.put<ApiResponse<DraftRecord>>(
      `/extraction/drafts/${encodeURIComponent(activeDraft.value.draftCode)}`,
      { draftTitle: activeDraft.value.draftTitle, draftPayload: payloadCopy }
    )
    bindDraftToEditor(res.data.data)
    auth.showToast('人工核对修改已保存到 PostgreSQL 草稿箱', 'success')
  } catch {
    auth.showToast('保存草稿修改失败', 'danger')
  }
}

async function runImpactScan() {
  if (!activeDraft.value) return
  scanningImpact.value = true
  try {
    const res = await http.post<ApiResponse<ImpactResult>>(
      `/extraction/drafts/${encodeURIComponent(activeDraft.value.draftCode)}/impact-scan`,
      { spelExpression: editableRule.spelExpression }
    )
    impactResult.value = res.data.data
    auth.showToast(
      `SpEL 实测扫描完成：耗时 ${res.data.data.elapsedMs}ms，命中 ${res.data.data.hitCount} 条在途事件`,
      'info'
    )
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) auth.setIntercept(intercept)
    else auth.showToast('影响面扫描失败', 'danger')
  } finally {
    scanningImpact.value = false
  }
}

async function publishDraft() {
  if (!activeDraft.value) return
  publishing.value = true
  try {
    // 先把人工修改后的 SpEL 保存进草稿再发布
    await saveDraftEdits()
    const res = await http.post<ApiResponse<{
      publishedTypes: number
      publishedRules: number
      publishedSims: number
      publishedInstances: number
      traceId: string
    }>>(`/extraction/drafts/${encodeURIComponent(activeDraft.value.draftCode)}/publish`)
    const d = res.data.data
    await refreshDrafts()
    selectDraftByCode(activeDraft.value.draftCode)
    auth.showToast(
      `事务发布成功（${d.traceId}）：元本体 ${d.publishedTypes} / 规章 ${d.publishedRules} / 沙盘 ${d.publishedSims} / 轻托管实例 ${d.publishedInstances}`,
      'success'
    )
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) auth.setIntercept(intercept)
    else auth.showToast('发布失败，请检查 SpEL 语法或后端日志', 'danger')
  } finally {
    publishing.value = false
  }
}

async function refreshDrafts() {
  const res = await http.get<ApiResponse<DraftRecord[]>>('/extraction/drafts')
  dbDrafts.value = res.data.data || []
}

onMounted(async () => {
  try {
    const [pRes, dRes] = await Promise.all([
      http.get<ApiResponse<PresetPack[]>>('/extraction/presets'),
      http.get<ApiResponse<DraftRecord[]>>('/extraction/drafts')
    ])
    presets.value = pRes.data.data || []
    dbDrafts.value = dRes.data.data || []
    if (presets.value.length > 0) {
      applyPreset(presets.value[0])
    }
    if (dbDrafts.value.length > 0) {
      bindDraftToEditor(dbDrafts.value[0])
    }
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) auth.setIntercept(intercept)
  }
})
</script>

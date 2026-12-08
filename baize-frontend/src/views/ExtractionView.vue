<template>
  <div class="flex flex-col gap-3 flex-1 min-h-0">
    <!-- Header with 3 Extraction Pack Switcher -->
    <div class="glass-panel p-4 flex flex-wrap items-center justify-between gap-3 shrink-0">
      <div>
        <div class="flex items-center gap-2">
          <h2 class="text-[16px] font-semibold text-slate-900">萃取工作台</h2>
          <span class="text-[11px] font-semibold px-2.5 py-0.5 rounded-full bg-blue-50 text-blue-700 border border-blue-200">
            仅配置管理员可见 · 调研资产转 80% 草稿 + 人工核对发布
          </span>
        </div>
        <p class="text-[12px] text-slate-500 mt-0.5">
          将一线跟岗访谈录音、集团红头文件、存量老系统表结构或<strong>无数字化基层 Excel</strong> 自动萃取为四合一配置草稿
        </p>
      </div>
      <div class="glass-segmented flex items-center text-[12px] flex-wrap">
        <button
          v-for="p in packs"
          :key="p.id"
          type="button"
          class="seg-btn px-3 py-1.5"
          :class="activePackId === p.id ? 'active' : 'text-slate-600'"
          @click="selectPack(p.id)"
        >
          {{ p.tabLabel }}
        </button>
      </div>
    </div>

    <!-- Two-Column Workbench (Left: Raw Materials | Right: 4-in-1 Drafts & Impact Scan) -->
    <div class="grid grid-cols-1 lg:grid-cols-12 gap-3 flex-1 min-h-0 overflow-y-auto pb-2">
      <!-- Left: 3 Sources -->
      <div class="lg:col-span-5 glass-panel p-4 flex flex-col justify-between gap-3">
        <div class="space-y-3">
          <div class="flex items-center justify-between">
            <h3 class="text-[14px] font-semibold text-slate-900">一、导入一线调研原始素材</h3>
            <span class="text-[11px] px-2 py-0.5 rounded-full bg-slate-100 text-slate-600">{{ currentPack.badge }}</span>
          </div>

          <div class="glass-card p-3 space-y-1.5">
            <div class="flex items-center justify-between text-[12px] font-semibold text-blue-800">
              <span>{{ currentPack.audioName }}</span>
              <span class="text-[10.5px] px-2 py-0.5 rounded-full bg-emerald-50 text-emerald-700">ASR已转写</span>
            </div>
            <p class="text-[12px] text-slate-600 leading-relaxed bg-slate-50/80 rounded-[10px] p-2.5">
              {{ currentPack.audioText }}
            </p>
          </div>

          <div class="glass-rule p-3 space-y-1.5">
            <div class="flex items-center justify-between text-[12px] font-semibold text-orange-900">
              <span>{{ currentPack.docName }}</span>
              <span class="rule-inline-tag">待编译为 Rule</span>
            </div>
            <p class="text-[12px] text-slate-700 leading-relaxed bg-white/80 rounded-[10px] p-2.5">
              {{ currentPack.docText }}
            </p>
          </div>

          <div class="glass-card p-3 space-y-1.5">
            <div class="text-[12px] font-semibold text-slate-800">{{ currentPack.schemaName }}</div>
            <pre class="text-[11px] font-mono text-slate-600 bg-slate-50/90 rounded-[10px] p-2.5 whitespace-pre-wrap">{{ currentPack.schemaText }}</pre>
          </div>
        </div>

        <button
          type="button"
          class="apple-btn-primary w-full py-2.5 text-[13px] font-semibold flex items-center justify-center gap-2"
          @click="runExtract"
        >
          <span>⚡ AI 一键萃取四合一配置草稿（不直接改生产库）</span>
        </button>
      </div>

      <!-- Right: 4-in-1 Draft Review -->
      <div class="lg:col-span-7 glass-panel p-4 flex flex-col justify-between gap-3">
        <div v-if="!extracted" class="flex-1 flex flex-col items-center justify-center text-center p-8 space-y-3">
          <div class="w-14 h-14 rounded-[18px] bg-blue-50 border border-blue-100 flex items-center justify-center text-blue-600 text-2xl">
            🧪
          </div>
          <div class="text-[15px] font-semibold text-slate-800">点击左侧「AI 一键萃取」生成结构化配置草稿</div>
          <p class="text-[12.5px] text-slate-500 max-w-md">
            平台将自动把录音、红头文件与老库表头解析为 <strong>本体映射 + SpEL 强制规章 + 零代码双方案沙盘 + 岗位权限</strong> 四类草稿（数据库已有 {{ dbDraftCount }} 条持久草稿）。
          </p>
        </div>

        <template v-else>
          <div class="space-y-3 overflow-y-auto pr-0.5">
            <div class="flex flex-wrap items-center justify-between gap-2">
              <h3 class="text-[14px] font-semibold text-slate-900">二、人工逐项核对萃取草稿（80% 自动生成 + 20% 人工把关）</h3>
              <span
                class="text-[11.5px] px-3 py-0.5 rounded-full font-semibold"
                :class="published ? 'bg-emerald-100 text-emerald-800' : 'bg-amber-50 text-amber-800 border border-amber-200'"
              >
                {{ published ? '✓ 已核对发布生效' : '草稿态 · 待人工签发' }}
              </span>
            </div>

            <div class="glass-card p-3 space-y-1.5">
              <div class="font-semibold text-[13px] text-slate-900">🧊 1. 业务本体对象与源表映射草稿</div>
              <ul class="pl-5 text-[12px] text-slate-600 list-disc space-y-0.5">
                <li v-for="o in currentPack.ontology" :key="o">{{ o }}</li>
              </ul>
            </div>

            <div class="glass-rule p-3.5 space-y-2">
              <div class="flex flex-wrap items-center justify-between gap-2">
                <div class="font-semibold text-[13px] text-orange-950 flex items-center gap-2">
                  <span>⚖️ 2. 红头文件编译为可执行 Rule</span>
                  <span class="rule-badge">{{ currentPack.ruleCode }}</span>
                </div>
                <button
                  type="button"
                  class="glass-pill px-3 py-1 text-[11.5px] font-semibold text-orange-800 hover:bg-orange-50 border-orange-200"
                  @click="impactScanned = true"
                >
                  🔍 测算新规影响面（SpEL扫描）
                </button>
              </div>
              <div class="rounded-[10px] bg-slate-900 text-amber-200 px-3 py-2 font-mono text-[11.5px]">
                SpEL Condition: {{ currentPack.spel }}
              </div>
              <div
                v-if="impactScanned"
                class="rounded-[10px] bg-white/95 border border-orange-300 px-3 py-2 text-[12px] text-orange-900 animate-in"
              >
                <strong>📊 实时影响面扫描结果（耗时 14ms · 零大模型纯确定性扫描）：</strong>
                当前全平台在途未闭环事件中命中 <strong class="text-red-600">1</strong> 条（INC-WATER-2026-003）。
              </div>
            </div>

            <div class="glass-card p-3 space-y-1.5">
              <div class="font-semibold text-[13px] text-slate-900">📊 3. 配置化双方案对比策略草稿（JSON + SpEL）</div>
              <p class="text-[12px] text-slate-600">{{ currentPack.simSummary }}</p>
            </div>
          </div>

          <div class="pt-2.5 border-t border-slate-200/70 flex flex-wrap items-center justify-between gap-2">
            <span class="text-[11.5px] text-slate-500">🔒 所有发布变更均记入不可篡改审计账本</span>
            <button
              type="button"
              class="apple-btn-primary px-5 py-2 text-[12.5px] font-semibold"
              @click="publishDraft"
            >
              {{ published ? '✓ 已发布 · 切至工作台验证 →' : '核对无误 · 一键发布生效' }}
            </button>
          </div>
        </template>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import http, { extractIntercept, type ApiResponse } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()

const packs = [
  {
    id: 'water',
    tabLabel: '💧 水务泵站调研包',
    badge: '跨行业 10 秒复用',
    audioName: '🎙️ 北一加压泵站跟岗访谈录音.mp3',
    audioText: '“末梢压力一旦掉破 0.28MPa 超过 3 分钟，绝对不能让主泵超温硬扛，必须切 3# 备用机组保压并派抢修班检查变频器。”',
    docName: '📄 水务运字〔2026〕07号 红头文件.pdf',
    docText: '城市供水加压泵站应急保压调度规程第 7 条：出口压力骤降触发临界值时，优先启用健康度达标备用机组，15 分钟内完成抢修派单留痕。',
    schemaName: '🗂️ SCADA 监测库表结构 DDL',
    schemaText: 'scada_pump_alarm(pump_id, station_id, pressure_mpa, inverter_temp, alarm_level)',
    ontology: ['WaterPump -> 映射元本体 Asset（按水厂/泵站 ABAC 隔离）', 'PressureIncident -> 映射元本体 Incident'],
    ruleCode: 'RULE-WATER-07',
    spel: '#incident.pressureMpa < 0.28 && #incident.durationMin >= 3',
    simSummary: '方案 A：切换 3# 达标备用泵（停水 0 户，成本 340 元） vs 方案 B：降压保供等待维修（影响高区 1200 户）'
  },
  {
    id: 'bus',
    tabLabel: '📄 公交新红头文件',
    badge: '新规编译上线',
    audioName: '🎙️ 城西场站早高峰调度复盘录音.mp3',
    audioText: '“以后早高峰纯电顶班车电量红线必须卡死 60%，低于 60% 的车绝不能顶 K12 干线，避免半路趴窝二次救援。”',
    docName: '📄 交集安字〔2026〕12号 红头文件.pdf',
    docText: '集团新能源公交运营安全红线第 12 条：顶班纯电备用车 SOC 严禁低于 60%，未填写预计恢复时间须自动锁入交接班待办。',
    schemaName: '🗂️ 排班与机务视图结构',
    schemaText: 'v_bus_standby(plate_no, depot_id, soc_pct, run_status)',
    ontology: ['BusVehicle -> 映射元本体 Asset（绑定场站 ABAC）'],
    ruleCode: 'RULE-SAFE-01',
    spel: '#form.backupVehicleSoc != null && #form.backupVehicleSoc < 60',
    simSummary: '方案 A：调配同场站 SOC≥60% 备用车顶班 vs 方案 B：拉大后续两班发车间隔'
  },
  {
    id: 'excel',
    tabLabel: '📊 无数字化 Excel 起手包',
    badge: '零帧起手轻托管',
    audioName: '🎙️ 老车队班组长口述交接现状.mp3',
    audioText: '“我们老车队没上 ERP，台账全在 Excel 和纸质本里，经常车牌输错、维修记录断层。”',
    docName: '📄 基层台账规范化托管指引.pdf',
    docText: '上传混乱 Excel 自动执行空行、车牌正则、重复主键体检，一键托管为带权限、带审计的活本体，并随时支持导出标准 Excel。',
    schemaName: '📊 基层原始台账_2026Q4.xlsx（脏数据体检）',
    schemaText: '检出：空行 2 条（已清理）· 重复车牌 1 条（已标红合并）· 缺失场站列（已按上传者补齐）',
    ontology: ['HostedBusLedger -> 写入 PostgreSQL onto_object_instance (JSONB 轻托管)'],
    ruleCode: 'RULE-EXCEL-01',
    spel: '#row.plateNo matches "^[京津沪渝冀豫云辽黑湘皖鲁新苏浙赣鄂桂甘晋蒙陕吉闽贵粤青藏川宁琼][A-Z]·[A-Z0-9]{5,6}$"',
    simSummary: '自动激活「内置轻托管」模式，未来接入集团 ERP 一键切换适配器零损耗继承'
  }
]

const activePackId = ref('water')
const extracted = ref(false)
const impactScanned = ref(false)
const published = ref(false)
const dbDraftCount = ref(0)

const currentPack = computed(() => packs.find((p) => p.id === activePackId.value) || packs[0])

function selectPack(id: string) {
  activePackId.value = id
  extracted.value = false
  impactScanned.value = false
  published.value = false
}

function runExtract() {
  extracted.value = true
  auth.showToast('已完成 80% 四合一配置草稿萃取，请人工核对并测算影响面', 'info')
}

function publishDraft() {
  if (published.value) {
    auth.setScenario(activePackId.value === 'water' ? 'water' : 'bus')
    router.push('/workspace')
    return
  }
  published.value = true
  auth.showToast(`四合一草稿已核对签发并记入审计账本！`, 'success')
}

onMounted(async () => {
  try {
    const res = await http.get<ApiResponse<unknown[]>>('/extraction/drafts')
    dbDraftCount.value = res.data.data?.length || 0
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) auth.setIntercept(intercept)
  }
})
</script>

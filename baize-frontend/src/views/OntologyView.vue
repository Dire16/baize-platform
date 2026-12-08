<template>
  <div class="flex flex-col gap-3 flex-1 min-h-0">
    <!-- Header with 4 Segmented Tabs (exact V1.4) -->
    <div class="glass-panel px-4 py-3 flex flex-wrap items-center justify-between gap-3 shrink-0">
      <div>
        <h2 class="text-[16px] font-semibold text-slate-900">本体与能力编排台</h2>
        <p class="text-[12px] text-slate-500">元数据驱动：接入存量老系统、编排动态表单 Schema 与沙盘配置，支持场景模板一键跨单位复用</p>
      </div>
      <div class="glass-segmented flex items-center text-[12.5px]">
        <button type="button" class="seg-btn px-3 py-1.5" :class="tab === 'connectors' ? 'active' : 'text-slate-600'" @click="tab = 'connectors'">
          多源连接器
        </button>
        <button type="button" class="seg-btn px-3 py-1.5" :class="tab === 'ontology' ? 'active' : 'text-slate-600'" @click="tab = 'ontology'">
          白泽图元本体
        </button>
        <button type="button" class="seg-btn px-3 py-1.5" :class="tab === 'schema' ? 'active' : 'text-slate-600'" @click="tab = 'schema'">
          动态表单 Schema
        </button>
      </div>
    </div>

    <!-- Tab 1: Dual-Mode Connectors + Native Hosted Banner -->
    <div v-if="tab === 'connectors'" class="space-y-3 overflow-y-auto pb-2 flex-1">
      <div class="glass-sim-best p-4 flex flex-wrap items-center justify-between gap-3">
        <div class="space-y-1 max-w-2xl">
          <div class="flex items-center gap-2 flex-wrap">
            <span class="text-[11px] font-bold px-2.5 py-0.5 rounded-full bg-blue-600 text-white">
              🏠 无数字化基层 · 内置轻托管台账
            </span>
            <span class="text-[11.5px] font-semibold" :class="erpSwitched ? 'text-emerald-700' : 'text-blue-700'">
              {{ erpSwitched ? '当前适配器：集团正式 ERP API（已平滑切换）' : '当前适配器：白泽内置本体库（PostgreSQL JSONB 轻托管）' }}
            </span>
          </div>
          <div class="text-[12.5px] text-slate-700">
            针对没有 ERP/EAM 的基层场站与车队：Excel 拖入即可托管为带权限、带审计的活本体；未来单位新建正式 ERP 时，<strong>一键切换底层适配器即可 100% 零损耗继承所有 Rules、权限与老师傅经验</strong>。
          </div>
        </div>
        <button
          type="button"
          class="apple-btn-primary px-4 py-2 text-[12px] font-medium shrink-0"
          @click="toggleErp"
        >
          {{ erpSwitched ? '切回「内置轻托管」模式' : '模拟未来：一键切换正式 ERP 适配器' }}
        </button>
      </div>

      <div class="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-3">
        <div v-for="c in connectors" :key="c.name" class="glass-card glass-card-hover p-4 space-y-2.5">
          <div class="flex items-center justify-between">
            <span class="font-semibold text-[14px] text-slate-900">{{ c.name }}</span>
            <span class="text-[11px] px-2 py-0.5 rounded-full bg-emerald-50 text-emerald-700 border border-emerald-200 font-medium">
              {{ c.status }}
            </span>
          </div>
          <div class="text-[12px] text-slate-600 space-y-1">
            <div>接入协议：<strong class="text-slate-800">{{ c.proto }}</strong></div>
            <div>通道能力：{{ c.mode }}</div>
            <div>安全隔离：{{ c.masking }}</div>
          </div>
        </div>
      </div>
    </div>

    <!-- Tab 2: Meta-Ontology Cross-Industry Table (with DB types) -->
    <div v-else-if="tab === 'ontology'" class="glass-panel p-5 flex-1 overflow-y-auto space-y-4">
      <div class="flex flex-wrap items-center justify-between gap-2">
        <div class="text-[13.5px] font-semibold text-slate-800">
          白泽图元本体（已注册 {{ dbTypes.length }} 类 · 支持跨行业零代码复用）
        </div>
        <button
          type="button"
          class="apple-btn-primary px-4 py-1.5 text-[12px] font-medium"
          @click="auth.showToast('已导出当前场景白泽图本体与 Rules 模板包', 'success')"
        >
          导出集团复用模板包
        </button>
      </div>

      <div class="glass-card overflow-hidden">
        <table class="w-full text-left border-collapse text-[12.5px]">
          <thead>
            <tr class="bg-slate-50/80 border-b border-slate-200/70 text-slate-500">
              <th class="py-2.5 px-4">元对象编码</th>
              <th class="py-2.5 px-4">元对象名称</th>
              <th class="py-2.5 px-4">双模适配器</th>
              <th class="py-2.5 px-4">行业域</th>
            </tr>
          </thead>
          <tbody class="divide-y divide-slate-100">
            <tr v-for="t in dbTypes" :key="t.typeCode">
              <td class="py-2.5 px-4 font-mono font-semibold text-blue-700">{{ t.typeCode }}</td>
              <td class="py-2.5 px-4 font-medium text-slate-900">{{ t.typeName }}</td>
              <td class="py-2.5 px-4">
                <span class="text-[11px] px-2.5 py-0.5 rounded-full bg-blue-50 text-blue-700 font-semibold">
                  {{ t.adapterMode }}
                </span>
              </td>
              <td class="py-2.5 px-4 text-slate-600">{{ t.industryDomain }}</td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>

    <!-- Tab 3: Dynamic Form Schema -->
    <div v-else class="glass-panel p-5 flex-1 overflow-y-auto space-y-3">
      <div class="flex items-center justify-between">
        <span class="font-semibold text-[14px] text-slate-900">机务维修派工单（ACTION_DISPATCH_WORKORDER）</span>
        <span class="text-[11.5px] px-2.5 py-0.5 rounded-full bg-orange-50 text-orange-700 font-mono border border-orange-200">
          RBAC(调度员) && ABAC(depotId) && RULE-SAFE-01
        </span>
      </div>
      <pre class="rounded-[16px] bg-slate-900 text-sky-100 p-4 text-[12px] overflow-x-auto leading-relaxed font-mono">{{ sampleSchema }}</pre>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted } from 'vue'
import http, { type ApiResponse } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

interface OntoType {
  typeCode: string
  typeName: string
  industryDomain: string
  adapterMode: string
}

const auth = useAuthStore()
const tab = ref<'connectors' | 'ontology' | 'schema'>('connectors')
const erpSwitched = ref(false)
const dbTypes = ref<OntoType[]>([])

const connectors = [
  { name: '企业 OA 审批系统', proto: 'REST API + Webhook', mode: '双向（推表单+写回）', masking: '身份证/手机号脱敏', status: '在线 · 24ms' },
  { name: 'HR 考勤与假期系统', proto: '只读数据库视图', mode: '只读抽取', masking: '薪资列强制屏蔽', status: '在线 · 18ms' },
  { name: '公交智能排班调度系统', proto: 'PostgreSQL 视图', mode: '准实时同步 (30s)', masking: '按场站 ABAC 隔离', status: '在线 · 12ms' },
  { name: '机务报修与维保系统', proto: 'REST API Adapter', mode: '双向（查重+建单回写）', masking: '工单承接人行隔离', status: '在线 · 31ms' },
  { name: '水务泵站 SCADA 监测库', proto: 'PostgreSQL + MQTT', mode: '双向（告警接入+抢修）', masking: '按水厂/泵站隔离', status: '在线 · 22ms' }
]

const sampleSchema = `{
  "actionCode": "ACTION_DISPATCH_WORKORDER",
  "targetAdapter": "HostedLedgerAdapter / HttpRestAdapter",
  "mandatoryRules": ["RULE-SAFE-01"],
  "simulationConfig": "SIM_BUS_BREAKDOWN",
  "requireHumanConfirm": true,
  "secondaryAuthPolicy": "user.allowedDepotIds.contains(asset.depotId) && !user.sodReadonly"
}`

function toggleErp() {
  erpSwitched.value = !erpSwitched.value
  auth.showToast(
    erpSwitched.value
      ? '已平滑切换为正式 ERP 适配器，Rules/权限/老师傅经验 100% 零损耗继承！'
      : '已切回「内置轻托管」模式',
    'success'
  )
}

onMounted(async () => {
  try {
    const res = await http.get<ApiResponse<OntoType[]>>('/ontology/types')
    dbTypes.value = res.data.data || []
  } catch {
    // ignore
  }
})
</script>

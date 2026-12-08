<template>
  <div class="flex flex-col gap-3 flex-1 min-h-0">
    <!-- Header with 4 Segmented Tabs (exact V1.4) -->
    <div class="glass-panel px-4 py-3 flex flex-wrap items-center justify-between gap-3 shrink-0">
      <div>
        <h2 class="text-[16px] font-semibold text-slate-900">审计复盘与集团监管中心</h2>
        <p class="text-[12px] text-slate-500">全程不可篡改留痕 · 决策还原、越权拦截监控与「流程耗时 X 光透视」过程改进诊断</p>
      </div>
      <div class="glass-segmented flex items-center text-[12px] flex-wrap">
        <button type="button" class="seg-btn px-3 py-1.5" :class="tab === 'blocked' ? 'active' : 'text-slate-600'" @click="tab = 'blocked'">
          越权拦截 ({{ blockedLogs.length }})
        </button>
        <button type="button" class="seg-btn px-3 py-1.5" :class="tab === 'xray' ? 'active' : 'text-slate-600'" @click="tab = 'xray'">
          🔬 流程耗时 X 光
        </button>
        <button type="button" class="seg-btn px-3 py-1.5" :class="tab === 'replay' ? 'active' : 'text-slate-600'" @click="tab = 'replay'">
          全链路审计账本 ({{ logs.length }})
        </button>
        <button type="button" class="seg-btn px-3 py-1.5" :class="tab === 'kpi' ? 'active' : 'text-slate-600'" @click="tab = 'kpi'">
          试点成效对比
        </button>
      </div>
    </div>

    <!-- Tab 1: 越权拦截监控台 (Real PostgreSQL audit_event_log) -->
    <div v-if="tab === 'blocked'" class="glass-panel p-5 flex-1 overflow-y-auto space-y-4">
      <div class="grid grid-cols-1 md:grid-cols-3 gap-3">
        <div class="glass-danger p-4">
          <div class="text-[12px] text-red-700 font-medium">数据域 & 知识库越权拦截率</div>
          <div class="text-[28px] font-semibold text-red-700 tabular mt-1">100%</div>
        </div>
        <div class="glass-card p-4">
          <div class="text-[12px] text-slate-500">累计拦截越权尝试（PostgreSQL 实存）</div>
          <div class="text-[28px] font-semibold text-slate-900 tabular mt-1">{{ blockedLogs.length }} 次</div>
        </div>
        <div class="glass-card p-4">
          <div class="text-[12px] text-slate-500">拦截防线</div>
          <div class="text-[14.5px] font-semibold text-slate-800 mt-2">ABAC + KB-ACL + Action/SoD 二次鉴权</div>
        </div>
      </div>

      <div v-if="blockedLogs.length === 0" class="glass-card p-8 text-center text-[12.5px] text-slate-500">
        暂无越权拦截记录。可在「智能协同工作台」切张调度点击「测数据越权」或「测知识库越权」触发实时红牌拦截后刷新查看！
      </div>

      <div v-else class="space-y-2.5">
        <div
          v-for="b in blockedLogs"
          :key="b.id"
          class="glass-danger p-3.5 flex flex-wrap items-center justify-between gap-2"
        >
          <div>
            <div class="font-semibold text-red-800 text-[13px]">{{ b.detailMessage }}</div>
            <div class="text-[12px] text-slate-600 mt-0.5">
              触发人：{{ b.operatorName }}（{{ b.operatorRole }}） · 拦截码：<code>{{ b.denyCode }}</code>
            </div>
          </div>
          <div class="text-right text-[11.5px] font-mono text-red-700">
            <div>{{ b.traceId }}</div>
            <div class="text-slate-400">{{ b.createdAt }}</div>
          </div>
        </div>
      </div>
    </div>

    <!-- Tab 2: 🔬 流程耗时 X 光透视 (Exact V1.4) -->
    <div v-else-if="tab === 'xray'" class="glass-panel p-5 flex-1 overflow-y-auto space-y-4">
      <div class="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h3 class="text-[15px] font-semibold text-slate-900">流程耗时 X 光透视：破解“员工干活变快，但端到端流程没变快”陷阱</h3>
          <p class="text-[12px] text-slate-500 mt-0.5">
            基于审计账本各节点精确时间戳，自动剥离「有效干活时间」与「节点排队空转等待时间」，直指企业过程改进靶点
          </p>
        </div>
        <button
          v-if="auth.hasMenu('governance')"
          type="button"
          class="apple-btn-primary px-4 py-1.5 text-[12px] font-medium"
          @click="router.push('/governance')"
        >
          去「L3 过程改进」消除瓶颈 →
        </button>
      </div>

      <div class="grid grid-cols-1 lg:grid-cols-2 gap-4">
        <div class="glass-card p-4 space-y-3">
          <div class="flex items-center justify-between">
            <span class="font-semibold text-[14px] text-slate-900">1. OA 常规请假 / 小额报修审批流</span>
            <span
              class="text-[11px] font-semibold px-2.5 py-0.5 rounded-full"
              :class="greenOn ? 'bg-emerald-100 text-emerald-800' : 'bg-red-50 text-red-700 border border-red-200'"
            >
              {{ greenOn ? '✓ L3 绿通直通已生效（提速 99%）' : '⚠️ 血栓卡点：99.8% 时间在干等' }}
            </span>
          </div>
          <div class="space-y-1.5 text-[12px]">
            <div class="flex justify-between">
              <span>有效干活时间（填单+核查）</span>
              <strong class="text-blue-700 tabular">2 分钟</strong>
            </div>
            <div class="flex justify-between">
              <span>节点排队等待（科长待办积压）</span>
              <strong class="tabular" :class="greenOn ? 'text-emerald-700' : 'text-red-600'">
                {{ greenOn ? '0 秒（合规绿通直通 + 事后抄送）' : '16.4 小时（96% 均无异议通过）' }}
              </strong>
            </div>
          </div>
          <div class="h-4 rounded-full bg-slate-100 overflow-hidden flex text-[10px] font-bold text-white">
            <div class="bg-blue-500 flex items-center justify-center transition-all" :style="{ width: greenOn ? '100%' : '12%' }">
              {{ greenOn ? '2min 极速闭环' : '干活' }}
            </div>
            <div
              v-if="!greenOn"
              class="bg-gradient-to-r from-orange-500 to-red-500 flex items-center justify-center"
              style="width: 88%"
            >
              排队干等 16.4 小时 (99.8%)
            </div>
          </div>
        </div>

        <div class="glass-card p-4 space-y-3">
          <div class="flex items-center justify-between">
            <span class="font-semibold text-[14px] text-slate-900">2. 公交高压故障跨部门协同流</span>
            <span
              class="text-[11px] font-semibold px-2.5 py-0.5 rounded-full"
              :class="parallelOn ? 'bg-emerald-100 text-emerald-800' : 'bg-amber-50 text-amber-800 border border-amber-200'"
            >
              {{ parallelOn ? '✓ L3 串联改并联已生效（省 2.5h）' : '⚠️ 血栓卡点：串行等备件确认' }}
            </span>
          </div>
          <div class="space-y-1.5 text-[12px]">
            <div class="flex justify-between">
              <span>有效处置时间（沙盘派单+排查）</span>
              <strong class="text-blue-700 tabular">14 分钟</strong>
            </div>
            <div class="flex justify-between">
              <span>跨部门串行空转（等接单+等库房查备件）</span>
              <strong class="tabular" :class="parallelOn ? 'text-emerald-700' : 'text-amber-700'">
                {{ parallelOn ? '12 分钟（派单并联触发库房预锁）' : '3.8 小时（环环串行干等）' }}
              </strong>
            </div>
          </div>
          <div class="h-4 rounded-full bg-slate-100 overflow-hidden flex text-[10px] font-bold text-white">
            <div class="bg-blue-500 flex items-center justify-center transition-all" :style="{ width: parallelOn ? '54%' : '14%' }">
              有效处置
            </div>
            <div
              class="flex items-center justify-center transition-all"
              :class="parallelOn ? 'bg-emerald-500' : 'bg-gradient-to-r from-amber-500 to-orange-500'"
              :style="{ width: parallelOn ? '46%' : '86%' }"
            >
              {{ parallelOn ? '并联协同仅 12min' : '串行等待 3.8 小时 (94%)' }}
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- Tab 3: Full Audit Ledger -->
    <div v-else-if="tab === 'replay'" class="glass-panel p-5 flex-1 overflow-y-auto space-y-2.5">
      <div class="flex justify-end">
        <button type="button" class="glass-pill px-3.5 py-1 text-[12px] text-blue-700 font-medium" @click="loadLogs">
          刷新审计账本
        </button>
      </div>
      <div
        v-for="l in logs"
        :key="l.id"
        class="p-3.5"
        :class="l.decisionResult === 'DENIED' ? 'glass-danger' : 'glass-card'"
      >
        <div class="flex items-center justify-between text-[11.5px]">
          <span class="font-semibold" :class="l.decisionResult === 'DENIED' ? 'text-red-700' : 'text-emerald-700'">
            {{ l.eventType }} · {{ l.operatorName }}（{{ l.operatorRole }}）
          </span>
          <span class="font-mono text-slate-400">{{ l.traceId }} · {{ l.createdAt }}</span>
        </div>
        <div class="text-[13px] text-slate-800 mt-1">{{ l.detailMessage }}</div>
      </div>
    </div>

    <!-- Tab 4: 试点成效对比 -->
    <div v-else class="glass-panel p-5 flex-1 overflow-y-auto">
      <div class="grid grid-cols-1 md:grid-cols-3 gap-3.5">
        <div v-for="m in kpiMetrics" :key="m.label" class="glass-card p-4 space-y-2.5">
          <div class="text-[12.5px] font-medium text-slate-600">{{ m.label }}</div>
          <div class="flex items-baseline justify-between">
            <span class="text-[20px] font-semibold text-slate-900 tabular">{{ m.after }}</span>
            <span class="text-[11.5px] text-slate-400 line-through">改进前 {{ m.before }}</span>
          </div>
          <div class="h-1.5 rounded-full bg-slate-100 overflow-hidden">
            <div class="h-full rounded-full bg-gradient-to-r from-blue-500 to-sky-400" :style="{ width: `${m.pct}%` }"></div>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import http, { extractIntercept, type ApiResponse } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

interface AuditLogItem {
  id: number
  traceId: string
  eventType: string
  decisionResult: string
  denyCode: string | null
  operatorName: string
  operatorRole: string
  detailMessage: string
  createdAt: string
}

const auth = useAuthStore()
const router = useRouter()

const tab = ref<'blocked' | 'xray' | 'replay' | 'kpi'>('blocked')
const logs = ref<AuditLogItem[]>([])

const blockedLogs = computed(() => logs.value.filter((l) => l.decisionResult === 'DENIED'))
const greenOn = computed(() => auth.processImprovements.some((p) => p.id === 'PROC-01' && p.status === 'applied'))
const parallelOn = computed(() => auth.processImprovements.some((p) => p.id === 'PROC-02' && p.status === 'applied'))

const kpiMetrics = computed(() => [
  { label: '接报到派单中位时长', before: '26 分钟', after: '4.5 分钟', pct: 83 },
  { label: '端到端审批排队等待时长 (L3)', before: '16.4 小时', after: greenOn.value ? '0 秒 (绿通)' : '待开启绿通', pct: greenOn.value ? 100 : 30 },
  { label: '跨部门重复录入次数', before: '3.4 次/单', after: '0 次/单', pct: 100 },
  { label: '无数字化基层 0 帧上线耗时', before: '需 3 年建 ERP', after: '1 天 Excel 轻托管', pct: 96 },
  { label: '数据与知识库越权硬拦截率', before: '粗粒度管控', after: '100% 拦截留痕', pct: 100 },
  { label: '第二场景（水务）萃取接入耗时', before: '约 3 周定制', after: '1.5 天萃取发布', pct: 94 }
])

async function loadLogs() {
  try {
    const res = await http.get<ApiResponse<AuditLogItem[]>>('/audit/logs')
    logs.value = res.data.data || []
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) auth.setIntercept(intercept)
  }
}

onMounted(loadLogs)
</script>

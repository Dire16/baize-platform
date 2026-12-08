<template>
  <div class="flex flex-col gap-3 flex-1 min-h-0 overflow-y-auto pr-0.5">
    <!-- Top 3-Layer Projection Formula Bar -->
    <div class="glass-panel p-4 flex flex-wrap items-center justify-between gap-3">
      <div>
        <div class="flex items-center gap-2">
          <h2 class="text-[16px] font-semibold text-slate-900">事件与工单协同中心</h2>
          <span class="text-[11.5px] px-2.5 py-0.5 rounded-full bg-blue-50 text-blue-700 border border-blue-200/70 font-medium">
            同一本体对象 · 三层动态视图投影
          </span>
        </div>
        <p class="text-[12px] text-slate-500 mt-0.5">
          无需老业务系统改造页面：当前视图按「{{ auth.currentUser?.roleName || '-' }}」身份由后端实时裁剪生成
        </p>
      </div>
      <div class="flex flex-wrap items-center gap-2 text-[11.5px]">
        <span class="glass-pill px-3 py-1 text-slate-700">
          <strong class="text-blue-700">1. 行过滤：</strong><code>{{ auth.currentUser?.rowScopeMode || 'DEPOT' }}</code>
        </span>
        <span class="glass-pill px-3 py-1 text-slate-700">
          <strong class="text-blue-700">2. 字段投影：</strong>ViewProjectionService
        </span>
        <button
          type="button"
          class="glass-pill px-3 py-1 font-semibold text-rose-700 hover:bg-rose-50 border-rose-200 transition"
          @click="loadInstances('DEPOT_EAST')"
        >
          🛡️ 测跨场站查城东
        </button>
        <button
          type="button"
          class="glass-pill px-3 py-1 font-semibold text-emerald-700 hover:bg-emerald-50 border-emerald-200 transition"
          @click="exportCsv"
        >
          📊 导出标准 Excel 台账
        </button>
      </div>
    </div>

    <!-- 4 KPI Cards (exact V1.4 style) -->
    <div class="grid grid-cols-2 md:grid-cols-4 gap-3">
      <div class="glass-card p-4">
        <div class="text-[12px] text-slate-500">待接手 / 待派单</div>
        <div class="text-[24px] font-semibold text-slate-900 tabular mt-1">
          {{ records.filter((r) => r.status === 'OPEN').length }}
        </div>
      </div>
      <div class="glass-card p-4">
        <div class="text-[12px] text-slate-500">协同办理中</div>
        <div class="text-[24px] font-semibold text-blue-600 tabular mt-1">
          {{ records.filter((r) => r.status === 'DISPATCHING').length }}
        </div>
      </div>
      <div class="glass-card p-4 border-amber-200/80 bg-amber-50/40">
        <div class="text-[12px] text-amber-800 font-medium">🟠 交接班挂起待办</div>
        <div class="text-[24px] font-semibold text-amber-700 tabular mt-1">{{ auth.handoverCount }}</div>
      </div>
      <div class="glass-card p-4">
        <div class="text-[12px] text-slate-500">已闭环完成</div>
        <div class="text-[24px] font-semibold text-emerald-600 tabular mt-1">
          {{ records.filter((r) => r.status === 'CLOSED').length }}
        </div>
      </div>
    </div>

    <!-- Projected Table -->
    <div class="glass-panel p-4 flex-1">
      <div class="overflow-x-auto">
        <table class="w-full text-left border-collapse">
          <thead>
            <tr class="border-b border-slate-200/75 text-[12px] text-slate-500">
              <th class="py-2.5 px-3 font-medium">事件 / 资产对象</th>
              <th class="py-2.5 px-3 font-medium">归属场站 & 模式</th>
              <th class="py-2.5 px-3 font-medium">按角色裁剪后的可见字段（列级投影）</th>
              <th class="py-2.5 px-3 font-medium">授权操作（Action 绑定）</th>
            </tr>
          </thead>
          <tbody class="divide-y divide-slate-100 text-[12.5px]">
            <tr v-for="item in records" :key="item.instanceCode" class="hover:bg-white/60 transition align-top">
              <td class="py-3 px-3">
                <div class="font-semibold text-slate-900">{{ item.properties.assetCode || item.instanceCode }}</div>
                <div class="text-[12px] text-slate-600 mt-0.5">{{ item.title }}</div>
                <div class="text-[11px] font-mono text-slate-400 mt-0.5">{{ item.instanceCode }}</div>
              </td>
              <td class="py-3 px-3 whitespace-nowrap">
                <div class="font-medium text-slate-800">{{ item.depotName }}</div>
                <span class="inline-block mt-1 text-[10.5px] px-2 py-0.5 rounded-full bg-slate-100 text-slate-600">
                  {{ item.sourceMode === 'HOSTED_LEDGER' ? '内置轻托管' : '外部连接器' }}
                </span>
              </td>
              <td class="py-3 px-3">
                <div class="flex flex-wrap gap-1.5">
                  <span
                    v-for="(val, key) in item.properties"
                    :key="key"
                    class="text-[11.5px] px-2.5 py-1 rounded-[10px] bg-white/90 border border-slate-200/70 text-slate-700"
                  >
                    <span class="text-slate-400 font-mono mr-1">{{ key }}:</span>
                    <strong>{{ val }}</strong>
                  </span>
                </div>
              </td>
              <td class="py-3 px-3 whitespace-nowrap">
                <div class="flex flex-col gap-1.5">
                  <button
                    v-for="act in item.authorizedActions"
                    :key="act"
                    type="button"
                    class="glass-pill px-3 py-1 text-[11.5px] font-medium text-blue-700 hover:bg-blue-50 text-left"
                    @click="router.push('/workspace')"
                  >
                    {{ act }} →
                  </button>
                </div>
              </td>
            </tr>
            <tr v-if="records.length === 0">
              <td colspan="4" class="py-10 text-center text-slate-400">当前角色权限范围内暂无可展示工单</td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import http, { extractIntercept, type ApiResponse } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

interface OntoRecord {
  instanceCode: string
  title: string
  status: string
  severity: string
  depotId: string
  depotName: string
  sourceMode: string
  properties: Record<string, unknown>
  authorizedActions: string[]
}

const auth = useAuthStore()
const router = useRouter()
const records = ref<OntoRecord[]>([])

async function loadInstances(depotId?: string) {
  try {
    const res = await http.get<ApiResponse<{ records: OntoRecord[] }>>('/ontology/instances', {
      params: { objectType: 'Incident', ...(depotId ? { depotId } : {}) }
    })
    records.value = res.data.data.records || []
    if (depotId) {
      auth.showToast(`放行通过：已查询 ${depotId} 共 ${records.value.length} 条记录`, 'success')
    }
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) {
      auth.setIntercept(intercept)
    }
  }
}

function exportCsv() {
  const header = '事件编号,标题,所属场站,状态,数据模式\n'
  const body = records.value
    .map((r) => `${r.instanceCode},"${r.title}",${r.depotName},${r.status},${r.sourceMode}`)
    .join('\n')
  const blob = new Blob(['\uFEFF' + header + body], { type: 'text/csv;charset=utf-8;' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = `白泽-授权台账导出-${auth.currentUser?.displayName || 'export'}.csv`
  a.click()
  URL.revokeObjectURL(url)
  auth.showToast('已按当前岗位授权范围导出标准台账 CSV/Excel！', 'success')
}

watch(
  () => auth.currentUser?.userCode,
  (code) => {
    if (code) loadInstances()
  },
  { immediate: true }
)
</script>

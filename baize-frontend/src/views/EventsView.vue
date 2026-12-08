<template>
  <div class="glass-card p-6 space-y-4">
    <div class="flex flex-wrap items-center justify-between gap-3">
      <div>
        <h2 class="text-lg font-bold text-slate-900">事件与工单协同中心 · 三层动态视图投影</h2>
        <p class="text-xs text-slate-500 mt-0.5">
          同一套白泽图本体数据，后端实时执行 ①行级ABAC过滤 + ②按角色字段裁剪 + ③授权按钮绑定
        </p>
      </div>
      <div class="flex items-center gap-2">
        <button
          type="button"
          class="px-3.5 py-2 rounded-xl text-xs font-semibold bg-blue-600 text-white hover:bg-blue-700"
          @click="loadInstances()"
        >
          刷新授权台账
        </button>
        <button
          type="button"
          class="px-3.5 py-2 rounded-xl text-xs font-semibold bg-rose-600 text-white hover:bg-rose-700"
          @click="loadInstances('DEPOT_EAST')"
        >
          测试跨场站查城东(DEPOT_EAST)
        </button>
      </div>
    </div>

    <div v-if="records.length === 0" class="py-12 text-center text-sm text-slate-500">
      当前角色权限范围内暂无可展示工单（或正在加载）。
    </div>

    <div v-else class="grid grid-cols-1 gap-4">
      <div
        v-for="item in records"
        :key="item.instanceCode"
        class="p-5 rounded-2xl bg-white/90 border border-slate-200/80 shadow-sm space-y-3"
      >
        <div class="flex flex-wrap items-center justify-between gap-2">
          <div class="flex items-center gap-2 flex-wrap">
            <span class="text-xs font-mono px-2 py-0.5 rounded bg-slate-900 text-white">
              {{ item.instanceCode }}
            </span>
            <h3 class="font-bold text-slate-900">{{ item.title }}</h3>
            <span class="text-xs px-2 py-0.5 rounded-full bg-blue-50 text-blue-700 font-medium">
              {{ item.depotName }}
            </span>
            <span class="text-xs px-2 py-0.5 rounded-full bg-slate-100 text-slate-600">
              {{ item.sourceMode === 'HOSTED_LEDGER' ? '内置轻托管' : '外部连接器' }}
            </span>
          </div>
          <span class="text-xs font-semibold px-2.5 py-1 rounded-full bg-amber-100 text-amber-900">
            {{ item.status }} · {{ item.severity }}
          </span>
        </div>

        <!-- 经由后端 ViewProjectionService 裁剪后的可见字段 -->
        <div class="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-2.5 text-xs">
          <div
            v-for="(val, key) in item.properties"
            :key="key"
            class="p-2.5 rounded-xl bg-slate-50 border border-slate-200/60"
          >
            <div class="text-slate-400 font-mono text-[11px]">{{ key }}</div>
            <div class="text-slate-800 font-medium mt-0.5">{{ val }}</div>
          </div>
        </div>

        <!-- 后端动态绑定的授权按钮 -->
        <div class="flex flex-wrap items-center justify-between gap-2 pt-2 border-t border-slate-100">
          <span class="text-xs text-slate-500">
            责任人：{{ item.ownerId || '未指派' }} · 外部单号：{{ item.externalRefNo || '轻托管无外部单号' }}
          </span>
          <div class="flex flex-wrap gap-2">
            <span
              v-for="act in item.authorizedActions"
              :key="act"
              class="text-xs px-3 py-1 rounded-lg bg-blue-600/10 text-blue-700 font-semibold"
            >
              可执行：{{ act }}
            </span>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, watch } from 'vue'
import http, { extractIntercept, type ApiResponse } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

interface OntoRecord {
  instanceCode: string
  title: string
  status: string
  severity: string
  depotId: string
  depotName: string
  ownerId: string | null
  sourceMode: string
  externalRefNo: string | null
  properties: Record<string, unknown>
  authorizedActions: string[]
}

const auth = useAuthStore()
const records = ref<OntoRecord[]>([])

async function loadInstances(depotId?: string) {
  auth.setIntercept(null)
  try {
    const res = await http.get<ApiResponse<{ records: OntoRecord[] }>>('/ontology/instances', {
      params: { objectType: 'Incident', ...(depotId ? { depotId } : {}) }
    })
    records.value = res.data.data.records || []
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) {
      auth.setIntercept(intercept)
    }
  }
}

watch(
  () => auth.currentUser?.userCode,
  (code) => {
    if (code) loadInstances()
  },
  { immediate: true }
)
</script>

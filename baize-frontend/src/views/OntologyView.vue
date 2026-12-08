<template>
  <div class="glass-card p-6 space-y-4">
    <div>
      <h2 class="text-lg font-bold text-slate-900">白泽图 · 本体与双模数据编排台</h2>
      <p class="text-xs text-slate-500 mt-0.5">
        统一管理「内置轻托管（无数字化基层）」与「外部连接器（已有老系统）」双模适配器，未来平滑切换 ERP 零损耗继承
      </p>
    </div>

    <div class="grid grid-cols-1 md:grid-cols-3 gap-4">
      <div
        v-for="t in types"
        :key="t.typeCode"
        class="p-4 rounded-2xl bg-white/90 border border-slate-200 space-y-2"
      >
        <div class="flex items-center justify-between">
          <span class="font-bold text-slate-900">{{ t.typeName }}</span>
          <span class="text-[11px] font-mono px-2 py-0.5 rounded bg-blue-50 text-blue-700">
            {{ t.typeCode }}
          </span>
        </div>
        <div class="text-xs text-slate-500">行业域：{{ t.industryDomain }}</div>
        <div class="text-xs">
          适配模式：
          <span
            class="px-2 py-0.5 rounded-full font-semibold"
            :class="
              t.adapterMode === 'HOSTED_LEDGER'
                ? 'bg-emerald-100 text-emerald-800'
                : 'bg-indigo-100 text-indigo-800'
            "
          >
            {{ t.adapterMode === 'HOSTED_LEDGER' ? '内置轻托管 (JSONB)' : '外部连接器 (MockLegacy)' }}
          </span>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted } from 'vue'
import http, { type ApiResponse } from '@/api/http'

interface OntoType {
  typeCode: string
  typeName: string
  industryDomain: string
  adapterMode: string
  status: string
}

const types = ref<OntoType[]>([])

onMounted(async () => {
  const res = await http.get<ApiResponse<OntoType[]>>('/ontology/types')
  types.value = res.data.data || []
})
</script>

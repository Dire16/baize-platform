<template>
  <div class="glass-card p-6 space-y-4">
    <div class="flex items-center justify-between">
      <div>
        <h2 class="text-lg font-bold text-slate-900">审计复盘与越权拦截监控台</h2>
        <p class="text-xs text-slate-500 mt-0.5">
          实时读取 PostgreSQL `audit_event_log` 不可篡改审计账本，所有四维红牌拦截均自动留痕
        </p>
      </div>
      <button
        type="button"
        class="px-3.5 py-2 rounded-xl text-xs font-semibold bg-blue-600 text-white hover:bg-blue-700"
        @click="loadLogs"
      >
        刷新审计账本
      </button>
    </div>

    <div class="space-y-2.5">
      <div
        v-for="log in logs"
        :key="log.id"
        class="p-4 rounded-2xl border"
        :class="
          log.decisionResult === 'DENIED'
            ? 'bg-rose-50/80 border-rose-200'
            : 'bg-white/90 border-slate-200/80'
        "
      >
        <div class="flex flex-wrap items-center justify-between gap-2">
          <div class="flex items-center gap-2 flex-wrap">
            <span
              class="text-xs font-bold px-2.5 py-0.5 rounded-full"
              :class="
                log.decisionResult === 'DENIED'
                  ? 'bg-rose-600 text-white'
                  : 'bg-emerald-100 text-emerald-800'
              "
            >
              {{ log.decisionResult === 'DENIED' ? `红牌拦截 · ${log.denyCode}` : '放行留痕' }}
            </span>
            <span class="text-xs font-mono text-slate-500">{{ log.traceId }}</span>
            <span class="text-xs font-semibold text-slate-800">
              {{ log.operatorName }} ({{ log.operatorRole }})
            </span>
          </div>
          <span class="text-xs text-slate-400">{{ log.createdAt }}</span>
        </div>
        <p class="text-xs text-slate-700 mt-2 leading-relaxed">{{ log.detailMessage }}</p>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted } from 'vue'
import http, { extractIntercept, type ApiResponse } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

interface AuditLogItem {
  id: number
  traceId: string
  decisionResult: string
  denyCode: string | null
  operatorName: string
  operatorRole: string
  detailMessage: string
  createdAt: string
}

const auth = useAuthStore()
const logs = ref<AuditLogItem[]>([])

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

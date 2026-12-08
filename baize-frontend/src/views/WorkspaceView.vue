<template>
  <div class="space-y-4">
    <!-- 四维权限实时快照 -->
    <div class="glass-card p-6">
      <div class="flex flex-wrap items-center justify-between gap-2 mb-4">
        <div>
          <h2 class="text-lg font-bold text-slate-900">智能协同工作台 · 四维权限底座总览</h2>
          <p class="text-xs text-slate-500 mt-0.5">
            第 1 周验收面板：切换左侧 4 个预设角色，实时检验后端四维权限网关的硬隔离与红牌拦截效果
          </p>
        </div>
        <span class="text-xs px-3 py-1 rounded-full bg-blue-50 text-blue-700 font-medium">
          行级范围模式：{{ auth.currentUser?.rowScopeMode || '-' }}
        </span>
      </div>

      <div v-if="auth.currentUser" class="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-4 gap-3">
        <div class="p-4 rounded-2xl bg-slate-50/90 border border-slate-200/70">
          <div class="text-xs font-semibold text-blue-700">① 数据源权限</div>
          <div class="mt-2 flex flex-wrap gap-1.5">
            <span
              v-for="ds in auth.currentUser.allowedDatasources"
              :key="ds"
              class="text-[11px] px-2 py-0.5 rounded-md bg-white border border-slate-200 text-slate-700 font-mono"
            >
              {{ ds }}
            </span>
          </div>
        </div>

        <div class="p-4 rounded-2xl bg-slate-50/90 border border-slate-200/70">
          <div class="text-xs font-semibold text-emerald-700">② 行级 ABAC 场站域</div>
          <div class="mt-2 flex flex-wrap gap-1.5">
            <span
              v-for="d in auth.currentUser.allowedDepotIds"
              :key="d"
              class="text-[11px] px-2 py-0.5 rounded-md bg-white border border-slate-200 text-slate-700 font-mono"
            >
              {{ d }}
            </span>
          </div>
        </div>

        <div class="p-4 rounded-2xl bg-slate-50/90 border border-slate-200/70">
          <div class="text-xs font-semibold text-indigo-700">③ 知识库 KB-ACL</div>
          <div class="mt-2 flex flex-wrap gap-1.5">
            <span
              v-for="kb in auth.currentUser.allowedKbIds"
              :key="kb"
              class="text-[11px] px-2 py-0.5 rounded-md bg-white border border-slate-200 text-slate-700 font-mono"
            >
              {{ kb }}
            </span>
          </div>
        </div>

        <div class="p-4 rounded-2xl bg-slate-50/90 border border-slate-200/70">
          <div class="text-xs font-semibold text-amber-700">④ Action 写回与 SoD</div>
          <div class="mt-2 flex flex-wrap gap-1.5">
            <span
              v-for="act in auth.currentUser.allowedActions"
              :key="act"
              class="text-[11px] px-2 py-0.5 rounded-md bg-white border border-slate-200 text-slate-700 font-mono"
            >
              {{ act }}
            </span>
          </div>
        </div>
      </div>
    </div>

    <!-- 四维硬拦截一键演练台 -->
    <div class="glass-card p-6">
      <h3 class="text-base font-bold text-slate-900 mb-1">四维越权硬拦截 · 实时联调演练</h3>
      <p class="text-xs text-slate-500 mb-4">
        以下按钮全部直连 Spring Boot 3 后端接口，越权请求将触发真实 HTTP 403 红牌拦截并写入 PostgreSQL 审计账本 `audit_event_log`
      </p>

      <div class="grid grid-cols-1 md:grid-cols-2 gap-3">
        <button
          type="button"
          class="text-left p-4 rounded-2xl border border-slate-200 bg-white/80 hover:border-red-400 hover:shadow-md transition-all"
          @click="testCrossDepot"
        >
          <div class="text-sm font-semibold text-slate-900">防线 ②：尝试跨场站查询「城东场站」数据</div>
          <p class="text-xs text-slate-500 mt-1">
            GET /api/ontology/instances?depotId=DEPOT_EAST（张调度/李师傅触发 PERM_DEPOT_DENIED）
          </p>
        </button>

        <button
          type="button"
          class="text-left p-4 rounded-2xl border border-slate-200 bg-white/80 hover:border-red-400 hover:shadow-md transition-all"
          @click="testSecretKb"
        >
          <div class="text-sm font-semibold text-slate-900">防线 ③：尝试检索「财务与招采机密红线库」</div>
          <p class="text-xs text-slate-500 mt-1">
            GET /api/kb/search?kbId=KB_FIN_SECRET（未授权角色触发 KB_BUSINESS_AUTH_DENIED）
          </p>
        </button>

        <button
          type="button"
          class="text-left p-4 rounded-2xl border border-slate-200 bg-white/80 hover:border-red-400 hover:shadow-md transition-all"
          @click="testSodDispatch"
        >
          <div class="text-sm font-semibold text-slate-900">防线 ④：尝试执行一线故障派工写回</div>
          <p class="text-xs text-slate-500 mt-1">
            POST /api/actions/verify-execute（王主管触发 PERM_SOD_VIOLATION，李师傅触发 PERM_ACTION_DENIED）
          </p>
        </button>

        <button
          type="button"
          class="text-left p-4 rounded-2xl border border-slate-200 bg-white/80 hover:border-red-400 hover:shadow-md transition-all"
          @click="testProxyOaLeave"
        >
          <div class="text-sm font-semibold text-slate-900">防线 ④：尝试代他人（EMP_LI）提交 OA 请假</div>
          <p class="text-xs text-slate-500 mt-1">
            POST /api/actions/verify-execute（非本人提交触发 OA 本人校验拦截）
          </p>
        </button>
      </div>

      <div
        v-if="lastSuccessText"
        class="mt-4 p-3.5 rounded-xl bg-emerald-50 border border-emerald-200 text-emerald-900 text-xs font-medium"
      >
        {{ lastSuccessText }}
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import http, { extractIntercept, type ApiResponse } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const lastSuccessText = ref('')

async function runCheck(fn: () => Promise<string>) {
  auth.setIntercept(null)
  lastSuccessText.value = ''
  try {
    lastSuccessText.value = await fn()
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) {
      auth.setIntercept(intercept)
    }
  }
}

const testCrossDepot = () =>
  runCheck(async () => {
    const res = await http.get<ApiResponse<{ total: number }>>('/ontology/instances', {
      params: { objectType: 'Incident', depotId: 'DEPOT_EAST' }
    })
    return `放行通过：当前角色有权查看城东场站，共返回 ${res.data.data.total} 条记录。`
  })

const testSecretKb = () =>
  runCheck(async () => {
    const res = await http.get<ApiResponse<unknown[]>>('/kb/search', {
      params: { kbId: 'KB_FIN_SECRET' }
    })
    return `放行通过：当前角色已获财务机密库授权，返回 ${res.data.data.length} 条机密规章切片。`
  })

const testSodDispatch = () =>
  runCheck(async () => {
    const res = await http.post<ApiResponse<{ receiptNo?: string; traceId?: string }>>('/actions/verify-execute', {
      actionCode: 'ACTION_DISPATCH_WORKORDER',
      targetDepotId: 'DEPOT_WEST'
    })
    return `放行通过：二次鉴权校验成功，回执单号 ${res.data.data.receiptNo}（审计号 ${res.data.data.traceId}）。`
  })

const testProxyOaLeave = () =>
  runCheck(async () => {
    const res = await http.post<ApiResponse<{ externalRefNo?: string }>>('/actions/verify-execute', {
      actionCode: 'ACTION_OA_LEAVE',
      applicantCode: 'EMP_LI'
    })
    return `放行通过：OA 模拟写回成功，外部单号 ${res.data.data.externalRefNo}。`
  })
</script>

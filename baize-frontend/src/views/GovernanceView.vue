<template>
  <div class="flex flex-col gap-3 flex-1 min-h-0">
    <!-- Header with 2 Segmented Tabs (exact V1.4) -->
    <div class="glass-panel px-4 py-3 flex flex-wrap items-center justify-between gap-3 shrink-0">
      <div>
        <h2 class="text-[16px] font-semibold text-slate-900">权限治理与过程优化中心</h2>
        <p class="text-[12px] text-slate-500">
          前台按员工动态查看「数据域 + 业务知识库 + Action」 · L1 表单优化 / L2 能力缺口 / L3 企业过程改进（消等待）
        </p>
      </div>
      <div class="glass-segmented flex items-center text-[12.5px]">
        <button type="button" class="seg-btn px-3.5 py-1.5" :class="tab === 'iam' ? 'active' : 'text-slate-600'" @click="tab = 'iam'">
          四维权限矩阵
        </button>
        <button type="button" class="seg-btn px-3.5 py-1.5" :class="tab === 'opt' ? 'active' : 'text-slate-600'" @click="tab = 'opt'">
          L1-L3 过程改进审核台 ({{ pendingCount }})
        </button>
      </div>
    </div>

    <!-- Tab 1: 4D IAM Matrix -->
    <div v-if="tab === 'iam'" class="grid grid-cols-1 lg:grid-cols-12 gap-3 flex-1 min-h-0 overflow-y-auto">
      <div class="lg:col-span-4 glass-panel p-3.5 space-y-2">
        <div class="text-[12px] font-semibold text-slate-500 px-1">选择员工查看四维权限配置</div>
        <div
          v-for="u in auth.presetRoles"
          :key="u.userCode"
          class="glass-card glass-card-hover p-3 cursor-pointer"
          :class="selectedUserCode === u.userCode ? 'ring-2 ring-blue-500/40 bg-white' : ''"
          @click="selectedUserCode = u.userCode"
        >
          <div class="font-semibold text-slate-900">{{ u.displayName }} · {{ u.roleName }}</div>
          <div class="text-[11.5px] text-slate-500 mt-0.5">{{ u.companyName }} · {{ u.depotName }}</div>
          <div class="text-[11px] text-blue-600 mt-1">
            场站域：{{ u.allowedDepotIds.join('、') }} · 知识库：{{ u.allowedKbIds.length }} 项
          </div>
        </div>
      </div>

      <div v-if="selectedUser" class="lg:col-span-8 glass-panel p-5 space-y-3.5 overflow-y-auto">
        <div class="flex items-center justify-between pb-2.5 border-b border-slate-200/70">
          <div>
            <h3 class="text-[15.5px] font-semibold text-slate-900">
              {{ selectedUser.displayName }}（{{ selectedUser.roleName }}）· 四维权限策略详情
            </h3>
            <p class="text-[12px] text-slate-500">数据来源：PostgreSQL `sys_perm_policy` 实时同步至四维硬拦截器</p>
          </div>
          <span class="text-[11.5px] px-3 py-1 rounded-full bg-emerald-50 text-emerald-700 border border-emerald-200 font-medium">
            实时同步引擎
          </span>
        </div>

        <div class="glass-card p-3.5 space-y-2">
          <div class="text-[13px] font-semibold text-slate-800">1. ABAC 场站数据域授权（行级隔离模式：{{ selectedUser.rowScopeMode }}）</div>
          <div class="flex flex-wrap gap-2">
            <span v-for="d in selectedUser.allowedDepotIds" :key="d" class="px-3 py-1.5 rounded-[12px] bg-blue-50 text-blue-800 font-mono text-[12px]">
              {{ d }}
            </span>
          </div>
        </div>

        <div class="glass-card p-3.5 space-y-2 border-orange-200/70">
          <div class="flex items-center justify-between">
            <span class="text-[13px] font-semibold text-slate-800">2. 业务分类知识库使用授权（KB-ACL）</span>
            <span class="rule-inline-tag">知识权限隔离</span>
          </div>
          <div class="flex flex-wrap gap-2">
            <span v-for="kb in selectedUser.allowedKbIds" :key="kb" class="px-3 py-1.5 rounded-[12px] bg-orange-50 text-orange-800 font-mono text-[12px]">
              {{ kb }}
            </span>
          </div>
        </div>

        <div class="glass-card p-3.5 space-y-2">
          <div class="text-[13px] font-semibold text-slate-800">
            3. Action 受控写回操作授权 {{ selectedUser.sodReadonly ? '（SoD 监管只读生效中）' : '' }}
          </div>
          <div class="flex flex-wrap gap-2">
            <span v-for="act in selectedUser.allowedActions" :key="act" class="px-3 py-1.5 rounded-[12px] bg-slate-100 text-slate-800 font-mono text-[12px]">
              {{ act }}
            </span>
          </div>
        </div>
      </div>
    </div>

    <!-- Tab 2: L1-L3 Enterprise Process Improvement -->
    <div v-else class="flex-1 overflow-y-auto space-y-3 pb-2 pr-0.5">
      <div class="glass-panel p-4 space-y-3">
        <div class="flex flex-wrap items-center justify-between gap-2">
          <div>
            <div class="flex items-center gap-2">
              <span class="text-[11px] font-bold px-2.5 py-0.5 rounded-full bg-indigo-600 text-white">L3 企业过程改进引擎</span>
              <h3 class="text-[15px] font-semibold text-slate-900">消除节点排队空转等待 · 压缩端到端总周期</h3>
            </div>
            <p class="text-[12px] text-slate-500 mt-0.5">
              以下方案仅供演示。确认结果只保留在本次页面会话中，实际耗时请在审计复盘中查看。
            </p>
          </div>
          <button
            type="button"
            class="glass-pill px-3.5 py-1.5 text-[12px] font-medium text-blue-700 hover:bg-blue-50"
            @click="router.push('/audit?tab=time')"
          >
            查看流程耗时 X 光对比 →
          </button>
        </div>

        <div class="grid grid-cols-1 lg:grid-cols-3 gap-3">
          <div
            v-for="p in auth.processImprovements"
            :key="p.id"
            class="p-4 flex flex-col justify-between gap-3"
            :class="p.status === 'applied' ? 'glass-success' : 'glass-sim-best'"
          >
            <div class="space-y-2">
              <div class="flex items-center justify-between gap-2">
                <span
                  class="text-[11px] font-bold px-2.5 py-0.5 rounded-full text-white"
                  :class="p.status === 'applied' ? 'bg-emerald-600' : 'bg-blue-600'"
                >
                  {{ p.tag }}
                </span>
                <span class="font-mono text-[11px] text-slate-400">{{ p.id }}</span>
              </div>
              <h4 class="text-[13.5px] font-semibold text-slate-900 leading-snug">{{ p.title }}</h4>
              <p class="text-[11.5px] text-slate-600 leading-relaxed">{{ p.bottleneck }}</p>
              <div class="rounded-[10px] bg-white/90 border border-slate-200/70 px-2.5 py-1.5 text-[11.5px] font-medium text-emerald-800">
                预期提速：{{ p.effect }}
              </div>
            </div>
            <div class="pt-1 flex justify-end">
              <span v-if="p.status === 'applied'" class="text-[12px] font-semibold text-emerald-700">
                已演示确认，实际流程保持原样
              </span>
              <button
                v-else
                type="button"
                class="apple-btn-primary px-4 py-1.5 text-[12px] font-medium"
                @click="auth.applyProcessImprovement(p.id)"
              >
                模拟确认改进方案
              </button>
            </div>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, watch } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()

const tab = ref<'iam' | 'opt'>(useRoute().query.tab==='opt'?'opt':'iam')
const selectedUserCode = ref('EMP_ZHANG')

const selectedUser = computed(
  () => auth.presetRoles.find((u) => u.userCode === selectedUserCode.value) || auth.presetRoles[0] || null
)

const pendingCount = computed(() => auth.processImprovements.filter((p) => p.status === 'pending').length)

watch(
  () => auth.presetRoles.length,
  (len) => {
    if (len > 0 && !selectedUser.value) {
      selectedUserCode.value = auth.presetRoles[0].userCode
    }
  }
)
</script>

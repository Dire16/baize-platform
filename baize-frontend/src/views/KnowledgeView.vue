<template>
  <div class="flex flex-col gap-3 flex-1 min-h-0">
    <!-- Header with Category Segmented Filter -->
    <div class="glass-panel p-4 flex flex-wrap items-center justify-between gap-3 shrink-0">
      <div>
        <div class="flex items-center gap-2">
          <h2 class="text-[16px] font-semibold text-slate-900">分类业务知识库与强制规章 Rules</h2>
          <span class="rule-badge">⚖️ 规章红线引擎</span>
        </div>
        <p class="text-[12px] text-slate-500 mt-0.5">
          按业务分类授权隔离 · 配置适用场景供智能体自主路由 · 规章制度编译为可执行 Rules 并带特殊记号提醒
        </p>
      </div>
      <div class="glass-segmented flex items-center text-[12px] overflow-x-auto max-w-full">
        <button
          v-for="cat in categories"
          :key="cat.key"
          type="button"
          class="seg-btn px-3 py-1.5 whitespace-nowrap"
          :class="selectedCat === cat.key ? 'active' : 'text-slate-600'"
          @click="selectedCat = cat.key"
        >
          {{ cat.label }}
        </button>
      </div>
    </div>

    <!-- 2-Column KB Cards Grid (exact V1.4 style) -->
    <div class="grid grid-cols-1 lg:grid-cols-2 gap-3.5 flex-1 overflow-y-auto pb-2 pr-0.5">
      <div
        v-for="kb in filteredCatalog"
        :key="kb.kbId"
        class="flex flex-col justify-between gap-3 p-4"
        :class="[
          kb.docType === 'RULES' && kb.authorized ? 'glass-rule' : 'glass-card',
          !kb.authorized ? 'opacity-85 bg-slate-100/70' : ''
        ]"
      >
        <div class="space-y-2.5">
          <div class="flex flex-wrap items-start justify-between gap-2">
            <div>
              <div class="flex flex-wrap items-center gap-1.5 mb-1">
                <span class="text-[11px] font-semibold px-2.5 py-0.5 rounded-full bg-white/90 border border-slate-200/80 text-slate-700">
                  编码：{{ kb.kbId }}
                </span>
                <span v-if="kb.docType === 'RULES'" class="rule-badge">⚖️ 强制规章库 · RULES</span>
                <span v-else class="text-[11px] font-semibold px-2.5 py-0.5 rounded-full bg-blue-50 text-blue-700 border border-blue-200">
                  📘 参考技术手册
                </span>
              </div>
              <h3 class="text-[15px] font-semibold text-slate-900">{{ kb.kbName }}</h3>
            </div>
            <span
              v-if="kb.authorized"
              class="text-[11px] font-semibold px-2.5 py-1 rounded-full bg-emerald-50 text-emerald-700 border border-emerald-200"
            >
              ✓ 已授权使用
            </span>
            <span
              v-else
              class="text-[11px] font-semibold px-2.5 py-1 rounded-full bg-red-50 text-red-700 border border-red-200"
            >
              🔒 未授权（检索隔离）
            </span>
          </div>

          <div class="rounded-[13px] bg-white/80 border border-white p-2.5 text-[12px] text-slate-600">
            <span class="text-[11px] font-semibold text-blue-700 block mb-0.5">🧭 智能体自主路由适用场景配置</span>
            {{ kb.sceneDescription }}
          </div>

          <!-- Bound Compiled Rules for this KB -->
          <div v-if="kb.authorized && rulesForKb(kb.kbId).length > 0" class="space-y-2">
            <div
              v-for="r in rulesForKb(kb.kbId)"
              :key="r.ruleCode"
              class="rounded-[12px] bg-white/90 hover:bg-white border border-orange-200/80 p-2.5 cursor-pointer transition space-y-1"
              @click="activeRule = r"
            >
              <div class="flex items-center justify-between gap-2">
                <span class="font-semibold text-[12.5px] text-slate-900 flex items-center gap-1.5">
                  <span class="rule-inline-tag">⚖️ {{ r.ruleCode }}</span>
                  {{ r.ruleName }}
                </span>
                <span class="text-[11px] text-orange-700 font-medium">原文与SpEL ↗</span>
              </div>
              <div class="text-[11.5px] text-slate-500 line-clamp-2">{{ r.originalText }}</div>
            </div>
          </div>

          <div
            v-else-if="!kb.authorized"
            class="rounded-[12px] bg-white/60 border border-dashed border-slate-300 p-4 text-center space-y-1.5"
          >
            <div class="text-[12.5px] font-semibold text-slate-600">
              🔒 当前岗位（{{ auth.currentUser?.roleName }}）无权查阅该业务知识库明细
            </div>
            <div class="text-[11.5px] text-slate-400">
              点击下方测试按钮将触发后端 KB-ACL 硬拦截并返回 403 红牌留痕。
            </div>
          </div>
        </div>

        <div class="flex flex-wrap items-center justify-between gap-2 pt-2 border-t border-slate-200/60 text-[11.5px] text-slate-500">
          <span>密级：{{ kb.securityLevel }}</span>
          <button
            type="button"
            class="glass-pill px-3 py-1 text-[11.5px] font-medium transition"
            :class="kb.authorized ? 'text-blue-700 hover:bg-blue-50' : 'text-red-700 hover:bg-red-50 border-red-200'"
            @click="testSearchKb(kb.kbId)"
          >
            {{ kb.authorized ? '调用后端检索验证 →' : '🔒 测试越权检索拦截 →' }}
          </button>
        </div>
      </div>
    </div>

    <!-- Rule Original Text & SpEL Slide-Over Drawer -->
    <div v-if="activeRule" class="fixed inset-0 modal-scrim z-50" @click="activeRule = null"></div>
    <aside
      v-if="activeRule"
      class="fixed top-3 right-3 bottom-3 w-[460px] max-w-[92vw] glass-modal z-50 p-5 flex flex-col animate-in"
    >
      <div class="flex items-center justify-between pb-3 border-b border-slate-200/80">
        <div>
          <span class="text-[11px] font-semibold text-orange-600 uppercase tracking-wide">强制规章双态溯源</span>
          <h3 class="text-[15.5px] font-semibold text-slate-900">⚖️ {{ activeRule.ruleCode }} · {{ activeRule.ruleName }}</h3>
        </div>
        <button
          type="button"
          class="w-8 h-8 rounded-full bg-slate-100 hover:bg-slate-200 border border-slate-200 flex items-center justify-center text-slate-600 font-semibold"
          @click="activeRule = null"
        >
          ✕
        </button>
      </div>
      <div class="flex-1 overflow-y-auto py-4 space-y-4 text-[13px] text-slate-800">
        <div class="rounded-[14px] bg-orange-50 border border-orange-200 p-3.5 space-y-1.5">
          <div class="text-[11.5px] font-semibold text-orange-800">红头文件原文出处：{{ activeRule.docRefNo }}</div>
          <p class="text-[13px] text-slate-800 leading-relaxed">{{ activeRule.originalText }}</p>
        </div>
        <div class="space-y-1.5">
          <div class="text-[12px] font-semibold text-slate-700">编译后的 Java SpEL 沙箱执行表达式</div>
          <pre class="rounded-[14px] bg-slate-900 text-amber-200 p-3.5 font-mono text-[12px] whitespace-pre-wrap">{{ activeRule.spelExpression }}</pre>
        </div>
        <div class="rounded-[12px] bg-slate-50 border border-slate-200 p-3 text-[12px] space-y-1">
          <div><strong>强制级别：</strong>{{ activeRule.enforcementLevel }}</div>
          <div><strong>绑定 Action：</strong><code>{{ activeRule.boundActionCode }}</code></div>
          <div><strong>拦回提示：</strong>{{ activeRule.violationMessage }}</div>
        </div>
      </div>
    </aside>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, watch } from 'vue'
import http, { extractIntercept, type ApiResponse } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

interface KbItem {
  kbId: string
  kbName: string
  docType: string
  sceneDescription: string
  securityLevel: string
  authorized: boolean
}

interface RuleItem {
  ruleCode: string
  ruleName: string
  kbId: string
  docRefNo: string
  originalText: string
  spelExpression: string
  enforcementLevel: string
  boundActionCode: string
  violationMessage: string
}

const auth = useAuthStore()
const catalog = ref<KbItem[]>([])
const rules = ref<RuleItem[]>([])
const selectedCat = ref('ALL')
const activeRule = ref<RuleItem | null>(null)

const categories = [
  { key: 'ALL', label: '全部业务分类' },
  { key: 'KB_BUS_SAFE', label: '公交运营' },
  { key: 'KB_OA_HR', label: '综合OA与人事' },
  { key: 'KB_MAINT_SOP', label: '机务维保' },
  { key: 'KB_WATER_OPS', label: '水务泵站' },
  { key: 'KB_FIN_SECRET', label: '财务与招采' }
]

const filteredCatalog = computed(() =>
  selectedCat.value === 'ALL' ? catalog.value : catalog.value.filter((k) => k.kbId === selectedCat.value)
)

function rulesForKb(kbId: string) {
  return rules.value.filter((r) => r.kbId === kbId)
}

async function loadAll() {
  try {
    const [catRes, ruleRes] = await Promise.all([
      http.get<ApiResponse<KbItem[]>>('/kb/catalog'),
      http.get<ApiResponse<RuleItem[]>>('/rules')
    ])
    catalog.value = catRes.data.data || []
    rules.value = ruleRes.data.data || []
  } catch {
    // ignore
  }
}

async function testSearchKb(kbId: string) {
  try {
    const res = await http.get<ApiResponse<{ docTitle: string }[]>>('/kb/search', { params: { kbId } })
    const count = res.data.data?.length || 0
    auth.showToast(`KB-ACL 鉴权通过：已检索到 ${count} 条切片（${res.data.data?.[0]?.docTitle || ''}）`, 'success')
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
    if (code) loadAll()
  },
  { immediate: true }
)
</script>

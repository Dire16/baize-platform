<template>
  <div class="space-y-4">
    <!-- 分类知识库 KB-ACL 目录 -->
    <div class="glass-card p-6">
      <h2 class="text-lg font-bold text-slate-900">业务分类知识库 · KB-ACL 硬隔离</h2>
      <p class="text-xs text-slate-500 mt-0.5 mb-4">
        点击任意知识库发起后端检索；未授权知识库（如财务与招采机密库）将由网关直接红牌拦截
      </p>

      <div class="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-3">
        <button
          v-for="kb in catalog"
          :key="kb.kbId"
          type="button"
          class="text-left p-4 rounded-2xl border transition-all"
          :class="
            kb.authorized
              ? 'bg-white/90 border-slate-200 hover:border-blue-500 hover:shadow-md'
              : 'bg-rose-50/70 border-rose-200 hover:border-rose-500'
          "
          @click="searchKb(kb.kbId)"
        >
          <div class="flex items-center justify-between gap-2">
            <span class="font-bold text-sm text-slate-900">{{ kb.kbName }}</span>
            <span
              class="text-[11px] px-2 py-0.5 rounded-full font-semibold"
              :class="kb.authorized ? 'bg-emerald-100 text-emerald-800' : 'bg-rose-600 text-white'"
            >
              {{ kb.authorized ? '已授权' : '未授权·点此测拦截' }}
            </span>
          </div>
          <p class="text-xs text-slate-600 mt-2 leading-relaxed">{{ kb.sceneDescription }}</p>
          <div class="mt-2 text-[11px] font-mono text-slate-400">{{ kb.kbId }} · {{ kb.docType }}</div>
        </button>
      </div>

      <div v-if="chunks.length > 0" class="mt-5 space-y-2.5">
        <div class="text-xs font-bold text-slate-700">检索命中内容（已通过 KB-ACL 鉴权）：</div>
        <div
          v-for="c in chunks"
          :key="c.chunkCode"
          class="p-4 rounded-2xl bg-blue-50/70 border border-blue-200/70 space-y-1.5"
        >
          <div class="flex items-center gap-2 flex-wrap">
            <span v-if="c.docType === 'RULES'" class="rule-badge">⚖️ 必须遵守 · 规章 RULES</span>
            <span v-else class="text-xs px-2 py-0.5 rounded-full bg-blue-600 text-white font-semibold">
              📘 参考手册 SOP
            </span>
            <span class="font-bold text-sm text-slate-900">{{ c.docTitle }}</span>
            <span class="text-xs text-slate-500">{{ c.docRefNo }}</span>
          </div>
          <p class="text-xs text-slate-700 leading-relaxed">{{ c.content }}</p>
        </div>
      </div>
    </div>

    <!-- 已编译强制规章 RULES -->
    <div class="glass-card p-6">
      <h3 class="text-base font-bold text-slate-900 mb-3">⚖️ 已编译强制规章 RULES（原文 + Java SpEL 双态存储）</h3>
      <div class="space-y-3">
        <div
          v-for="r in rules"
          :key="r.ruleCode"
          class="p-4 rounded-2xl bg-white/90 border border-orange-200 space-y-1.5"
        >
          <div class="flex items-center gap-2 flex-wrap">
            <span class="rule-badge">⚖️ {{ r.ruleCode }}</span>
            <span class="font-bold text-sm text-slate-900">{{ r.ruleName }}</span>
            <span class="text-xs text-slate-500">{{ r.docRefNo }}</span>
          </div>
          <p class="text-xs text-slate-700">{{ r.originalText }}</p>
          <div class="text-xs font-mono bg-slate-900 text-amber-300 px-3 py-2 rounded-xl overflow-x-auto">
            SpEL: {{ r.spelExpression }}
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

interface KbItem {
  kbId: string
  kbName: string
  docType: string
  sceneDescription: string
  authorized: boolean
}

interface KbChunk {
  chunkCode: string
  docType: string
  docTitle: string
  docRefNo: string
  content: string
}

interface RuleItem {
  ruleCode: string
  ruleName: string
  docRefNo: string
  originalText: string
  spelExpression: string
}

const auth = useAuthStore()
const catalog = ref<KbItem[]>([])
const chunks = ref<KbChunk[]>([])
const rules = ref<RuleItem[]>([])

async function loadAll() {
  chunks.value = []
  const [catRes, ruleRes] = await Promise.all([
    http.get<ApiResponse<KbItem[]>>('/kb/catalog'),
    http.get<ApiResponse<RuleItem[]>>('/rules')
  ])
  catalog.value = catRes.data.data || []
  rules.value = ruleRes.data.data || []
}

async function searchKb(kbId: string) {
  auth.setIntercept(null)
  chunks.value = []
  try {
    const res = await http.get<ApiResponse<KbChunk[]>>('/kb/search', { params: { kbId } })
    chunks.value = res.data.data || []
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

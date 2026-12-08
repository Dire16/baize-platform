<template>
  <div class="glass-card p-6 space-y-4">
    <div>
      <h2 class="text-lg font-bold text-slate-900">萃取工作台（仅数智配置管理员可见）</h2>
      <p class="text-xs text-slate-500 mt-0.5">
        面向一线实施与配置人员，支持导入访谈录音、红头文件 PDF、老系统表结构与基层 Excel 台账，生成四合一草稿并测算新规影响面
      </p>
    </div>

    <div class="space-y-3">
      <div
        v-for="d in drafts"
        :key="d.draftCode"
        class="p-4 rounded-2xl bg-white/90 border border-slate-200 space-y-2"
      >
        <div class="flex items-center justify-between gap-2 flex-wrap">
          <div class="flex items-center gap-2">
            <span class="text-xs font-mono px-2 py-0.5 rounded bg-slate-900 text-white">{{ d.draftCode }}</span>
            <span class="font-bold text-sm text-slate-900">{{ d.draftTitle }}</span>
          </div>
          <span class="text-xs px-2.5 py-0.5 rounded-full bg-amber-100 text-amber-900 font-semibold">
            {{ d.status }} · {{ d.industryDomain }}
          </span>
        </div>
        <div class="text-xs text-slate-600 font-mono bg-slate-50 p-2.5 rounded-xl">
          调研素材：{{ d.sourceMaterials }}
        </div>
        <div class="text-xs text-blue-700 font-mono bg-blue-50/70 p-2.5 rounded-xl">
          影响面测算：{{ d.impactScanResult }}
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted } from 'vue'
import http, { extractIntercept, type ApiResponse } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

interface DraftItem {
  draftCode: string
  draftTitle: string
  industryDomain: string
  sourceMaterials: string
  impactScanResult: string
  status: string
}

const auth = useAuthStore()
const drafts = ref<DraftItem[]>([])

onMounted(async () => {
  try {
    const res = await http.get<ApiResponse<DraftItem[]>>('/extraction/drafts')
    drafts.value = res.data.data || []
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) auth.setIntercept(intercept)
  }
})
</script>

<template>
  <div class="rounded-[10px] border border-slate-200 bg-white overflow-hidden">
    <!-- Optional 4-Step Inline Progress Strip while running -->
    <div v-if="running && stages.length > 0" class="px-3.5 py-2.5 border-b border-slate-100 bg-white space-y-2">
      <div class="flex items-center justify-between gap-2">
        <div class="flex items-center gap-2 min-w-0">
          <span class="w-2 h-2 rounded-full bg-blue-600 animate-pulse shrink-0"></span>
          <span class="text-[12.5px] font-semibold text-slate-900 truncate">
            {{ stageLabel || `${modelLabel} 正在推理` }}
          </span>
        </div>
        <div class="flex items-center gap-2 shrink-0">
          <span class="bz-tag tabular text-[11px]">{{ modelLabel }} · {{ elapsedSec }}s</span>
          <button
            v-if="cancellable"
            type="button"
            class="bz-btn-ghost h-6 px-2 text-[11px] text-slate-500"
            @click="$emit('cancel')"
          >
            取消
          </button>
        </div>
      </div>

      <div
        class="grid gap-1.5"
        :style="{ gridTemplateColumns: `repeat(${stages.length}, minmax(0, 1fr))` }"
      >
        <div
          v-for="(st, idx) in stages"
          :key="st.key"
          class="rounded-md border px-2 py-1 flex items-center gap-1.5 text-[11px] transition"
          :class="
            stageState(idx) === 'done'
              ? 'bg-emerald-50/60 border-emerald-200 text-emerald-800'
              : stageState(idx) === 'active'
                ? 'bg-blue-50 border-blue-200 text-blue-700 font-medium'
                : 'bg-slate-50 border-slate-200 text-slate-400'
          "
        >
          <span
            class="w-1.5 h-1.5 rounded-full shrink-0"
            :class="
              stageState(idx) === 'done'
                ? 'bg-emerald-500'
                : stageState(idx) === 'active'
                  ? 'bg-blue-600 animate-pulse'
                  : 'bg-slate-300'
            "
          ></span>
          <span class="truncate">{{ st.label }}</span>
        </div>
      </div>
    </div>

    <!-- Collapsible Reasoning Header (mirrors ExtractionView LatticeLoader + Codex/Antigravity fold) -->
    <button
      type="button"
      class="w-full px-3.5 py-2 bg-slate-50/60 hover:bg-slate-100/70 transition flex items-center justify-between gap-2.5 text-left"
      @click="expanded = !expanded"
    >
      <div class="flex items-center gap-2 min-w-0 flex-1">
        <template v-if="running">
          <LatticeLoader
            :status="loaderStatus"
            :label="isPrepareStage ? '连接推理流' : '模型思考中'"
            done-label="已完成思考"
            error-label="思考中断"
            pattern="orbit"
            :grid="3"
            shape="round"
            color="#1d4ed8"
            done-color="#10b981"
            error-color="#ef4444"
            :cell-size="4"
            :gap="2"
            :font-size="12"
            :step="90"
            :idle-opacity="0.18"
            :glow="true"
            glow-color="rgba(29, 78, 216, 0.28)"
            :show-timer="true"
            class-name="text-slate-900 shrink-0"
          />
        </template>
        <template v-else>
          <span class="w-1.5 h-1.5 rounded-full bg-emerald-500 shrink-0"></span>
          <span class="text-[12px] font-medium text-slate-800 shrink-0">思考过程</span>
          <span v-if="modelLabel" class="bz-tag text-[10.5px] shrink-0">
            {{ modelLabel }}<template v-if="elapsedMs"> · {{ (elapsedMs / 1000).toFixed(1) }}s</template>
          </span>
        </template>

        <span
          v-if="!expanded && thought.latestLine"
          class="text-[11.5px] text-slate-500 truncate min-w-0 flex-1"
          :title="thought.latestLine"
        >
          · {{ thought.latestLine }}
        </span>
      </div>

      <div class="flex items-center gap-2 shrink-0 text-[11px] text-slate-400">
        <span v-if="thought.highlights.length > 0" class="tabular">
          {{ thought.highlights.length }} 条要点
        </span>
        <span v-else-if="reasoning.length > 0" class="tabular">
          {{ reasoning.length }} 字
        </span>
        <span class="inline-flex items-center gap-0.5 text-slate-500 font-medium">
          <span>{{ expanded ? '收起' : '展开' }}</span>
          <svg
            class="w-3.5 h-3.5 transition-transform duration-150"
            :class="expanded ? 'rotate-180' : ''"
            fill="none"
            viewBox="0 0 24 24"
            stroke="currentColor"
            stroke-width="2"
          >
            <path stroke-linecap="round" stroke-linejoin="round" d="M19 9l-7 7-7-7" />
          </svg>
        </span>
      </div>
    </button>

    <!-- Slim 1-line Live Peek while THINKING and collapsed -->
    <div
      v-if="running && !expanded && isThinkingOrPrepare"
      class="px-3.5 py-2 border-t border-slate-100 bg-white text-[11.5px] text-slate-600 flex items-center justify-between gap-2"
    >
      <div class="truncate min-w-0 flex-1">
        <template v-if="thought.latestLine">
          {{ thought.latestLine }}
          <span class="inline-block w-1.5 h-3 bg-blue-600 ml-1 align-middle animate-pulse"></span>
        </template>
        <span v-else class="text-slate-400">
          正在连接 {{ modelLabel }} 并建立推理流...
        </span>
      </div>
      <span v-if="thought.foldedCount > 0" class="text-[10.5px] text-slate-400 shrink-0 tabular">
        已折叠 {{ thought.foldedCount }} 条冗余细节
      </span>
    </div>

    <!-- Expanded Structured Thinking Highlights + Optional Raw Reasoning Fold -->
    <div
      v-if="expanded"
      ref="boxRef"
      class="px-3.5 py-2.5 max-h-[240px] overflow-y-auto border-t border-slate-100 border-l-2 border-l-blue-600 bg-slate-50/70 space-y-2"
    >
      <ul v-if="thought.highlights.length > 0" class="space-y-1 text-[12px] text-slate-700 leading-relaxed">
        <li
          v-for="(item, idx) in thought.highlights"
          :key="idx"
          class="flex items-start gap-1.5"
        >
          <span class="text-blue-600 mt-0.5 shrink-0">•</span>
          <span class="min-w-0 break-words">{{ item }}</span>
        </li>
      </ul>
      <div v-else-if="running" class="text-[12px] text-slate-400 py-0.5">
        正在连接 {{ modelLabel }} 并建立推理流...
      </div>
      <div v-else class="text-[12px] text-slate-400 py-0.5">
        本次调用未返回显式思考链文本
      </div>

      <div v-if="reasoning && thought.hasMoreRaw" class="pt-1.5 border-t border-slate-200/70">
        <button
          type="button"
          class="text-[11px] text-slate-500 hover:text-blue-700"
          @click="showRaw = !showRaw"
        >
          {{
            showRaw
              ? '收起原始推理全文'
              : `展开被折叠的原始推理（${reasoning.length} 字）`
          }}
        </button>
        <div
          v-if="showRaw"
          class="mt-1.5 p-2.5 rounded-md bg-white border border-slate-200 text-[11px] text-slate-500 leading-relaxed whitespace-pre-wrap max-h-40 overflow-y-auto"
        >
          {{ reasoning }}
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import LatticeLoader from '@/components/LatticeLoader.vue'
import { distillReasoning, modelDisplayName } from '@/utils/reasoning'

export interface ThinkingStage {
  key: string
  label: string
}

const props = withDefaults(
  defineProps<{
    running: boolean
    stage?: string
    stageLabel?: string
    stages?: ThinkingStage[]
    reasoning: string
    model?: string
    elapsedSec?: number
    elapsedMs?: number
    cancellable?: boolean
    defaultExpanded?: boolean
  }>(),
  {
    stage: '',
    stageLabel: '',
    stages: () => [],
    model: '',
    elapsedSec: 0,
    elapsedMs: 0,
    cancellable: true,
    defaultExpanded: false
  }
)

defineEmits<{
  (e: 'cancel'): void
}>()

const expanded = ref(props.defaultExpanded)
const showRaw = ref(false)
const boxRef = ref<HTMLElement | null>(null)

const thought = computed(() => distillReasoning(props.reasoning))
const modelLabel = computed(() => modelDisplayName(props.model))

const isPrepareStage = computed(() => props.stage === 'PREPARE' || props.stage === 'PARSING')
const isThinkingOrPrepare = computed(
  () => props.stage === 'PREPARE' || props.stage === 'PARSING' || props.stage === 'THINKING'
)

const loaderStatus = computed<'working' | 'done'>(() => {
  if (!props.running) return 'done'
  return isThinkingOrPrepare.value ? 'working' : 'done'
})

function stageState(idx: number): 'done' | 'active' | 'pending' {
  const curIdx = props.stages.findIndex((s) => s.key === props.stage)
  if (curIdx < 0) return idx === 0 ? 'active' : 'pending'
  if (idx < curIdx) return 'done'
  if (idx === curIdx) return 'active'
  return 'pending'
}

watch(
  () => props.reasoning,
  () => {
    if (expanded.value && boxRef.value) {
      nextTick(() => {
        if (boxRef.value) boxRef.value.scrollTop = boxRef.value.scrollHeight
      })
    }
  }
)

watch(
  () => props.stage,
  (st) => {
    if (st === 'GENERATING' || st === 'VERIFYING' || st === 'DONE') {
      expanded.value = false
      showRaw.value = false
    }
  }
)
</script>

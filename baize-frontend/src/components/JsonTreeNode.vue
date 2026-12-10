<template>
  <div class="font-mono text-[12px] leading-6 select-text">
    <!-- Object or Array Node -->
    <template v-if="isExpandable">
      <div
        class="flex items-start gap-1 rounded px-1 -mx-1 hover:bg-white/10 cursor-pointer"
        @click="expanded = !expanded"
      >
        <span class="w-4 text-center text-slate-400 shrink-0 select-none">
          {{ expanded ? '▾' : '▸' }}
        </span>
        <span v-if="nodeKey !== undefined" class="text-sky-300 shrink-0">"{{ nodeKey }}"<span class="text-slate-400">: </span></span>
        <span class="text-slate-300">{{ isArray ? '[' : '{' }}</span>
        <template v-if="!expanded">
          <span class="text-[11px] px-1.5 py-0.2 rounded bg-slate-700/90 text-amber-200 mx-1">
            {{ isArray ? `${entries.length} 项` : `${entries.length} 个字段` }}
          </span>
          <span class="text-slate-300">{{ isArray ? ']' : '}' }}</span>
          <span v-if="!isLast" class="text-slate-500">,</span>
        </template>
        <span v-else class="text-[10.5px] text-slate-500 ml-1 select-none">
          // {{ isArray ? `${entries.length} items` : `${entries.length} keys` }}
        </span>
      </div>

      <div v-if="expanded" class="pl-5 border-l border-slate-700/80 ml-1.5">
        <JsonTreeNode
          v-for="(entry, idx) in entries"
          :key="entry.key"
          :node-key="isArray ? undefined : entry.key"
          :value="entry.val"
          :is-last="idx === entries.length - 1"
          :depth="depth + 1"
          :control-action="controlAction"
          :control-seq="controlSeq"
        />
        <div class="text-slate-300 pl-0.5">
          {{ isArray ? ']' : '}' }}<span v-if="!isLast" class="text-slate-500">,</span>
        </div>
      </div>
    </template>

    <!-- Primitive Node (with collapsible long strings) -->
    <template v-else>
      <div class="flex items-start gap-1 pl-5">
        <span v-if="nodeKey !== undefined" class="text-sky-300 shrink-0">"{{ nodeKey }}"<span class="text-slate-400">: </span></span>

        <!-- String (collapsible if > 60 chars) -->
        <template v-if="typeof value === 'string'">
          <span class="text-emerald-300 break-all">
            "{{ stringExpanded || value.length <= 60 ? value : value.slice(0, 60) + '…' }}"
          </span>
          <button
            v-if="value.length > 60"
            type="button"
            class="ml-1 text-[10px] px-1.5 py-0.2 rounded bg-slate-700 hover:bg-slate-600 text-sky-200 shrink-0"
            @click.stop="stringExpanded = !stringExpanded"
          >
            {{ stringExpanded ? '收起文本' : `展开(${value.length}字)` }}
          </button>
          <span v-if="!isLast" class="text-slate-500">,</span>
        </template>

        <!-- Number -->
        <template v-else-if="typeof value === 'number'">
          <span class="text-amber-300">{{ value }}</span><span v-if="!isLast" class="text-slate-500">,</span>
        </template>

        <!-- Boolean -->
        <template v-else-if="typeof value === 'boolean'">
          <span class="text-purple-300">{{ value }}</span><span v-if="!isLast" class="text-slate-500">,</span>
        </template>

        <!-- Null -->
        <template v-else>
          <span class="text-rose-300">null</span><span v-if="!isLast" class="text-slate-500">,</span>
        </template>
      </div>
    </template>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, watch } from 'vue'

defineOptions({ name: 'JsonTreeNode' })

const props = withDefaults(
  defineProps<{
    nodeKey?: string
    value: unknown
    isLast?: boolean
    depth?: number
    controlAction?: 'expand' | 'collapse' | null
    controlSeq?: number
  }>(),
  {
    isLast: true,
    depth: 0,
    controlAction: null,
    controlSeq: 0
  }
)

const isArray = computed(() => Array.isArray(props.value))
const isObject = computed(() => props.value !== null && typeof props.value === 'object' && !Array.isArray(props.value))
const isExpandable = computed(() => isArray.value || isObject.value)

const entries = computed(() => {
  if (isArray.value) {
    return (props.value as unknown[]).map((val, idx) => ({ key: String(idx), val }))
  }
  if (isObject.value) {
    return Object.entries(props.value as Record<string, unknown>).map(([key, val]) => ({ key, val }))
  }
  return []
})

const expanded = ref(props.depth < 2)
const stringExpanded = ref(false)

watch(
  () => props.controlSeq,
  () => {
    if (props.controlAction === 'expand') {
      expanded.value = true
      stringExpanded.value = true
    } else if (props.controlAction === 'collapse') {
      expanded.value = props.depth === 0
      stringExpanded.value = false
    }
  }
)
</script>

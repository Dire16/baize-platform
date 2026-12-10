<template>
  <div class="relative">
    <button
      type="button"
      class="bz-input w-full h-9 px-3 text-left text-[12.5px] flex items-center justify-between gap-2"
      @click="open = !open"
    >
      <span class="truncate" :class="selectedLabel ? 'text-slate-900' : 'text-slate-400'">
        {{ selectedLabel || placeholder }}
      </span>
      <svg
        class="w-3.5 h-3.5 text-slate-400 shrink-0 transition-transform"
        :class="open ? 'rotate-180' : ''"
        fill="none"
        viewBox="0 0 24 24"
        stroke="currentColor"
        stroke-width="2"
      >
        <path stroke-linecap="round" stroke-linejoin="round" d="M19 9l-7 7-7-7" />
      </svg>
    </button>

    <div v-if="open" class="fixed inset-0 z-40" @click="open = false"></div>

    <div
      v-if="open"
      class="absolute left-0 right-0 mt-1 bg-white border border-slate-200 rounded-[10px] shadow-lg z-50 p-2 max-h-64 overflow-y-auto space-y-0.5 animate-in"
    >
      <button
        v-if="allowEmpty"
        type="button"
        class="w-full px-2.5 py-1.5 rounded-lg text-left text-[12px] transition"
        :class="!modelValue ? 'bg-[#EFF6FF] text-blue-700 font-semibold border border-[#BFDBFE]' : 'text-slate-600 hover:bg-slate-50 border border-transparent'"
        @click="pick('')"
      >
        {{ emptyLabel }}
      </button>

      <OrgTreeBranch
        v-for="root in tree"
        :key="root.deptCode"
        :node="root"
        mode="filter"
        :expanded-codes="expanded"
        :selected-code="modelValue"
        :disabled-code="disabledCode"
        :show-counts="false"
        @toggle-expand="toggleExpand"
        @select="pick"
      />
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import OrgTreeBranch, { type OrgDeptNode } from './OrgTreeBranch.vue'

const props = withDefaults(
  defineProps<{
    modelValue: string
    tree: OrgDeptNode[]
    flat: OrgDeptNode[]
    placeholder?: string
    allowEmpty?: boolean
    emptyLabel?: string
    disabledCode?: string
  }>(),
  {
    placeholder: '请选择组织部门',
    allowEmpty: false,
    emptyLabel: '（无上级 · 作为顶级集团根节点）',
    disabledCode: ''
  }
)

const emit = defineEmits<{
  (e: 'update:modelValue', value: string): void
  (e: 'change', value: string): void
}>()

const open = ref(false)
const expanded = ref<Set<string>>(new Set())

watch(
  () => props.flat,
  (list) => {
    const next = new Set(expanded.value)
    for (const d of list) {
      next.add(d.deptCode)
    }
    expanded.value = next
  },
  { immediate: true }
)

const selectedLabel = computed(() => {
  if (!props.modelValue) {
    return props.allowEmpty ? props.emptyLabel : ''
  }
  const hit = props.flat.find((d) => d.deptCode === props.modelValue)
  return hit ? `${hit.deptName} (${hit.deptCode})` : props.modelValue
})

function toggleExpand(code: string) {
  const next = new Set(expanded.value)
  if (next.has(code)) {
    next.delete(code)
  } else {
    next.add(code)
  }
  expanded.value = next
}

function pick(code: string) {
  if (props.disabledCode && code === props.disabledCode) return
  emit('update:modelValue', code)
  emit('change', code)
  open.value = false
}
</script>

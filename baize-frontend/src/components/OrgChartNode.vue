<template>
  <div class="flex flex-col items-center">
    <!-- Organization Node Card -->
    <div
      class="relative bg-white border rounded-[10px] px-3.5 py-2.5 min-w-[186px] max-w-[230px] shadow-[0_1px_2px_rgba(15,23,42,0.04)] transition"
      :class="cardClass"
    >
      <div class="flex items-start justify-between gap-2">
        <div class="min-w-0">
          <div class="flex items-center gap-1.5">
            <span class="w-1.5 h-1.5 rounded-full shrink-0" :class="node.status === 'ACTIVE' ? 'bg-emerald-500' : 'bg-slate-300'"></span>
            <span class="text-[12.5px] font-semibold text-slate-900 truncate" :title="node.deptName">
              {{ node.deptName }}
            </span>
          </div>
          <div class="mt-0.5 flex items-center gap-1.5">
            <code class="text-[10.5px] font-mono text-slate-500">{{ node.deptCode }}</code>
            <span class="bz-tag text-[10px]">{{ deptTypeShort }}</span>
          </div>
        </div>
      </div>

      <div class="mt-2 pt-1.5 border-t border-slate-100 flex items-center justify-between text-[11px] text-slate-500">
        <span class="truncate max-w-[96px]">{{ node.leaderName || '待定' }}</span>
        <span class="tabular font-medium text-slate-700">{{ subtreeUserCount }} 人</span>
      </div>

      <div class="mt-1.5 flex items-center justify-end gap-1">
        <button
          type="button"
          class="bz-btn-ghost h-6 px-1.5 text-[11px] text-blue-700"
          @click="emit('add-child', node.deptCode)"
        >
          + 下级
        </button>
        <button
          type="button"
          class="bz-btn-ghost h-6 px-1.5 text-[11px]"
          @click="emit('edit', node)"
        >
          编辑
        </button>
        <button
          v-if="node.parentCode"
          type="button"
          class="bz-btn-ghost h-6 px-1.5 text-[11px] text-rose-700"
          @click="emit('delete', node)"
        >
          删除
        </button>
      </div>

      <!-- Bottom Collapse / Expand Pill -->
      <button
        v-if="hasChildren"
        type="button"
        class="absolute -bottom-2.5 left-1/2 -translate-x-1/2 z-10 h-5 px-1.5 rounded-full bg-white border border-slate-300 text-[10px] font-semibold text-slate-600 hover:border-blue-400 hover:text-blue-700 flex items-center gap-0.5 shadow-xs"
        :title="isExpanded ? '折叠下级' : '展开下级'"
        @click="emit('toggle-expand', node.deptCode)"
      >
        <span>{{ isExpanded ? '−' : '+' }}</span>
        <span class="tabular">{{ node.children?.length }}</span>
      </button>
    </div>

    <!-- Tree Connectors + Child Row -->
    <template v-if="hasChildren && isExpanded">
      <!-- Vertical stem down from parent -->
      <div class="w-px h-6 bg-slate-300"></div>

      <!-- Children horizontal bar -->
      <div class="flex items-start justify-center">
        <div
          v-for="(child, idx) in node.children"
          :key="child.deptCode"
          class="relative flex flex-col items-center px-3"
        >
          <!-- Horizontal connector bar across siblings -->
          <div
            v-if="(node.children?.length || 0) > 1"
            class="absolute top-0 h-px bg-slate-300"
            :class="{
              'left-1/2 right-0': idx === 0,
              'left-0 right-1/2': idx === (node.children?.length || 0) - 1,
              'left-0 right-0': idx > 0 && idx < (node.children?.length || 0) - 1
            }"
          ></div>
          <!-- Vertical stem down to child -->
          <div class="w-px h-5 bg-slate-300"></div>

          <OrgChartNode
            :node="child"
            :expanded-codes="expandedCodes"
            @toggle-expand="emit('toggle-expand', $event)"
            @add-child="emit('add-child', $event)"
            @edit="emit('edit', $event)"
            @delete="emit('delete', $event)"
          />
        </div>
      </div>
    </template>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { OrgDeptNode } from './OrgTreeBranch.vue'

defineOptions({ name: 'OrgChartNode' })

const props = defineProps<{
  node: OrgDeptNode
  expandedCodes: Set<string>
}>()

const emit = defineEmits<{
  (e: 'toggle-expand', deptCode: string): void
  (e: 'add-child', parentCode: string): void
  (e: 'edit', node: OrgDeptNode): void
  (e: 'delete', node: OrgDeptNode): void
}>()

const hasChildren = computed(() => Boolean(props.node.children && props.node.children.length > 0))
const isExpanded = computed(() => props.expandedCodes.has(props.node.deptCode))

function sumUsers(n: OrgDeptNode): number {
  let total = Number(n.directUserCount || 0)
  if (n.children) {
    for (const c of n.children) {
      total += sumUsers(c)
    }
  }
  return total
}

const subtreeUserCount = computed(() => sumUsers(props.node))

const deptTypeShort = computed(() => {
  const map: Record<string, string> = {
    GROUP: '集团',
    COMPANY: '单位',
    DEPOT: '场站',
    TEAM: '班组'
  }
  return map[props.node.deptType] || props.node.deptType
})

const cardClass = computed(() => {
  if (props.node.deptType === 'GROUP') {
    return 'border-blue-300 ring-1 ring-blue-100'
  }
  if (props.node.deptType === 'COMPANY') {
    return 'border-slate-300'
  }
  return 'border-slate-200 hover:border-slate-300'
})
</script>

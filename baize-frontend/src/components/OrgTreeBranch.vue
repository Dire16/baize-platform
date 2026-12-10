<template>
  <div class="select-none">
    <!-- Current Node Row -->
    <div
      class="group flex items-center gap-1.5 rounded-lg transition"
      :class="rowClass"
      @click="onRowClick"
    >
      <!-- Expand / Collapse Toggle -->
      <button
        v-if="hasChildren"
        type="button"
        class="w-5 h-5 rounded flex items-center justify-center text-slate-400 hover:text-slate-700 hover:bg-slate-200/70 shrink-0 transition"
        :title="isExpanded ? '折叠下级' : '展开下级'"
        @click.stop="emit('toggle-expand', node.deptCode)"
      >
        <svg
          class="w-3.5 h-3.5 transition-transform duration-150"
          :class="isExpanded ? 'rotate-90' : ''"
          fill="none"
          viewBox="0 0 24 24"
          stroke="currentColor"
          stroke-width="2.2"
        >
          <path stroke-linecap="round" stroke-linejoin="round" d="M9 5l7 7-7 7" />
        </svg>
      </button>
      <span v-else class="w-5 h-5 shrink-0 flex items-center justify-center">
        <span class="w-1.5 h-1.5 rounded-full bg-slate-300"></span>
      </span>

      <!-- Mode: Checkbox (ABAC Data Scope Tree) -->
      <template v-if="mode === 'checkbox'">
        <label class="flex items-center gap-2 flex-1 min-w-0 cursor-pointer py-1.5 pr-2" @click.stop>
          <input
            type="checkbox"
            class="rounded border-slate-300 text-blue-700 focus:ring-blue-500/30 shrink-0"
            :checked="isChecked || inheritedChecked"
            :disabled="inheritedChecked || disabled"
            @change="emit('toggle-check', node.deptCode)"
          />
          <span class="w-5 h-5 rounded-md flex items-center justify-center shrink-0" :class="iconBoxClass">
            <svg class="w-3.5 h-3.5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="1.9">
              <path stroke-linecap="round" stroke-linejoin="round" :d="deptIconPath" />
            </svg>
          </span>
          <span class="text-[12.5px] font-medium truncate" :class="isChecked ? 'text-blue-800' : 'text-slate-800'">
            {{ node.deptName }}
          </span>
          <span class="bz-tag text-[10px] shrink-0">{{ deptTypeShort }}</span>
          <span v-if="inheritedChecked" class="bz-tag bz-tag-accent text-[10px] shrink-0">随上级覆盖</span>
          <span class="ml-auto font-mono text-[10.5px] text-slate-400 shrink-0 hidden sm:inline">{{ node.deptCode }}</span>
        </label>
      </template>

      <!-- Mode: Filter / Select (User Left Org Tree & Tree Dropdown) -->
      <template v-else-if="mode === 'filter'">
        <div class="flex items-center gap-2 flex-1 min-w-0 py-1.5 pr-2">
          <span class="w-5 h-5 rounded-md flex items-center justify-center shrink-0" :class="iconBoxClass">
            <svg class="w-3.5 h-3.5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="1.9">
              <path stroke-linecap="round" stroke-linejoin="round" :d="deptIconPath" />
            </svg>
          </span>
          <span class="text-[12.5px] truncate" :class="isSelected ? 'font-semibold text-blue-700' : 'text-slate-700'">
            {{ node.deptName }}
          </span>
          <span
            v-if="node.status !== 'ACTIVE'"
            class="bz-tag text-[10px] shrink-0"
          >
            停用
          </span>
          <span
            v-if="showCounts"
            class="ml-auto text-[11px] tabular shrink-0 px-1.5 py-0.5 rounded-md"
            :class="isSelected ? 'bg-blue-100/80 text-blue-700 font-semibold' : 'text-slate-400'"
            :title="`直属 ${node.directUserCount} 人，含下级共 ${subtreeUserCount} 人`"
          >
            {{ subtreeUserCount }}
          </span>
        </div>
      </template>

      <!-- Mode: Manage (Department Management Tree List) -->
      <template v-else>
        <div class="flex items-center gap-2.5 flex-1 min-w-0 py-2 pr-3 flex-wrap sm:flex-nowrap">
          <span class="w-6 h-6 rounded-md flex items-center justify-center shrink-0" :class="iconBoxClass">
            <svg class="w-3.5 h-3.5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="1.9">
              <path stroke-linecap="round" stroke-linejoin="round" :d="deptIconPath" />
            </svg>
          </span>

          <div class="min-w-0 flex-1">
            <div class="flex items-center gap-2 flex-wrap">
              <span class="text-[13px] font-semibold text-slate-900 truncate">{{ node.deptName }}</span>
              <code class="text-[11px] font-mono text-slate-500 bg-slate-100 border border-slate-200/80 px-1.5 py-0.5 rounded-md">
                {{ node.deptCode }}
              </code>
              <span class="bz-tag text-[10.5px]">{{ deptTypeLabel }}</span>
              <span class="bz-tag text-[10.5px]" :class="node.status === 'ACTIVE' ? 'bz-tag-status-ok' : ''">
                {{ node.status === 'ACTIVE' ? '启用' : '停用' }}
              </span>
            </div>
            <div class="text-[11.5px] text-slate-500 mt-0.5 flex items-center gap-3 flex-wrap">
              <span>负责人：{{ node.leaderName || '未设置' }}</span>
              <span class="tabular">直属 <strong class="text-slate-700">{{ node.directUserCount }}</strong> 人</span>
              <span v-if="hasChildren" class="tabular">下级组织 <strong class="text-slate-700">{{ node.children?.length || 0 }}</strong> 个 · 合计 <strong class="text-slate-700">{{ subtreeUserCount }}</strong> 人</span>
              <span v-if="node.description" class="truncate max-w-[280px] text-slate-400">· {{ node.description }}</span>
            </div>
          </div>

          <div class="flex items-center gap-1 shrink-0" @click.stop>
            <button
              type="button"
              class="bz-btn-ghost h-7 px-2 text-[11.5px] text-blue-700"
              @click="emit('add-child', node.deptCode)"
            >
              + 新增下级
            </button>
            <button
              type="button"
              class="bz-btn-ghost h-7 px-2 text-[11.5px]"
              @click="emit('edit', node)"
            >
              编辑
            </button>
            <button
              v-if="node.parentCode"
              type="button"
              class="bz-btn-ghost h-7 px-2 text-[11.5px] text-rose-700"
              @click="emit('delete', node)"
            >
              删除
            </button>
          </div>
        </div>
      </template>
    </div>

    <!-- Recursive Children with Crisp Tree Branch Guide Line -->
    <div
      v-if="hasChildren && isExpanded"
      class="ml-3 pl-3 border-l border-slate-200 space-y-0.5 mt-0.5"
    >
      <OrgTreeBranch
        v-for="child in node.children"
        :key="child.deptCode"
        :node="child"
        :mode="mode"
        :expanded-codes="expandedCodes"
        :selected-code="selectedCode"
        :checked-codes="checkedCodes"
        :inherited-checked="inheritedChecked || isChecked"
        :disabled="disabled"
        :disabled-code="disabledCode"
        :show-counts="showCounts"
        @toggle-expand="emit('toggle-expand', $event)"
        @select="emit('select', $event)"
        @toggle-check="emit('toggle-check', $event)"
        @add-child="emit('add-child', $event)"
        @edit="emit('edit', $event)"
        @delete="emit('delete', $event)"
      />
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'

export interface OrgDeptNode {
  id: number
  deptCode: string
  deptName: string
  parentCode: string | null
  deptType: string
  ancestors: string
  leaderName: string
  sortOrder: number
  status: string
  description: string
  directUserCount: number
  childCount: number
  children?: OrgDeptNode[]
}

defineOptions({ name: 'OrgTreeBranch' })

const props = withDefaults(
  defineProps<{
    node: OrgDeptNode
    mode: 'filter' | 'checkbox' | 'manage'
    expandedCodes: Set<string>
    selectedCode?: string
    checkedCodes?: string[]
    inheritedChecked?: boolean
    disabled?: boolean
    disabledCode?: string
    showCounts?: boolean
  }>(),
  {
    selectedCode: '',
    checkedCodes: () => [],
    inheritedChecked: false,
    disabled: false,
    disabledCode: '',
    showCounts: true
  }
)

const emit = defineEmits<{
  (e: 'toggle-expand', deptCode: string): void
  (e: 'select', deptCode: string): void
  (e: 'toggle-check', deptCode: string): void
  (e: 'add-child', parentCode: string): void
  (e: 'edit', node: OrgDeptNode): void
  (e: 'delete', node: OrgDeptNode): void
}>()

const hasChildren = computed(() => Boolean(props.node.children && props.node.children.length > 0))
const isExpanded = computed(() => props.expandedCodes.has(props.node.deptCode))
const isSelected = computed(() => props.selectedCode === props.node.deptCode)
const isChecked = computed(() => props.checkedCodes.includes(props.node.deptCode))
const isDisabledOption = computed(() => Boolean(props.disabledCode && props.disabledCode === props.node.deptCode))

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

const deptTypeLabel = computed(() => {
  const map: Record<string, string> = {
    GROUP: '集团总部',
    COMPANY: '二级单位',
    DEPOT: '场站 / 部门',
    TEAM: '一线班组'
  }
  return map[props.node.deptType] || props.node.deptType
})

const deptTypeShort = computed(() => {
  const map: Record<string, string> = {
    GROUP: '集团',
    COMPANY: '单位',
    DEPOT: '场站',
    TEAM: '班组'
  }
  return map[props.node.deptType] || props.node.deptType
})

const deptIconPath = computed(() => {
  switch (props.node.deptType) {
    case 'GROUP':
      return 'M3 21h18M5 21V7l7-4 7 4v14M9 9h1m4 0h1m-6 4h1m4 0h1m-5 8v-4h4v4'
    case 'COMPANY':
      return 'M19 21V5a2 2 0 00-2-2H7a2 2 0 00-2 2v16m14 0h2m-2 0h-5m-9 0H3m2 0h5M9 7h1m-1 4h1m4-4h1m-1 4h1m-5 10v-5a1 1 0 011-1h2a1 1 0 011 1v5m-4 0h4'
    case 'TEAM':
      return 'M17 20h5v-2a3 3 0 00-5.356-1.857M17 20H7m10 0v-2c0-.656-.126-1.283-.356-1.857M7 20H2v-2a3 3 0 015.356-1.857M7 20v-2c0-.656.126-1.283.356-1.857m0 0a5.002 5.002 0 019.288 0M15 7a3 3 0 11-6 0 3 3 0 016 0z'
    default:
      return 'M17.657 16.657L13.414 20.9a1.998 1.998 0 01-2.827 0l-4.244-4.243a8 8 0 1111.314 0z M15 11a3 3 0 11-6 0 3 3 0 016 0z'
  }
})

const iconBoxClass = computed(() => {
  if (props.mode === 'filter' && isSelected.value) {
    return 'bg-blue-100 text-blue-700 border border-blue-200'
  }
  if (props.node.deptType === 'GROUP') {
    return 'bg-blue-50 text-blue-700 border border-blue-200/80'
  }
  if (props.node.deptType === 'COMPANY') {
    return 'bg-slate-100 text-slate-700 border border-slate-200'
  }
  return 'bg-white text-slate-600 border border-slate-200'
})

const rowClass = computed(() => {
  if (props.mode === 'filter') {
    if (isDisabledOption.value) {
      return 'px-1.5 opacity-45 cursor-not-allowed border border-transparent'
    }
    return isSelected.value
      ? 'px-1.5 bg-[#EFF6FF] border border-[#BFDBFE] cursor-pointer'
      : 'px-1.5 hover:bg-slate-50 border border-transparent cursor-pointer'
  }
  if (props.mode === 'checkbox') {
    return isChecked.value || props.inheritedChecked
      ? 'px-1.5 bg-blue-50/50 border border-blue-200/70'
      : 'px-1.5 bg-white hover:bg-slate-50 border border-slate-200/70'
  }
  // manage mode
  return isSelected.value
    ? 'px-2 bg-[#EFF6FF] border border-[#BFDBFE] cursor-pointer'
    : 'px-2 bg-white hover:bg-[#F8FAFC] border border-slate-200/80 cursor-pointer'
})

function onRowClick() {
  if (isDisabledOption.value) return
  if (props.mode === 'filter' || props.mode === 'manage') {
    emit('select', props.node.deptCode)
  }
}
</script>

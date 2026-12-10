<template>
  <div class="flex flex-col shrink-0 rounded-[10px] border border-slate-800 bg-slate-950 overflow-hidden" :class="containerClass">
    <!-- Top Compact Toolbar -->
    <div class="px-3 py-2 bg-slate-900 border-b border-slate-800 flex flex-wrap items-center justify-between gap-1.5 shrink-0">
      <div class="flex items-center gap-2 min-w-0">
        <span v-if="label" class="text-[11.5px] font-medium text-slate-200 truncate">{{ label }}</span>
        <span
          class="text-[10px] px-2 py-0.5 rounded-md font-medium shrink-0 border"
          :class="
            parsedState.empty
              ? 'bg-slate-800 text-slate-400 border-slate-700'
              : parsedState.valid
                ? 'bg-emerald-500/15 text-emerald-300 border-emerald-500/30'
                : 'bg-amber-500/15 text-amber-300 border-amber-500/30'
          "
        >
          {{ parsedState.empty ? '待编辑' : parsedState.valid ? 'JSON 合法' : '语法待闭合' }}
        </span>
      </div>

      <div class="flex flex-wrap items-center gap-1 text-[11px]">
        <!-- Mode toggle: Source vs Tree -->
        <div class="inline-flex rounded-md bg-slate-950 p-0.5 border border-slate-800">
          <button
            type="button"
            class="px-2 py-0.5 rounded transition"
            :class="viewMode === 'edit' ? 'bg-slate-800 text-white font-medium' : 'text-slate-400 hover:text-slate-200'"
            @click="viewMode = 'edit'"
          >
            源码
          </button>
          <button
            type="button"
            class="px-2 py-0.5 rounded transition"
            :class="viewMode === 'tree' ? 'bg-slate-800 text-white font-medium' : 'text-slate-400 hover:text-slate-200'"
            @click="viewMode = 'tree'"
          >
            结构树
          </button>
        </div>

        <template v-if="viewMode === 'edit'">
          <button
            type="button"
            class="px-2 py-0.5 rounded-md bg-slate-800 hover:bg-slate-700 text-slate-200 transition"
            title="格式化缩进 JSON"
            @click="formatJson"
          >
            格式化
          </button>
          <button
            type="button"
            class="px-2 py-0.5 rounded-md bg-slate-800 hover:bg-slate-700 text-slate-200 transition"
            title="压缩为单行 JSON"
            @click="minifyJson"
          >
            压缩
          </button>
        </template>
        <template v-else>
          <button
            type="button"
            class="px-2 py-0.5 rounded-md bg-slate-800 hover:bg-slate-700 text-slate-200 transition"
            @click="triggerTreeControl('expand')"
          >
            展开
          </button>
          <button
            type="button"
            class="px-2 py-0.5 rounded-md bg-slate-800 hover:bg-slate-700 text-slate-200 transition"
            @click="triggerTreeControl('collapse')"
          >
            收起
          </button>
        </template>

        <button
          type="button"
          class="px-2 py-0.5 rounded-md bg-slate-800 hover:bg-slate-700 text-slate-200 transition"
          @click="copyJson"
        >
          {{ copied ? '已复制' : '复制' }}
        </button>

        <button
          type="button"
          class="px-2.5 py-0.5 rounded-md bg-blue-600 hover:bg-blue-500 text-white font-medium transition"
          title="放大全屏查看与编辑 JSON 结构"
          @click="zoomOpen = true"
        >
          放大
        </button>
      </div>
    </div>

    <!-- Inline Editor Body -->
    <textarea
      v-if="viewMode === 'edit'"
      :value="modelValue"
      spellcheck="false"
      :readonly="readonly"
      class="w-full flex-auto bg-slate-950 p-3 font-mono text-[12px] leading-relaxed focus:outline-none resize-y"
      :class="[accent === 'amber' ? 'text-amber-100' : 'text-slate-100', bodyHeightClass]"
      @input="onInput"
    />

    <!-- Inline Collapsible JSON Structure Tree -->
    <div v-else class="w-full flex-auto overflow-auto p-3 bg-slate-950" :class="bodyHeightClass">
      <div v-if="parsedState.empty" class="rounded-lg border border-dashed border-slate-800 p-4 text-center text-[12px] text-slate-500">
        当前无 JSON 内容
      </div>
      <div v-else-if="!parsedState.valid" class="rounded-lg bg-amber-500/15 border border-amber-400/40 p-3 text-[12px] text-amber-200">
        当前 JSON 语法尚未闭合，请切回「源码」修正后再查看结构树：{{ parsedState.error }}
      </div>
      <JsonTreeNode
        v-else
        :value="parsedState.data"
        :control-action="treeAction"
        :control-seq="treeSeq"
      />
    </div>

    <!-- Teleported Fullscreen Zoom Modal (Solid White Frame + Dual-Pane JSON Studio) -->
    <Teleport to="body">
      <div
        v-if="zoomOpen"
        class="fixed inset-0 z-[70] flex items-center justify-center modal-scrim p-4"
        @click.self="zoomOpen = false"
      >
        <div class="w-[94vw] max-w-6xl h-[86vh] glass-modal p-5 flex flex-col gap-3 animate-in">
          <!-- Zoom Header -->
          <div class="flex flex-wrap items-center justify-between gap-2 pb-3 border-b border-slate-200 shrink-0">
            <div class="flex items-center gap-2.5">
              <span class="text-[11px] font-bold px-2.5 py-0.5 rounded-full bg-blue-600 text-white">JSON 放大工作台</span>
              <h3 class="text-[15.5px] font-semibold text-slate-900">{{ label || 'JSON 配置查看与编辑' }}</h3>
              <span
                class="text-[11px] px-2.5 py-0.5 rounded-full font-medium"
                :class="parsedState.valid ? 'bg-emerald-50 text-emerald-700 border border-emerald-200' : 'bg-amber-50 text-amber-700 border border-amber-200'"
              >
                {{ parsedState.valid ? '语法校验通过' : parsedState.error }}
              </span>
            </div>

            <div class="flex flex-wrap items-center gap-2">
              <div class="glass-segmented flex items-center text-[11.5px]">
                <button type="button" class="seg-btn px-2.5 py-1" :class="zoomLayout === 'split' ? 'active' : 'text-slate-600'" @click="zoomLayout = 'split'">
                  源码 + 结构树分屏
                </button>
                <button type="button" class="seg-btn px-2.5 py-1" :class="zoomLayout === 'edit' ? 'active' : 'text-slate-600'" @click="zoomLayout = 'edit'">
                  全屏源码
                </button>
                <button type="button" class="seg-btn px-2.5 py-1" :class="zoomLayout === 'tree' ? 'active' : 'text-slate-600'" @click="zoomLayout = 'tree'">
                  全屏结构树
                </button>
              </div>
              <button type="button" class="glass-pill px-3 py-1 text-[12px] font-medium text-slate-700 hover:bg-slate-50" @click="formatJson">
                格式化
              </button>
              <button type="button" class="glass-pill px-3 py-1 text-[12px] font-medium text-slate-700 hover:bg-slate-50" @click="minifyJson">
                收起单行
              </button>
              <button type="button" class="glass-pill px-3 py-1 text-[12px] font-medium text-emerald-700 hover:bg-emerald-50" @click="triggerTreeControl('expand')">
                全部展开
              </button>
              <button type="button" class="glass-pill px-3 py-1 text-[12px] font-medium text-amber-700 hover:bg-amber-50" @click="triggerTreeControl('collapse')">
                全部收起
              </button>
              <button type="button" class="apple-btn-primary px-4 py-1.5 text-[12px] font-semibold" @click="zoomOpen = false">
                完成并关闭
              </button>
            </div>
          </div>

          <!-- Zoom Dual-Pane Workspace -->
          <div
            class="grid gap-3 flex-1 min-h-0"
            :class="zoomLayout === 'split' ? 'grid-cols-1 lg:grid-cols-2' : 'grid-cols-1'"
          >
            <!-- Left: Spacious Code Editor -->
            <div v-if="zoomLayout !== 'tree'" class="flex flex-col rounded-[14px] bg-slate-900 border border-slate-700 overflow-hidden min-h-0">
              <div class="px-3.5 py-2 bg-slate-800 border-b border-slate-700 flex items-center justify-between text-[11.5px] text-slate-300 shrink-0">
                <span>JSON 源码编辑区（实时同步右侧结构树）</span>
                <button type="button" class="text-sky-300 hover:text-white" @click="copyJson">
                  {{ copied ? '已复制' : '复制全部' }}
                </button>
              </div>
              <textarea
                :value="modelValue"
                spellcheck="false"
                :readonly="readonly"
                class="flex-1 w-full bg-slate-900 p-4 font-mono text-[13px] leading-relaxed focus:outline-none resize-none"
                :class="accent === 'amber' ? 'text-amber-100' : 'text-sky-100'"
                @input="onInput"
              />
            </div>

            <!-- Right: Collapsible JSON Tree -->
            <div v-if="zoomLayout !== 'edit'" class="flex flex-col rounded-[14px] bg-slate-900 border border-slate-700 overflow-hidden min-h-0">
              <div class="px-3.5 py-2 bg-slate-800 border-b border-slate-700 flex items-center justify-between text-[11.5px] text-slate-300 shrink-0">
                <span>可折叠 JSON 结构树（点击任意节点展开/收起，长字符串可折叠）</span>
                <div class="flex items-center gap-2">
                  <button type="button" class="text-emerald-300 hover:text-white" @click="triggerTreeControl('expand')">全部展开</button>
                  <span class="text-slate-600">|</span>
                  <button type="button" class="text-amber-300 hover:text-white" @click="triggerTreeControl('collapse')">全部收起</button>
                </div>
              </div>
              <div class="flex-1 overflow-auto p-4">
                <div v-if="!parsedState.valid" class="rounded-[12px] bg-amber-500/15 border border-amber-400/40 p-4 text-[12.5px] text-amber-200">
                  JSON 正在编辑中或存在语法错误：{{ parsedState.error }}
                </div>
                <JsonTreeNode
                  v-else
                  :value="parsedState.data"
                  :control-action="treeAction"
                  :control-seq="treeSeq"
                />
              </div>
            </div>
          </div>
        </div>
      </div>
    </Teleport>
  </div>
</template>

<script setup lang="ts">
import { ref, computed } from 'vue'
import JsonTreeNode from './JsonTreeNode.vue'

const props = withDefaults(
  defineProps<{
    modelValue: string
    label?: string
    bodyHeightClass?: string
    containerClass?: string
    accent?: 'sky' | 'amber'
    readonly?: boolean
    defaultMode?: 'edit' | 'tree'
  }>(),
  {
    label: '',
    bodyHeightClass: 'h-[240px] min-h-[240px]',
    containerClass: '',
    accent: 'sky',
    readonly: false,
    defaultMode: 'edit'
  }
)

const emit = defineEmits<{
  (e: 'update:modelValue', value: string): void
}>()

const viewMode = ref<'edit' | 'tree'>(props.defaultMode)
const zoomOpen = ref(false)
const zoomLayout = ref<'split' | 'edit' | 'tree'>('split')
const copied = ref(false)
const treeAction = ref<'expand' | 'collapse' | null>(null)
const treeSeq = ref(0)

const parsedState = computed(() => {
  const raw = (props.modelValue || '').trim()
  if (!raw) {
    return { empty: true, valid: false, data: null as unknown, error: '内容为空' }
  }
  try {
    return { empty: false, valid: true, data: JSON.parse(raw) as unknown, error: '' }
  } catch (e) {
    return { empty: false, valid: false, data: null as unknown, error: e instanceof Error ? e.message : '格式有误' }
  }
})

function onInput(e: Event) {
  emit('update:modelValue', (e.target as HTMLTextAreaElement).value)
}

function formatJson() {
  if (!parsedState.value.valid) return
  emit('update:modelValue', JSON.stringify(parsedState.value.data, null, 2))
}

function minifyJson() {
  if (!parsedState.value.valid) return
  emit('update:modelValue', JSON.stringify(parsedState.value.data))
}

function triggerTreeControl(action: 'expand' | 'collapse') {
  treeAction.value = action
  treeSeq.value++
}

async function copyJson() {
  try {
    await navigator.clipboard.writeText(props.modelValue || '')
    copied.value = true
    setTimeout(() => {
      copied.value = false
    }, 1500)
  } catch {
    // ignore clipboard fallback
  }
}
</script>

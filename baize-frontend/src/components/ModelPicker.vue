<template>
  <div class="model-picker">
    <button v-if="models.error" type="button" class="text-amber-700" :title="models.error" @click="models.load()">重载模型</button>
    <span v-else-if="!models.current" class="text-slate-500">{{models.busy?'载入模型…':'暂无可用模型'}}</span>
    <template v-else>
      <el-dropdown trigger="click" placement="top-start" :disabled="disabled" @command="choose">
        <button type="button" class="trigger" :disabled="disabled" aria-label="选择模型"
          :title="models.current.provider+' · '+models.current.modelId">
          <span class="truncate">{{models.label}}</span>
          <svg width="12" height="12" viewBox="0 0 16 16" stroke="currentColor" stroke-width="1.6" fill="none"><path d="m4 6 4 4 4-4"/></svg>
        </button>
        <template #dropdown>
          <el-dropdown-menu class="model-options">
            <el-dropdown-item v-for="m in models.options" :key="m.id" :command="m.id">
              <div class="py-1 min-w-0 flex-1">
                <div class="text-[13px] font-medium truncate">{{m.name}}</div>
                <div class="text-[11px] leading-4 text-slate-500 truncate">{{m.provider}} · {{m.modelId}}</div>
              </div>
              <span class="ml-3 text-blue-700">{{models.selected===m.id?'✓':''}}</span>
            </el-dropdown-item>
          </el-dropdown-menu>
        </template>
      </el-dropdown>
      <el-dropdown v-if="models.current.efforts.length" trigger="click" placement="top-end" :disabled="disabled" @command="level">
        <button type="button" class="trigger effort" aria-label="思考强度" title="思考强度" :disabled="disabled">
          {{models.effort?levels[models.effort]:'默认'}}
          <svg width="12" height="12" viewBox="0 0 16 16" stroke="currentColor" stroke-width="1.6" fill="none"><path d="m4 6 4 4 4-4"/></svg>
        </button>
        <template #dropdown>
          <el-dropdown-menu>
            <li class="px-4 py-1 text-slate-500 text-xs">思考强度</li>
            <el-dropdown-item v-if="!models.current.defaultEffort" command="">服务默认</el-dropdown-item>
            <el-dropdown-item v-for="e in models.current.efforts" :key="e" :command="e">
              {{levels[e]}}<span class="ml-auto pl-6 text-blue-700">{{models.effort===e?'✓':''}}</span>
            </el-dropdown-item>
          </el-dropdown-menu>
        </template>
      </el-dropdown>
    </template>
  </div>
</template>
<script setup lang="ts">
import {useModels,levels} from '@/stores/models'
defineProps<{disabled?:boolean}>()
const models=useModels()
function choose(id:string){models.select(id)}
function level(value:string){models.select(models.selected,value)}
</script>
<style scoped>
.model-picker{display:inline-flex;align-items:center;min-width:0;gap:1px;font-size:12px}
.trigger{display:inline-flex;align-items:center;gap:4px;max-width:min(158px,30vw);white-space:nowrap;padding:0 7px;height:28px;border-radius:6px;font-size:12px;font-weight:500;color:var(--bz-text-secondary)}
.trigger svg{flex-shrink:0}
.trigger:hover,.trigger:focus-visible{color:var(--bz-accent);background:var(--bz-accent-soft)}
.trigger:disabled{opacity:.6;cursor:wait}
.effort{color:var(--bz-text-muted)}
.model-options{min-width:210px;max-width:min(340px,88vw);max-height:55vh;overflow:auto}
</style>

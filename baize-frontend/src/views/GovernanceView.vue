<template>
  <div class="glass-card p-6 space-y-4">
    <div>
      <h2 class="text-lg font-bold text-slate-900">四维权限治理与过程优化中心</h2>
      <p class="text-xs text-slate-500 mt-0.5">
        当前全平台 4 个预设角色的四维权限矩阵总览（数据源 / 行级 ABAC 场站域 / 知识库 KB-ACL / Action 写回与 SoD）
      </p>
    </div>

    <div class="overflow-x-auto">
      <table class="w-full text-left text-xs border-collapse">
        <thead>
          <tr class="border-b border-slate-200 text-slate-500">
            <th class="py-2.5 pr-4">员工 / 岗位</th>
            <th class="py-2.5 pr-4">行级模式 & 场站域</th>
            <th class="py-2.5 pr-4">知识库 KB-ACL</th>
            <th class="py-2.5 pr-4">Action 操作权</th>
            <th class="py-2.5">SoD 约束</th>
          </tr>
        </thead>
        <tbody>
          <tr
            v-for="r in auth.presetRoles"
            :key="r.userCode"
            class="border-b border-slate-100 align-top"
          >
            <td class="py-3 pr-4">
              <div class="font-bold text-slate-900">{{ r.displayName }}</div>
              <div class="text-slate-500">{{ r.roleName }} · {{ r.depotName }}</div>
            </td>
            <td class="py-3 pr-4 font-mono text-slate-700">
              <div>{{ r.rowScopeMode }}</div>
              <div class="text-slate-500">{{ r.allowedDepotIds.join(', ') }}</div>
            </td>
            <td class="py-3 pr-4 font-mono text-slate-700">{{ r.allowedKbIds.join(', ') }}</td>
            <td class="py-3 pr-4 font-mono text-slate-700">{{ r.allowedActions.join(', ') }}</td>
            <td class="py-3">
              <span
                class="px-2 py-0.5 rounded-full font-semibold"
                :class="r.sodReadonly ? 'bg-amber-100 text-amber-900' : 'bg-slate-100 text-slate-600'"
              >
                {{ r.sodReadonly ? '监管只读(禁写一线)' : '标准职责' }}
              </span>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
  </div>
</template>

<script setup lang="ts">
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
</script>

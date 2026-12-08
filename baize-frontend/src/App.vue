<template>
  <div class="min-h-screen flex flex-col lg:flex-row p-3 lg:p-5 gap-4 max-w-[1600px] mx-auto">
    <!-- 左侧导航栏（含白泽品牌 Logo 与按权显隐菜单） -->
    <aside class="glass-card w-full lg:w-72 shrink-0 p-5 flex flex-col justify-between">
      <div>
        <!-- 品牌区 -->
        <div class="flex items-center gap-3.5 pb-5 border-b border-slate-200/70">
          <img
            :src="baizeLogo"
            alt="白泽 Logo"
            class="w-12 h-12 rounded-2xl object-cover shadow-md ring-2 ring-blue-500/20"
          />
          <div>
            <div class="flex items-center gap-2">
              <h1 class="text-xl font-bold tracking-tight text-slate-900">白泽</h1>
              <span class="text-[11px] font-semibold px-2 py-0.5 rounded-full bg-blue-600 text-white">
                V1.0
              </span>
            </div>
            <p class="text-xs text-slate-500 mt-0.5">晓万物之情，定万象之规</p>
          </div>
        </div>

        <!-- 动态导航菜单（严格按当前角色 allowedMenus 显隐） -->
        <nav class="mt-5 space-y-1.5">
          <RouterLink
            v-for="item in visibleMenuItems"
            :key="item.code"
            :to="item.path"
            class="flex items-center justify-between px-3.5 py-2.5 rounded-xl text-sm font-medium transition-all"
            :class="
              route.path === item.path
                ? 'bg-blue-600 text-white shadow-md shadow-blue-600/20'
                : 'text-slate-700 hover:bg-blue-50/80 hover:text-blue-700'
            "
          >
            <span class="flex items-center gap-2.5">
              <span>{{ item.icon }}</span>
              <span>{{ item.label }}</span>
            </span>
            <span
              v-if="item.adminOnly"
              class="text-[10px] px-1.5 py-0.5 rounded-md"
              :class="route.path === item.path ? 'bg-white/20 text-white' : 'bg-amber-100 text-amber-800'"
            >
              管理
            </span>
          </RouterLink>
        </nav>
      </div>

      <!-- 4 预设角色一键切换区 -->
      <div class="mt-6 pt-4 border-t border-slate-200/70">
        <div class="text-xs font-semibold text-slate-500 uppercase tracking-wider mb-2.5">
          四维权限 · 预设角色切换
        </div>
        <div class="grid grid-cols-2 gap-2">
          <button
            v-for="role in auth.presetRoles"
            :key="role.userCode"
            type="button"
            class="text-left p-2.5 rounded-xl border transition-all text-xs"
            :class="
              auth.currentUser?.userCode === role.userCode
                ? 'bg-slate-900 text-white border-slate-900 shadow-sm'
                : 'bg-white/70 text-slate-700 border-slate-200 hover:border-blue-400 hover:bg-white'
            "
            @click="handleRoleSwitch(role.userCode)"
          >
            <div class="font-semibold truncate">{{ role.displayName }}</div>
            <div
              class="text-[11px] truncate mt-0.5"
              :class="auth.currentUser?.userCode === role.userCode ? 'text-blue-200' : 'text-slate-500'"
            >
              {{ role.roleName }}
            </div>
          </button>
        </div>
      </div>
    </aside>

    <!-- 右侧主内容区 -->
    <main class="flex-1 flex flex-col gap-4 min-w-0">
      <!-- 顶部组织上下文与安全状态条 -->
      <header class="glass-card px-5 py-3.5 flex flex-wrap items-center justify-between gap-3">
        <div v-if="auth.currentUser" class="flex items-center gap-3">
          <div
            class="w-10 h-10 rounded-full bg-gradient-to-br from-blue-600 to-indigo-600 text-white font-bold flex items-center justify-center shadow"
          >
            {{ auth.currentUser.avatarBadge }}
          </div>
          <div>
            <div class="flex items-center gap-2 flex-wrap">
              <span class="font-semibold text-slate-900">{{ auth.currentUser.displayName }}</span>
              <span class="text-xs px-2 py-0.5 rounded-full bg-blue-100 text-blue-800 font-medium">
                {{ auth.currentUser.roleName }}
              </span>
              <span
                v-if="auth.currentUser.sodReadonly"
                class="text-xs px-2 py-0.5 rounded-full bg-amber-100 text-amber-900 font-medium"
              >
                SoD 监管只读
              </span>
            </div>
            <div class="text-xs text-slate-500 mt-0.5">
              {{ auth.currentUser.groupName }} → {{ auth.currentUser.companyName }} →
              <strong class="text-slate-700">{{ auth.currentUser.depotName }}</strong>
            </div>
          </div>
        </div>
        <div v-else class="text-sm text-amber-700 font-medium">
          正在连接白泽后端服务（请确认 PostgreSQL 与 Spring Boot 3 已启动）...
        </div>

        <div class="flex items-center gap-2 text-xs">
          <span
            class="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-full font-medium"
            :class="auth.backendReady ? 'bg-emerald-100 text-emerald-800' : 'bg-rose-100 text-rose-800'"
          >
            <span class="w-2 h-2 rounded-full" :class="auth.backendReady ? 'bg-emerald-500' : 'bg-rose-500'"></span>
            {{ auth.backendReady ? '四维权限网关已就绪' : '后端未连接' }}
          </span>
        </div>
      </header>

      <!-- 全局高对比度红牌越权拦截条 -->
      <div
        v-if="auth.lastIntercept"
        class="red-card-banner px-5 py-4 flex items-start justify-between gap-4"
      >
        <div class="space-y-1">
          <div class="flex items-center gap-2 flex-wrap">
            <span class="px-2 py-0.5 text-xs font-bold rounded bg-white text-red-800">
              红牌拦截 · {{ auth.lastIntercept.code }}
            </span>
            <span v-if="auth.lastIntercept.dimension" class="text-xs text-red-100 font-medium">
              防线：{{ auth.lastIntercept.dimension }}
            </span>
            <span v-if="auth.lastIntercept.traceId" class="text-xs text-red-100 font-mono">
              审计凭证：{{ auth.lastIntercept.traceId }}
            </span>
          </div>
          <p class="text-sm font-medium leading-relaxed">{{ auth.lastIntercept.message }}</p>
        </div>
        <button
          type="button"
          class="text-xs px-2.5 py-1 rounded-lg bg-white/20 hover:bg-white/30 text-white shrink-0"
          @click="auth.setIntercept(null)"
        >
          关闭
        </button>
      </div>

      <!-- 业务视图出口 -->
      <section class="flex-1 min-w-0">
        <RouterView />
      </section>
    </main>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import baizeLogo from '@/assets/baize-logo.png'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()

const allMenuItems = [
  { code: 'workspace', path: '/workspace', label: '智能协同工作台', icon: '⚡', adminOnly: false },
  { code: 'events', path: '/events', label: '事件与工单中心', icon: '📋', adminOnly: false },
  { code: 'knowledge', path: '/knowledge', label: '知识库与规章 Rules', icon: '⚖️', adminOnly: false },
  { code: 'audit', path: '/audit', label: '审计复盘与监管', icon: '🔍', adminOnly: false },
  { code: 'extraction', path: '/extraction', label: '萃取工作台', icon: '🧪', adminOnly: true },
  { code: 'ontology', path: '/ontology', label: '白泽图编排台', icon: '🕸️', adminOnly: true },
  { code: 'governance', path: '/governance', label: '权限治理与优化', icon: '🛡️', adminOnly: true }
]

const visibleMenuItems = computed(() => {
  if (!auth.currentUser) return allMenuItems.slice(0, 3)
  return allMenuItems.filter((item) => auth.hasMenu(item.code))
})

async function handleRoleSwitch(userCode: string) {
  await auth.switchRole(userCode)
  const currentMenu = route.meta.menuCode as string | undefined
  if (currentMenu && !auth.hasMenu(currentMenu)) {
    await router.push('/workspace')
  }
}

onMounted(() => {
  auth.initSession()
})
</script>

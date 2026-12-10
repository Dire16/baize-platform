<template>
  <div class="min-h-screen text-[13.5px] leading-relaxed selection:bg-blue-100 selection:text-blue-900">
    <!-- Public Routes (e.g., /login) render full-screen without App Shell -->
    <template v-if="isPublicRoute">
      <RouterView />
    </template>

    <!-- Authenticated Enterprise App Shell -->
    <template v-else>
      <div class="ambient-canvas"></div>

      <div class="relative z-10 flex flex-col h-screen max-w-[1680px] mx-auto p-3 gap-3">
        <!-- Top Global Command Bar -->
        <header class="glass-bar px-4 py-2.5 flex flex-wrap items-center justify-between gap-3 shrink-0">
          <!-- Brand -->
          <div class="flex items-center gap-3">
            <div class="w-9 h-9 rounded-[10px] overflow-hidden border border-slate-200 shrink-0">
              <img :src="baizeLogo" alt="白泽" class="w-full h-full object-cover" />
            </div>
            <div>
              <div class="flex items-center gap-2">
                <span class="text-[15.5px] font-semibold tracking-[-0.02em] text-slate-900">白泽</span>
                <span class="bz-tag bz-tag-accent text-[10.5px]">晓万物之情，定万象之规</span>
              </div>
              <p class="text-[11px] text-slate-500 -mt-0.5">国企通用业务协同与合规执行底座</p>
            </div>
          </div>

          <!-- Center Switchers (Preserves Demo Quick Switcher) -->
          <div class="flex flex-wrap items-center gap-2">
            <!-- Scenario Segmented Switcher -->
            <div class="glass-segmented flex items-center text-[12px]" title="一键切换集团业务场景模板包">
              <button
                type="button"
                class="seg-btn px-3 py-1 flex items-center gap-1.5"
                :class="auth.scenario === 'bus' ? 'active' : 'text-slate-600'"
                @click="auth.setScenario('bus')"
              >
                <svg class="w-3.5 h-3.5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="1.9">
                  <path stroke-linecap="round" stroke-linejoin="round" d="M8 6v6m8-6v6M4 11h16M5 18h14a2 2 0 002-2V7a3 3 0 00-3-3H6a3 3 0 00-3 3v9a2 2 0 002 2zm2 0v2m10-2v2" />
                </svg>
                公交运营
              </button>
              <button
                type="button"
                class="seg-btn px-3 py-1 flex items-center gap-1.5"
                :class="auth.scenario === 'water' ? 'active' : 'text-slate-600'"
                @click="auth.setScenario('water')"
              >
                <svg class="w-3.5 h-3.5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="1.9">
                  <path stroke-linecap="round" stroke-linejoin="round" d="M12 3.5c-4 5.2-6 8.3-6 11a6 6 0 1012 0c0-2.7-2-5.8-6-11z" />
                </svg>
                水务泵站
              </button>
            </div>

            <!-- Demo Mode Quick Role Switcher (Preserved per user requirement) -->
            <div
              v-if="auth.demoQuickSwitchEnabled && auth.presetRoles.length > 0"
              class="glass-pill px-2.5 py-1 flex items-center gap-1.5"
              title="演示模式：一键快速切换预设身份"
            >
              <span class="text-[11px] font-medium text-slate-500 pl-0.5">演示切换</span>
              <select
                :value="isCurrentUserPreset ? auth.currentUser?.userCode : ''"
                class="bg-transparent text-[12px] font-semibold text-slate-800 focus:outline-none cursor-pointer pr-1"
                @change="onRoleSelect"
              >
                <option v-if="!isCurrentUserPreset && auth.currentUser" value="" disabled>
                  {{ auth.currentUser.displayName }} · {{ auth.currentUser.roleName }}（当前登录）
                </option>
                <option v-for="r in auth.presetRoles" :key="r.userCode" :value="r.userCode">
                  {{ r.displayName }} · {{ r.roleName }}
                </option>
              </select>
            </div>

            <!-- Scope Badge Pill -->
            <div class="glass-pill px-2.5 py-1 text-[11.5px] flex items-center gap-1.5 text-slate-700">
              <svg class="w-3.5 h-3.5 text-blue-600 shrink-0" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
                <path stroke-linecap="round" stroke-linejoin="round" d="M12 15v2m-6 4h12a2 2 0 002-2v-6a2 2 0 00-2-2H6a2 2 0 00-2 2v6a2 2 0 002 2zm10-10V7a4 4 0 00-8 0v4h8z" />
              </svg>
              <span class="text-slate-500">数据域:</span>
              <strong class="text-slate-800">{{ auth.scopeDisplayText }}</strong>
              <span class="text-slate-300">|</span>
              <span class="text-slate-500">知识库:</span>
              <strong class="text-blue-700 tabular">{{ auth.authorizedKbCount }}/{{ auth.totalKbCount }}</strong>
            </div>
          </div>

          <!-- Right Actions & Current User Account Menu -->
          <div class="flex items-center gap-2">
            <button
              type="button"
              class="glass-pill px-2.5 py-1 text-[11.5px] font-medium text-amber-700 hover:bg-amber-50/80 transition flex items-center gap-1.5"
              @click="router.push('/events')"
            >
              <span class="w-2 h-2 rounded-full bg-amber-500"></span>
              交接待办 <span class="tabular font-semibold">{{ auth.handoverCount }}</span>
            </button>

            <button
              type="button"
              class="bz-btn-ghost h-8 px-2.5 text-[11.5px]"
              title="重置前端演示状态"
              @click="auth.resetDemo()"
            >
              <svg class="w-3.5 h-3.5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="1.9">
                <path stroke-linecap="round" stroke-linejoin="round" d="M4 4v5h5M20 20v-5h-5M5.6 15a8 8 0 0013.6 1.5M18.4 9A8 8 0 004.8 7.5" />
              </svg>
              重置
            </button>

            <!-- Logged-in User Account Dropdown -->
            <div v-if="auth.currentUser" class="relative">
              <button
                type="button"
                class="glass-pill pl-1.5 pr-2.5 py-1 flex items-center gap-2 text-left"
                @click="accountMenuOpen = !accountMenuOpen"
              >
                <span class="w-6 h-6 rounded-md bg-blue-50 border border-blue-200 text-blue-700 text-[11.5px] font-semibold flex items-center justify-center">
                  {{ auth.currentUser.avatarBadge || auth.currentUser.displayName.slice(0, 1) }}
                </span>
                <span class="text-[12px] font-semibold text-slate-800 max-w-[96px] truncate">
                  {{ auth.currentUser.displayName }}
                </span>
                <svg class="w-3.5 h-3.5 text-slate-400" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
                  <path stroke-linecap="round" stroke-linejoin="round" d="M19 9l-7 7-7-7" />
                </svg>
              </button>

              <div
                v-if="accountMenuOpen"
                class="fixed inset-0 z-40"
                @click="accountMenuOpen = false"
              ></div>
              <div
                v-if="accountMenuOpen"
                class="absolute right-0 mt-1.5 w-60 bg-white border border-slate-200 rounded-[12px] shadow-lg z-50 p-2 space-y-1 animate-in"
              >
                <div class="px-2.5 py-2 border-b border-slate-100 space-y-0.5">
                  <div class="flex items-center justify-between gap-2">
                    <span class="text-[13px] font-semibold text-slate-900">{{ auth.currentUser.displayName }}</span>
                    <span class="text-[11px] font-mono text-slate-400">@{{ auth.currentUser.username || auth.currentUser.userCode }}</span>
                  </div>
                  <div class="text-[11.5px] text-slate-500 truncate">{{ auth.currentUser.depotName }} · {{ auth.currentUser.jobTitle }}</div>
                  <div class="flex flex-wrap gap-1 pt-1">
                    <span
                      v-for="rn in (auth.currentUser.roleNames?.length ? auth.currentUser.roleNames : [auth.currentUser.roleName])"
                      :key="rn"
                      class="bz-tag text-[10px]"
                    >
                      {{ rn }}
                    </span>
                  </div>
                </div>
                <button
                  type="button"
                  class="w-full text-left px-2.5 py-1.5 rounded-lg text-[12px] text-slate-700 hover:bg-slate-100 flex items-center gap-2"
                  @click="openChangePwdModal"
                >
                  <svg class="w-3.5 h-3.5 text-slate-500" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="1.9">
                    <path stroke-linecap="round" stroke-linejoin="round" d="M15 7a2 2 0 012 2m4 0a6 6 0 01-7.743 5.743L11 17H9v2H7v2H4a1 1 0 01-1-1v-2.586a1 1 0 01.293-.707l5.964-5.964A6 6 0 1121 9z" />
                  </svg>
                  修改登录密码
                </button>
                <button
                  type="button"
                  class="w-full text-left px-2.5 py-1.5 rounded-lg text-[12px] text-rose-700 hover:bg-rose-50 flex items-center gap-2"
                  @click="handleLogout"
                >
                  <svg class="w-3.5 h-3.5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="1.9">
                    <path stroke-linecap="round" stroke-linejoin="round" d="M17 16l4-4m0 0l-4-4m4 4H7m6 4v1a3 3 0 01-3 3H6a3 3 0 01-3-3V7a3 3 0 013-3h4a3 3 0 013 3v1" />
                  </svg>
                  退出登录
                </button>
              </div>
            </div>
          </div>
        </header>

        <!-- Main Body -->
        <div class="flex-1 flex gap-3 min-h-0">
          <!-- Left Navigation Rail -->
          <aside class="glass-panel w-[218px] shrink-0 p-3 flex-col justify-between hidden md:flex">
            <div class="space-y-1.5 overflow-y-auto pr-0.5">
              <div class="px-3 pt-1 pb-2 text-[11px] font-semibold uppercase tracking-wider text-slate-400">
                功能工作区
              </div>
              <nav class="space-y-1">
                <button
                  v-for="item in visibleMenuItems"
                  :key="item.code"
                  type="button"
                  class="nav-item w-full px-3 py-2 flex items-center gap-2.5 text-left text-[13px] font-medium"
                  :class="route.path === item.path ? 'active' : 'text-slate-600'"
                  @click="router.push(item.path)"
                >
                  <svg class="w-4 h-4 shrink-0" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="1.9">
                    <path stroke-linecap="round" stroke-linejoin="round" :d="item.iconPath" />
                  </svg>
                  <span class="truncate">{{ item.label }}</span>
                  <span
                    v-if="item.code === 'knowledge'"
                    class="ml-auto bz-tag text-[10px]"
                  >
                    Rules
                  </span>
                  <span
                    v-else-if="item.code === 'governance' && hasPendingOpt"
                    class="ml-auto w-2 h-2 rounded-full bg-blue-600 shrink-0"
                  ></span>
                </button>
              </nav>
            </div>

            <!-- Bottom Role Permission Summary -->
            <div class="space-y-2.5 pt-2">
              <div v-if="auth.currentUser" class="rounded-[10px] bg-slate-50 border border-slate-200 p-3 space-y-1.5">
                <div class="flex items-center justify-between">
                  <span class="text-[11.5px] font-semibold text-slate-700">当前岗位授权摘要</span>
                  <span class="bz-tag bz-tag-accent text-[10px]">四维鉴权</span>
                </div>
                <div class="text-[11.5px] text-slate-500 space-y-0.5">
                  <div class="truncate">• 部门：{{ auth.currentUser.depotName }}</div>
                  <div class="truncate">• 角色：{{ (auth.currentUser.roleNames?.length ? auth.currentUser.roleNames.join('、') : auth.currentUser.roleName) }}</div>
                  <div>• 数据源：{{ auth.currentUser.allowedDatasources.includes('ALL') ? '全平台' : `${auth.currentUser.allowedDatasources.length} 个` }} · 知识库 {{ auth.authorizedKbCount }}/{{ auth.totalKbCount }}</div>
                  <div>• Action：{{ auth.currentUser.allowedActions.includes('ALL') ? '全部' : `${auth.currentUser.allowedActions.length} 项` }}</div>
                </div>
              </div>
              <div class="px-1.5 flex items-center justify-between text-[11px] text-slate-400">
                <span>白泽平台 V1.4</span>
                <span
                  class="flex items-center gap-1 font-medium"
                  :class="auth.backendReady ? 'text-emerald-600' : 'text-rose-600'"
                >
                  <span class="w-1.5 h-1.5 rounded-full" :class="auth.backendReady ? 'bg-emerald-500' : 'bg-rose-500'"></span>
                  {{ auth.backendReady ? '四维网关在线' : '后端未连接' }}
                </span>
              </div>
            </div>
          </aside>

          <!-- Mobile Nav Strip -->
          <div class="md:hidden fixed bottom-3 left-3 right-3 z-40 bz-surface px-2 py-1.5 flex items-center justify-around gap-1 overflow-x-auto">
            <button
              v-for="item in visibleMenuItems"
              :key="item.code"
              type="button"
              class="px-2.5 py-1.5 rounded-lg text-[11.5px] font-medium whitespace-nowrap"
              :class="route.path === item.path ? 'bg-blue-700 text-white' : 'text-slate-600'"
              @click="router.push(item.path)"
            >
              {{ item.shortLabel }}
            </button>
          </div>

          <!-- Main Viewport Container -->
          <main class="flex-1 min-w-0 min-h-0 flex flex-col">
            <RouterView />
          </main>
        </div>
      </div>

      <!-- Change Password Modal -->
      <div
        v-if="changePwdOpen"
        class="fixed inset-0 z-50 flex items-center justify-center modal-scrim p-4"
        @click.self="changePwdOpen = false"
      >
        <div class="w-full max-w-md glass-modal p-5 space-y-4 animate-in">
          <div class="flex items-start justify-between border-b border-slate-200 pb-3">
            <div>
              <h3 class="text-[15px] font-semibold text-slate-900">修改个人登录密码</h3>
              <p class="text-[11.5px] text-slate-500 mt-0.5">
                当前账号：{{ auth.currentUser?.displayName }}（@{{ auth.currentUser?.username }}）
              </p>
            </div>
            <button type="button" class="bz-btn-ghost w-7 h-7 text-slate-400" @click="changePwdOpen = false">✕</button>
          </div>

          <form class="space-y-3 text-[12.5px]" @submit.prevent="submitChangePassword">
            <label class="block space-y-1">
              <span class="font-medium text-slate-700">当前原密码</span>
              <input v-model="pwdForm.oldPassword" type="password" class="bz-input w-full h-9 px-3" required />
            </label>
            <label class="block space-y-1">
              <span class="font-medium text-slate-700">新密码（至少 6 位）</span>
              <input v-model="pwdForm.newPassword" type="password" minlength="6" class="bz-input w-full h-9 px-3" required />
            </label>
            <label class="block space-y-1">
              <span class="font-medium text-slate-700">确认新密码</span>
              <input v-model="pwdForm.confirmPassword" type="password" minlength="6" class="bz-input w-full h-9 px-3" required />
            </label>
            <div v-if="pwdError" class="rounded-lg bg-rose-50 border border-rose-200 px-3 py-2 text-[12px] text-rose-700">
              {{ pwdError }}
            </div>
            <div class="flex justify-end gap-2 pt-2 border-t border-slate-200">
              <button type="button" class="bz-btn-secondary h-8 px-3.5 text-[12px]" @click="changePwdOpen = false">
                取消
              </button>
              <button type="submit" class="bz-btn-primary h-8 px-4 text-[12px]" :disabled="pwdSubmitting">
                {{ pwdSubmitting ? '保存中...' : '确认修改' }}
              </button>
            </div>
          </form>
        </div>
      </div>
    </template>

    <!-- High-Contrast Floating Toast Container -->
    <div class="fixed top-5 left-1/2 -translate-x-1/2 z-[60] flex flex-col items-center gap-2 pointer-events-none">
      <div
        v-for="t in auth.toasts"
        :key="t.id"
        class="toast-pill animate-in"
        :class="`toast-${t.tone}`"
      >
        <span class="w-1.5 h-1.5 rounded-full bg-white/90"></span>
        <span>{{ t.message }}</span>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { extractErrorMessage } from '@/api/http'
import baizeLogo from '@/assets/baize-logo.png'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()

const accountMenuOpen = ref(false)
const changePwdOpen = ref(false)
const pwdSubmitting = ref(false)
const pwdError = ref('')
const pwdForm = reactive({
  oldPassword: '',
  newPassword: '',
  confirmPassword: ''
})

const isPublicRoute = computed(() => Boolean(route.meta.public))

const isCurrentUserPreset = computed(() =>
  Boolean(auth.currentUser && auth.presetRoles.some((r) => r.userCode === auth.currentUser?.userCode))
)

const allMenuItems = [
  {
    code: 'workspace',
    path: '/workspace',
    label: '智能协同工作台',
    shortLabel: '工作台',
    iconPath: 'M8 10h.01M12 10h.01M16 10h.01M9 16H5a2 2 0 01-2-2V6a2 2 0 012-2h14a2 2 0 012 2v8a2 2 0 01-2 2h-5l-5 5v-5z'
  },
  {
    code: 'events',
    path: '/events',
    label: '事件与工单中心',
    shortLabel: '工单',
    iconPath: 'M9 5H7a2 2 0 00-2 2v12a2 2 0 002 2h10a2 2 0 002-2V7a2 2 0 00-2-2h-2M9 5a2 2 0 002 2h2a2 2 0 002-2M9 5a2 2 0 012-2h2a2 2 0 012 2'
  },
  {
    code: 'knowledge',
    path: '/knowledge',
    label: '知识库与规章 Rules',
    shortLabel: '规章库',
    iconPath: 'M12 6.253v13m0-13C10.832 5.477 9.246 5 7.5 5S4.168 5.477 3 6.253v13C4.168 18.477 5.754 18 7.5 18s3.332.477 4.5 1.253m0-13C13.168 5.477 14.754 5 16.5 5c1.747 0 3.332.477 4.5 1.253v13C19.832 18.477 18.247 18 16.5 18c-1.746 0-3.332.477-4.5 1.253'
  },
  {
    code: 'extraction',
    path: '/extraction',
    label: '萃取工作台',
    shortLabel: '萃取',
    iconPath: 'M19 11a7 7 0 01-7 7m0 0a7 7 0 01-7-7m7 7v4m0 0H8m4 0h4m-4-8a3 3 0 01-3-3V5a3 3 0 116 0v6a3 3 0 01-3 3z'
  },
  {
    code: 'audit',
    path: '/audit',
    label: '审计与监管复盘',
    shortLabel: '审计',
    iconPath: 'M9 12l2 2 4-4m5.618-4.016A11.955 11.955 0 0112 2.944a11.955 11.955 0 01-8.618 3.04A12.02 12.02 0 003 9c0 5.591 3.824 10.29 9 11.622 5.176-1.332 9-6.03 9-11.622 0-1.042-.133-2.052-.382-3.016z'
  },
  {
    code: 'ontology',
    path: '/ontology',
    label: '本体与能力编排',
    shortLabel: '本体',
    iconPath: 'M19.428 15.428a2 2 0 00-1.022-.547l-2.387-.477a6 6 0 00-3.86.517l-.318.158a6 6 0 01-3.86.517L6.05 15.21a2 2 0 00-1.806.547M8 4h8l-1 1v5.172a2 2 0 00.586 1.414l5 5c1.26 1.26.367 3.414-1.415 3.414H4.828c-1.782 0-2.674-2.154-1.414-3.414l5-5A2 2 0 009 10.172V5L8 4z'
  },
  {
    code: 'iam',
    path: '/iam',
    label: '用户与角色管理',
    shortLabel: '用户角色',
    iconPath: 'M17 20h5v-2a3 3 0 00-5.356-1.857M17 20H7m10 0v-2c0-.656-.126-1.283-.356-1.857M7 20H2v-2a3 3 0 015.356-1.857M7 20v-2c0-.656.126-1.283.356-1.857m0 0a5.002 5.002 0 019.288 0M15 7a3 3 0 11-6 0 3 3 0 016 0z'
  },
  {
    code: 'governance',
    path: '/governance',
    label: '权限与自我优化',
    shortLabel: '治理',
    iconPath: 'M12 6V4m0 2a2 2 0 100 4m0-4a2 2 0 110 4m-6 8a2 2 0 100-4m0 4a2 2 0 110-4m0 4v2m0-6V4m6 6v10m6-2a2 2 0 100-4m0 4a2 2 0 110-4m0 4v2m0-6V4'
  }
]

const visibleMenuItems = computed(() => {
  if (!auth.currentUser) return []
  return allMenuItems.filter((item) => auth.hasMenu(item.code))
})

const hasPendingOpt = computed(() => auth.processImprovements.some((p) => p.status === 'pending'))

async function onRoleSelect(e: Event) {
  const userCode = (e.target as HTMLSelectElement).value
  if (!userCode) return
  try {
    await auth.switchRole(userCode)
    const currentMenu = route.meta.menuCode as string | undefined
    if (currentMenu && !auth.hasMenu(currentMenu)) {
      await router.push('/workspace')
    }
  } catch (err) {
    auth.showToast(extractErrorMessage(err, '切换演示身份失败'), 'danger')
  }
}

function openChangePwdModal() {
  accountMenuOpen.value = false
  pwdForm.oldPassword = ''
  pwdForm.newPassword = ''
  pwdForm.confirmPassword = ''
  pwdError.value = ''
  changePwdOpen.value = true
}

async function submitChangePassword() {
  pwdError.value = ''
  if (pwdForm.newPassword !== pwdForm.confirmPassword) {
    pwdError.value = '两次输入的新密码不一致'
    return
  }
  pwdSubmitting.value = true
  try {
    await auth.changePassword(pwdForm.oldPassword, pwdForm.newPassword)
    changePwdOpen.value = false
  } catch (err) {
    pwdError.value = extractErrorMessage(err, '修改密码失败')
  } finally {
    pwdSubmitting.value = false
  }
}

async function handleLogout() {
  accountMenuOpen.value = false
  await auth.logout()
  await router.replace('/login')
}
</script>

<template>
  <div class="min-h-screen text-[13.5px] leading-relaxed selection:bg-blue-100 selection:text-blue-900">
    <!-- Public Routes (e.g., /login) render full-screen without App Shell -->
    <template v-if="isPublicRoute">
      <RouterView />
    </template>

    <!-- Authenticated Enterprise App Shell -->
    <template v-else>
      <div class="ambient-canvas"></div>

      <div class="relative z-10 flex flex-col h-screen max-w-[1680px] mx-auto p-2 md:p-3 gap-2 md:gap-3">
        <!-- Top Global Command Bar -->
        <header class="glass-bar px-2 sm:px-4 py-2.5 flex items-center justify-between gap-1 relative z-30 shrink-0">
          <!-- Brand -->
          <div class="flex items-center gap-3">
            <div class="w-9 h-9 rounded-[10px] overflow-hidden border border-slate-200 shrink-0">
              <img :src="baizeLogo" alt="白泽" class="w-full h-full object-cover" />
            </div>
            <div>
              <div class="flex items-center gap-2">
                <span class="text-[15.5px] max-sm:hidden font-semibold tracking-[-0.02em] text-slate-900">白泽</span>
                <span class="max-lg:hidden text-[11.5px] text-slate-500">晓万物之情，定万象之规</span>
              </div>
            </div>
          </div>

          <div class="flex items-center gap-1.5 min-w-0">
            <WorkspaceBar />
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
                <span class="text-[12px] font-semibold text-slate-800 max-sm:hidden max-w-[96px] truncate">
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
                <details class="px-2.5 py-1.5 text-xs text-slate-600">
                  <summary class="cursor-pointer">我的权限</summary>
                  <div class="pt-2 leading-6">{{ auth.scopeDisplayText }}<br>已授权知识库 {{ auth.authorizedKbCount }} 个</div>
                </details>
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
          <aside class="glass-panel w-[176px] xl:w-[202px] shrink-0 p-3 flex-col justify-between hidden md:flex">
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
                  <span v-if="item.code==='events' && auth.messageCount" class="ml-auto rounded-full px-1.5 text-[11px] text-white bg-blue-700" title="待办协同消息">{{auth.messageCount}}</span>
                </button>
              </nav>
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
              <b v-if="item.code==='events' && auth.messageCount">{{auth.messageCount}}</b>
            </button>
          </div>

          <!-- Main Viewport Container -->
          <main class="flex-1 min-w-0 min-h-0 flex flex-col max-md:pb-16">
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
import { computed, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import http, { extractErrorMessage } from '@/api/http'
import WorkspaceBar from '@/components/workspace/WorkspaceBar.vue'
import baizeLogo from '@/assets/baize-logo.png'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()

watch([()=>auth.currentUser,()=>route.path],([user,path],previous,onCleanup)=>{
  if(user!==previous?.[0])auth.messageCount=0
  if(!user || !auth.hasMenu('events') || path==='/events')return
  const controller=new AbortController()
  async function refresh(){
    if(document.hidden)return
    try{
      const {data}=await http.get('/events/messages/count',{signal:controller.signal})
      if(!controller.signal.aborted)auth.messageCount=data.data
    }catch{ /* Recheck when the page becomes visible or the next interval fires. */ }
  }
  void refresh()
  const timer=setInterval(refresh,30000)
  document.addEventListener('visibilitychange',refresh)
  onCleanup(()=>{
    controller.abort()
    clearInterval(timer)
    document.removeEventListener('visibilitychange',refresh)
  })
},{immediate:true})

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
    label: '知识库与规章',
    shortLabel: '知识库',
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
    label: '系统管理',
    shortLabel: '系统',
    iconPath: 'M10.325 4.317c.426-1.756 2.924-1.756 3.35 0a1.724 1.724 0 002.573 1.066c1.543-.94 3.31.826 2.37 2.37a1.724 1.724 0 001.065 2.572c1.756.426 1.756 2.924 0 3.35a1.724 1.724 0 00-1.066 2.573c.94 1.543-.826 3.31-2.37 2.37a1.724 1.724 0 00-2.572 1.065c-.426 1.756-2.924 1.756-3.35 0a1.724 1.724 0 00-2.573-1.066c-1.543.94-3.31-.826-2.37-2.37a1.724 1.724 0 00-1.065-2.572c-1.756-.426-1.756-2.924 0-3.35a1.724 1.724 0 001.066-2.573c-.94-1.543.826-3.31 2.37-2.37.996.608 2.296.07 2.572-1.065z M15 12a3 3 0 11-6 0 3 3 0 016 0z'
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

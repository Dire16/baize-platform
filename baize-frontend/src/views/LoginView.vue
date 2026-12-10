<template>
  <div class="min-h-screen bg-[#F7F8FA] flex items-center justify-center p-4">
    <div class="w-full max-w-[920px] bg-white border border-slate-200 rounded-[14px] shadow-[0_8px_30px_rgba(15,23,42,0.06)] overflow-hidden grid grid-cols-1 md:grid-cols-12">
      <!-- Left Brand & Architecture Panel -->
      <div class="md:col-span-5 bg-[#F8FAFC] border-b md:border-b-0 md:border-r border-slate-200 p-7 flex flex-col justify-between gap-6">
        <div class="space-y-5">
          <div class="flex items-center gap-3">
            <div class="w-11 h-11 rounded-[12px] overflow-hidden border border-slate-200 shadow-xs shrink-0">
              <img :src="baizeLogo" alt="白泽" class="w-full h-full object-cover" />
            </div>
            <div>
              <div class="flex items-center gap-2">
                <span class="text-[18px] font-semibold tracking-[-0.02em] text-slate-900">白泽平台</span>
                <span class="bz-tag bz-tag-accent text-[10.5px]">Enterprise</span>
              </div>
              <p class="text-[11.5px] text-slate-500 mt-0.5">晓万物之情，定万象之规</p>
            </div>
          </div>

          <div class="space-y-1.5">
            <h1 class="text-[15px] font-semibold text-slate-900">国企通用业务协同与合规执行底座</h1>
            <p class="text-[12.5px] text-slate-500 leading-relaxed">
              融合树形组织部门隔离、角色权限模板、白泽图本体编排与 SpEL 强制规章引擎。
            </p>
          </div>

          <div class="space-y-2.5 pt-1">
            <div class="rounded-[10px] bg-white border border-slate-200 p-3 flex items-start gap-2.5">
              <span class="w-5 h-5 rounded-md bg-blue-50 text-blue-700 border border-blue-200 flex items-center justify-center text-[11px] font-semibold shrink-0 mt-0.5">1</span>
              <div>
                <div class="text-[12.5px] font-semibold text-slate-800">部门树 + 四维硬隔离</div>
                <div class="text-[11.5px] text-slate-500">数据源、部门/场站 ABAC、知识库 KB-ACL 与 Action SoD 后端强制鉴权。</div>
              </div>
            </div>
            <div class="rounded-[10px] bg-white border border-slate-200 p-3 flex items-start gap-2.5">
              <span class="w-5 h-5 rounded-md bg-blue-50 text-blue-700 border border-blue-200 flex items-center justify-center text-[11px] font-semibold shrink-0 mt-0.5">2</span>
              <div>
                <div class="text-[12.5px] font-semibold text-slate-800">RBAC 角色模板实时联动</div>
                <div class="text-[11.5px] text-slate-500">支持一岗多责、自定义角色与临时跨区授权，禁用账号即刻失效。</div>
              </div>
            </div>
            <div class="rounded-[10px] bg-white border border-slate-200 p-3 flex items-start gap-2.5">
              <span class="w-5 h-5 rounded-md bg-blue-50 text-blue-700 border border-blue-200 flex items-center justify-center text-[11px] font-semibold shrink-0 mt-0.5">3</span>
              <div>
                <div class="text-[12.5px] font-semibold text-slate-800">全链路不可篡改审计</div>
                <div class="text-[11.5px] text-slate-500">登录、越权拦截、规则校验与写回操作全量留痕可回溯。</div>
              </div>
            </div>
          </div>
        </div>

        <div class="flex items-center justify-between text-[11.5px] text-slate-400 pt-2 border-t border-slate-200/80">
          <span>白泽 V1.4 · RBAC+ABAC</span>
          <span class="flex items-center gap-1.5 font-medium" :class="auth.backendReady ? 'text-emerald-700' : 'text-rose-600'">
            <span class="w-1.5 h-1.5 rounded-full" :class="auth.backendReady ? 'bg-emerald-500' : 'bg-rose-500'"></span>
            {{ auth.backendReady ? '网关在线' : '后端未连接' }}
          </span>
        </div>
      </div>

      <!-- Right Login Form Panel -->
      <div class="md:col-span-7 p-7 sm:p-8 flex flex-col justify-between gap-6">
        <div class="space-y-5">
          <div>
            <h2 class="text-[18px] font-semibold text-slate-900 tracking-[-0.015em]">账号登录</h2>
            <p class="text-[12.5px] text-slate-500 mt-1">请输入员工登录账号与密码进入对应权限工作台</p>
          </div>

          <form class="space-y-4" @submit.prevent="handleLogin">
            <div class="space-y-1.5">
              <label class="block text-[12.5px] font-medium text-slate-700">登录账号 / 员工编码</label>
              <input
                v-model="form.username"
                type="text"
                autocomplete="username"
                placeholder="例如：admin、zhang、li、wang"
                class="bz-input w-full h-10 px-3 text-[13px]"
                required
              />
            </div>

            <div class="space-y-1.5">
              <div class="flex items-center justify-between">
                <label class="block text-[12.5px] font-medium text-slate-700">登录密码</label>
                <span v-if="auth.demoQuickSwitchEnabled" class="text-[11px] text-slate-400">
                  演示账号默认密码：<code class="font-mono text-slate-600">Baize@2026</code>
                </span>
              </div>
              <div class="relative">
                <input
                  v-model="form.password"
                  :type="showPassword ? 'text' : 'password'"
                  autocomplete="current-password"
                  placeholder="请输入密码"
                  class="bz-input w-full h-10 pl-3 pr-14 text-[13px]"
                  required
                />
                <button
                  type="button"
                  class="absolute right-2 top-1/2 -translate-y-1/2 bz-btn-ghost h-7 px-2 text-[11.5px]"
                  @click="showPassword = !showPassword"
                >
                  {{ showPassword ? '隐藏' : '显示' }}
                </button>
              </div>
            </div>

            <div
              v-if="errorMsg"
              class="rounded-[8px] bg-rose-50 border border-rose-200 px-3 py-2 text-[12px] text-rose-700 flex items-start gap-2"
            >
              <span class="w-1.5 h-1.5 rounded-full bg-rose-500 mt-1.5 shrink-0"></span>
              <span>{{ errorMsg }}</span>
            </div>

            <button
              type="submit"
              class="bz-btn-primary w-full h-10 text-[13px]"
              :disabled="submitting || !form.username.trim() || !form.password"
            >
              {{ submitting ? '正在验证身份...' : '登录工作台' }}
            </button>
          </form>
        </div>

        <!-- Optional Demo Mode Quick Login Section -->
        <div
          v-if="auth.demoQuickSwitchEnabled && auth.presetRoles.length > 0"
          class="pt-4 border-t border-slate-200 space-y-2.5"
        >
          <div class="flex items-center justify-between">
            <span class="text-[12px] font-semibold text-slate-700">演示模式 · 一键快捷登录</span>
            <span class="bz-tag text-[10.5px]">顶部栏保留实时切换</span>
          </div>
          <div class="grid grid-cols-1 sm:grid-cols-2 gap-2">
            <button
              v-for="u in auth.presetRoles"
              :key="u.userCode"
              type="button"
              class="bz-card bz-card-interactive p-2.5 text-left flex items-center gap-2.5 disabled:opacity-60"
              :disabled="submitting"
              @click="handleDemoLogin(u.userCode)"
            >
              <div class="w-8 h-8 rounded-lg bg-blue-50 border border-blue-200 text-blue-700 font-semibold text-[12.5px] flex items-center justify-center shrink-0">
                {{ u.avatarBadge || u.displayName.slice(0, 1) }}
              </div>
              <div class="min-w-0 flex-1">
                <div class="flex items-center gap-1.5">
                  <span class="text-[12.5px] font-semibold text-slate-900 truncate">{{ u.displayName }}</span>
                  <span class="text-[10.5px] font-mono text-slate-400">@{{ u.username || u.userCode }}</span>
                </div>
                <div class="text-[11px] text-slate-500 truncate">{{ u.roleName }} · {{ u.depotName }}</div>
              </div>
            </button>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { extractErrorMessage } from '@/api/http'
import baizeLogo from '@/assets/baize-logo.png'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()

const form = reactive({
  username: 'admin',
  password: ''
})
const showPassword = ref(false)
const submitting = ref(false)
const errorMsg = ref('')

function resolveRedirectTarget(): string {
  const redir = route.query.redirect
  if (typeof redir === 'string' && redir.startsWith('/') && redir !== '/login') {
    return redir
  }
  return '/workspace'
}

async function handleLogin() {
  errorMsg.value = ''
  submitting.value = true
  try {
    await auth.loginWithPassword(form.username, form.password)
    await router.replace(resolveRedirectTarget())
  } catch (err) {
    errorMsg.value = extractErrorMessage(err, '登录失败，请检查账号和密码')
  } finally {
    submitting.value = false
  }
}

async function handleDemoLogin(userCode: string) {
  errorMsg.value = ''
  submitting.value = true
  try {
    await auth.switchRole(userCode)
    await router.replace(resolveRedirectTarget())
  } catch (err) {
    errorMsg.value = extractErrorMessage(err, '演示快捷登录失败')
  } finally {
    submitting.value = false
  }
}

onMounted(async () => {
  await auth.initSession()
  if (auth.isAuthenticated) {
    await router.replace('/workspace')
  }
})
</script>

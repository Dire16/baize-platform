<template>
  <div
    class="min-h-screen bg-[#F0F4F9] bg-cover bg-center bg-no-repeat text-[#1F1F1F] flex flex-col items-center justify-center px-4 py-8 selection:bg-[#D3E3FD] selection:text-[#041E49]"
    :style="{ backgroundImage: `url(${loginBg})` }"
  >
    <!-- Main Google-style Surface Card -->
    <div
      class="w-full max-w-[940px] bg-white/95 backdrop-blur-[8px] border border-white/80 rounded-[28px] relative overflow-hidden transition-shadow duration-300 shadow-[0_8px_32px_rgba(15,23,42,0.06),0_1px_3px_rgba(15,23,42,0.04)]"
    >
      <!-- Google-style Linear Indeterminate Progress Bar -->
      <div
        v-if="submitting"
        class="absolute top-0 left-0 right-0 h-[3px] bg-[#D3E3FD] overflow-hidden z-10"
      >
        <div class="g-progress-bar h-full bg-[#0B57D0]"></div>
      </div>

      <div class="px-7 py-9 sm:px-10 sm:py-10 md:px-11 md:py-10 grid grid-cols-1 md:grid-cols-12 gap-8 md:gap-12 md:min-h-[388px]">
        <!-- Left Column: Brand Mark & Minimal Heading -->
        <div class="md:col-span-5 flex flex-col justify-between">
          <div>
            <img
              :src="baizeLogo"
              alt="白泽"
              class="w-12 h-12 rounded-[14px] object-cover"
            />
            <h1 class="mt-6 text-[32px] leading-[40px] font-normal tracking-[-0.02em] text-[#1F1F1F]">
              {{ viewMode === 'accounts' ? '选择账号' : '登录' }}
            </h1>
            <p class="mt-3 text-[15px] leading-[22px] text-[#444746]">
              {{ viewMode === 'accounts' ? '继续前往 白泽工作台' : '使用您的白泽账号继续' }}
            </p>
          </div>

          <div
            v-if="!auth.backendReady"
            class="mt-6 md:mt-0 inline-flex items-center gap-2 text-[12px] text-[#B3261E] bg-[#FCE8E6] rounded-full px-3 py-1.5 w-fit"
          >
            <span class="w-1.5 h-1.5 rounded-full bg-[#B3261E]"></span>
            <span>后端服务未连接</span>
          </div>
        </div>

        <!-- Right Column: Form or Google-style Account Picker -->
        <div class="md:col-span-7 flex flex-col justify-between md:pt-14">
          <!-- Mode 1: Password Sign-in Form -->
          <form
            v-if="viewMode === 'password'"
            class="flex flex-col justify-between flex-1 gap-8"
            @submit.prevent="handleLogin"
          >
            <div class="space-y-5">
              <!-- Username Outlined Floating Input -->
              <div class="g-field">
                <input
                  id="baize-username"
                  v-model="form.username"
                  type="text"
                  autocomplete="username"
                  placeholder=" "
                  required
                  :disabled="submitting"
                  :class="['g-input peer', errorMsg ? 'g-input-error' : '']"
                />
                <label for="baize-username" class="g-label">
                  登录账号或员工编码
                </label>
              </div>

              <!-- Password Outlined Floating Input -->
              <div class="space-y-2.5">
                <div class="g-field">
                  <input
                    id="baize-password"
                    v-model="form.password"
                    :type="showPassword ? 'text' : 'password'"
                    autocomplete="current-password"
                    placeholder=" "
                    required
                    :disabled="submitting"
                    :class="['g-input peer', errorMsg ? 'g-input-error' : '']"
                  />
                  <label for="baize-password" class="g-label">
                    输入您的密码
                  </label>
                </div>

                <!-- Show Password Checkbox & Subtle Demo Password Fill -->
                <div class="flex items-center justify-between pt-0.5">
                  <label class="inline-flex items-center gap-2.5 cursor-pointer select-none group">
                    <input
                      v-model="showPassword"
                      type="checkbox"
                      class="w-4 h-4 rounded-[3px] border-[#747775] text-[#0B57D0] focus:ring-[#0B57D0] focus:ring-offset-0 cursor-pointer accent-[#0B57D0]"
                    />
                    <span class="text-[13.5px] text-[#444746] group-hover:text-[#1F1F1F] transition-colors">
                      显示密码
                    </span>
                  </label>

                  <button
                    v-if="auth.demoQuickSwitchEnabled && !form.password"
                    type="button"
                    class="text-[12.5px] font-medium text-[#0B57D0] hover:bg-[#0B57D0]/[0.06] rounded-full px-2.5 py-1 transition-colors"
                    @click="fillDemoPassword"
                  >
                    填入演示密码
                  </button>
                </div>
              </div>

              <!-- Inline Error Message (Google style) -->
              <div
                v-if="errorMsg"
                role="alert"
                class="flex items-start gap-2 text-[12.5px] leading-[18px] text-[#B3261E]"
              >
                <svg class="w-4 h-4 mt-0.5 shrink-0" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
                  <path d="M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm1 15h-2v-2h2v2zm0-4h-2V7h2v6z" />
                </svg>
                <span>{{ errorMsg }}</span>
              </div>
            </div>

            <!-- Action Row -->
            <div class="flex items-center justify-between gap-4 pt-2">
              <button
                v-if="auth.demoQuickSwitchEnabled && auth.presetRoles.length > 0"
                type="button"
                class="text-[14px] font-medium text-[#0B57D0] hover:bg-[#0B57D0]/[0.08] active:bg-[#0B57D0]/[0.12] rounded-full px-4 h-10 -ml-4 transition-colors"
                :disabled="submitting"
                @click="switchView('accounts')"
              >
                选择演示账号
              </button>
              <span v-else></span>

              <button
                type="submit"
                class="h-10 px-7 rounded-full bg-[#0B57D0] hover:bg-[#0842A0] active:bg-[#062E6F] text-white text-[14px] font-medium tracking-[0.01em] transition-all disabled:opacity-45 disabled:cursor-not-allowed shadow-none hover:shadow-[0_1px_3px_rgba(11,87,208,0.28)]"
                :disabled="submitting || !form.username.trim() || !form.password"
              >
                {{ submitting ? '正在登录...' : '登录' }}
              </button>
            </div>
          </form>

          <!-- Mode 2: Google-style "Choose an account" List -->
          <div
            v-else
            class="flex flex-col justify-between flex-1 -mt-2"
          >
            <div class="divide-y divide-[#E0E2E0] border-t border-b border-[#E0E2E0]">
              <button
                v-for="(u, idx) in auth.presetRoles"
                :key="u.userCode"
                type="button"
                class="w-full py-3.5 px-3 -mx-3 sm:mx-0 sm:px-3 text-left flex items-center gap-3.5 hover:bg-[#F0F4F9] active:bg-[#E1E9F4] transition-colors disabled:opacity-50 group"
                :disabled="submitting"
                @click="handleDemoLogin(u.userCode)"
              >
                <div
                  class="w-9 h-9 rounded-full font-medium text-[14px] flex items-center justify-center shrink-0"
                  :class="avatarPalette[idx % avatarPalette.length]"
                >
                  {{ u.avatarBadge || u.displayName.slice(0, 1) }}
                </div>
                <div class="min-w-0 flex-1">
                  <div class="flex items-center gap-2">
                    <span class="text-[14px] font-medium text-[#1F1F1F] truncate">{{ u.displayName }}</span>
                    <span class="text-[12px] text-[#747775] font-mono truncate">@{{ u.username || u.userCode }}</span>
                  </div>
                  <div class="text-[12.5px] text-[#444746] truncate mt-0.5">
                    {{ u.roleName }} · {{ u.depotName }}
                  </div>
                </div>
                <svg
                  class="w-4 h-4 text-[#747775] opacity-0 group-hover:opacity-100 group-hover:translate-x-0.5 transition-all shrink-0"
                  viewBox="0 0 24 24"
                  fill="none"
                  stroke="currentColor"
                  stroke-width="2"
                  stroke-linecap="round"
                  stroke-linejoin="round"
                >
                  <path d="m9 18 6-6-6-6" />
                </svg>
              </button>

              <!-- "Use another account" Row -->
              <button
                type="button"
                class="w-full py-3.5 px-3 -mx-3 sm:mx-0 sm:px-3 text-left flex items-center gap-3.5 hover:bg-[#F0F4F9] active:bg-[#E1E9F4] transition-colors"
                :disabled="submitting"
                @click="switchView('password')"
              >
                <div class="w-9 h-9 rounded-full border border-[#C4C7C5] text-[#444746] flex items-center justify-center shrink-0">
                  <svg class="w-4 h-4" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
                    <path d="M19 21v-2a4 4 0 0 0-4-4H9a4 4 0 0 0-4 4v2" />
                    <circle cx="12" cy="7" r="4" />
                  </svg>
                </div>
                <span class="text-[14px] font-medium text-[#1F1F1F]">使用其他账号</span>
              </button>
            </div>

            <div
              v-if="errorMsg"
              role="alert"
              class="mt-4 flex items-start gap-2 text-[12.5px] leading-[18px] text-[#B3261E]"
            >
              <svg class="w-4 h-4 mt-0.5 shrink-0" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
                <path d="M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm1 15h-2v-2h2v2zm0-4h-2V7h2v6z" />
              </svg>
              <span>{{ errorMsg }}</span>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- Highlighted Brand Slogan -->
    <footer class="w-full max-w-[940px] mt-7 flex items-center justify-center">
      <div class="inline-flex items-center gap-4 px-5 py-1.5">
        <span class="hidden sm:block h-px w-10 bg-gradient-to-r from-transparent to-[#64748B]/50"></span>
        <p class="baize-slogan text-[16px] sm:text-[18px] font-medium tracking-[0.28em] text-[#1E293B] select-none">
          晓万物之情，定万象之规
        </p>
        <span class="hidden sm:block h-px w-10 bg-gradient-to-l from-transparent to-[#64748B]/50"></span>
      </div>
    </footer>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { extractErrorMessage } from '@/api/http'
import baizeLogo from '@/assets/baize-logo.png'
import loginBg from '@/assets/login-bg.jpg'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()

const viewMode = ref<'password' | 'accounts'>('password')
const form = reactive({
  username: 'admin',
  password: ''
})
const showPassword = ref(false)
const submitting = ref(false)
const errorMsg = ref('')

const avatarPalette = [
  'bg-[#D3E3FD] text-[#041E49]',
  'bg-[#C4EED0] text-[#072711]',
  'bg-[#E8DEF8] text-[#1D192B]',
  'bg-[#FEEFC3] text-[#3F2E00]'
]

function switchView(mode: 'password' | 'accounts') {
  errorMsg.value = ''
  viewMode.value = mode
}

function fillDemoPassword() {
  form.password = 'Baize@2026'
  errorMsg.value = ''
}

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

<style scoped>
/* Google Material 3 Outlined Floating-Label Field */
.g-field {
  position: relative;
}

.g-input {
  width: 100%;
  height: 54px;
  padding: 0 15px;
  font-size: 15px;
  color: #1f1f1f;
  background-color: #ffffff;
  border: 1px solid #747775;
  border-radius: 4px;
  outline: none;
  transition: border-color 150ms ease, box-shadow 150ms ease;
}

.g-input:hover:not(:focus):not(:disabled) {
  border-color: #1f1f1f;
}

.g-input:focus {
  border-color: #0b57d0;
  box-shadow: inset 0 0 0 1px #0b57d0;
}

.g-input-error {
  border-color: #b3261e;
}

.g-input-error:focus {
  border-color: #b3261e;
  box-shadow: inset 0 0 0 1px #b3261e;
}

.g-label {
  position: absolute;
  left: 12px;
  top: 50%;
  transform: translateY(-50%);
  padding: 0 4px;
  font-size: 15px;
  color: #444746;
  background-color: #ffffff;
  pointer-events: none;
  transition: top 150ms cubic-bezier(0.2, 0, 0, 1),
    font-size 150ms cubic-bezier(0.2, 0, 0, 1),
    color 150ms ease;
}

.g-input:focus ~ .g-label,
.g-input:not(:placeholder-shown) ~ .g-label {
  top: 0;
  font-size: 12px;
  font-weight: 500;
}

.g-input:focus ~ .g-label {
  color: #0b57d0;
}

.g-input-error:focus ~ .g-label,
.g-input-error:not(:placeholder-shown) ~ .g-label {
  color: #b3261e;
}

/* Google-style indeterminate linear loader */
.g-progress-bar {
  width: 40%;
  animation: g-indeterminate 1.4s cubic-bezier(0.4, 0, 0.2, 1) infinite;
}

.baize-slogan {
  font-family: "Noto Serif SC", "Source Han Serif SC", "Songti SC", "STSong", "PingFang SC", "Microsoft YaHei", serif;
  text-shadow: 0 1px 12px rgba(255, 255, 255, 0.9);
}

@keyframes g-indeterminate {
  0% {
    transform: translateX(-100%);
  }
  100% {
    transform: translateX(350%);
  }
}
</style>

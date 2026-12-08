import { defineStore } from 'pinia'
import { ref, computed } from 'vue'
import http, { type ApiResponse, type RedCardIntercept } from '@/api/http'

export interface UserContext {
  userCode: string
  displayName: string
  roleCode: string
  roleName: string
  groupName: string
  companyName: string
  depotId: string
  depotName: string
  jobTitle: string
  avatarBadge: string
  allowedMenus: string[]
  allowedDatasources: string[]
  allowedDepotIds: string[]
  rowScopeMode: string
  allowedKbIds: string[]
  allowedActions: string[]
  sodReadonly: boolean
}

export const useAuthStore = defineStore('auth', () => {
  const presetRoles = ref<UserContext[]>([])
  const currentUser = ref<UserContext | null>(null)
  const token = ref<string>(localStorage.getItem('baize_jwt_token') || '')
  const lastIntercept = ref<RedCardIntercept | null>(null)
  const backendReady = ref<boolean>(true)
  const loading = ref<boolean>(false)

  const isAuthenticated = computed(() => Boolean(token.value && currentUser.value))

  function hasMenu(menuCode: string): boolean {
    return Boolean(currentUser.value?.allowedMenus?.includes(menuCode))
  }

  function setIntercept(intercept: RedCardIntercept | null) {
    lastIntercept.value = intercept
  }

  async function initSession() {
    loading.value = true
    try {
      const res = await http.get<ApiResponse<UserContext[]>>('/auth/preset-roles')
      presetRoles.value = res.data.data || []
      backendReady.value = true

      if (token.value) {
        try {
          const meRes = await http.get<ApiResponse<UserContext>>('/auth/me')
          currentUser.value = meRes.data.data
          return
        } catch {
          localStorage.removeItem('baize_jwt_token')
          token.value = ''
        }
      }
      if (presetRoles.value.length > 0) {
        await switchRole(presetRoles.value[0].userCode)
      }
    } catch {
      backendReady.value = false
    } finally {
      loading.value = false
    }
  }

  async function switchRole(userCode: string) {
    lastIntercept.value = null
    const res = await http.post<ApiResponse<{ token: string; user: UserContext }>>('/auth/switch-role', {
      userCode
    })
    token.value = res.data.data.token
    currentUser.value = res.data.data.user
    localStorage.setItem('baize_jwt_token', token.value)
  }

  return {
    presetRoles,
    currentUser,
    token,
    lastIntercept,
    backendReady,
    loading,
    isAuthenticated,
    hasMenu,
    setIntercept,
    initSession,
    switchRole
  }
})

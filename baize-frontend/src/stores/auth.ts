import { defineStore } from 'pinia'
import { ref, computed } from 'vue'
import http, { type ApiResponse, type RedCardIntercept } from '@/api/http'

export interface UserContext {
  userCode: string
  username?: string
  displayName: string
  roleCode: string
  roleName: string
  roleCodes?: string[]
  roleNames?: string[]
  groupName: string
  companyName: string
  deptCode?: string
  depotId: string
  depotName: string
  jobTitle: string
  phone?: string
  email?: string
  avatarBadge: string
  mustChangePassword?: boolean
  demoPreset?: boolean
  allowedMenus: string[]
  allowedDatasources: string[]
  allowedDepotIds: string[]
  rowScopeMode: string
  allowedKbIds: string[]
  allowedActions: string[]
  sodReadonly: boolean
}

export interface ToastItem {
  id: number
  message: string
  tone: 'info' | 'success' | 'danger' | 'amber'
}

export interface ProcessImprovement {
  id: string
  tag: string
  title: string
  bottleneck: string
  effect: string
  status: 'pending' | 'applied'
}

export interface IndustryDomainOption {
  domainCode: string
  domainName: string
  description?: string
  sortOrder?: number
  isSystem?: boolean
  status?: string
}

export interface SystemRoleOption {
  roleCode: string
  roleName: string
  roleCategory?: string
  sodReadonly?: boolean
  isSystem?: boolean
  defaultRowScopeMode?: string
  defaultActions?: string[]
}

const DEFAULT_DEPT_LABEL_MAP: Record<string, string> = {
  DEPOT_WEST: '城西场站',
  DEPOT_EAST: '城东场站',
  STATION_WATER_N1: '水务北一泵站',
  GROUP_HQ: '集团总部监管中心',
  GROUP_IT: '集团数智化中心',
  ALL: '全集团跨场站'
}

const DEFAULT_INDUSTRY_DOMAINS: IndustryDomainOption[] = [
  { domainCode: 'GENERAL', domainName: '全集团通用', sortOrder: 1, isSystem: true, status: 'ACTIVE' },
  { domainCode: 'TRANSIT', domainName: '公交运营', sortOrder: 10, isSystem: true, status: 'ACTIVE' },
  { domainCode: 'WATER', domainName: '水务泵站', sortOrder: 20, isSystem: true, status: 'ACTIVE' },
  { domainCode: 'PARK', domainName: '园区维保', sortOrder: 30, isSystem: false, status: 'ACTIVE' }
]

export const useAuthStore = defineStore('auth', () => {
  const presetRoles = ref<UserContext[]>([])
  const currentUser = ref<UserContext | null>(null)
  const token = ref<string>(localStorage.getItem('baize_jwt_token') || '')
  const demoQuickSwitchEnabled = ref<boolean>(true)
  const sessionInitialized = ref<boolean>(false)
  const deptLabelMap = ref<Record<string, string>>({ ...DEFAULT_DEPT_LABEL_MAP })
  const industryDomains = ref<IndustryDomainOption[]>([...DEFAULT_INDUSTRY_DOMAINS])
  const domainLabelMap = ref<Record<string, string>>({
    GENERAL: '全集团通用',
    TRANSIT: '公交运营',
    WATER: '水务泵站',
    PARK: '园区维保'
  })
  const systemRoles = ref<SystemRoleOption[]>([])
  const scenario = ref<'bus' | 'water'>('bus')
  const lastIntercept = ref<RedCardIntercept | null>(null)
  const backendReady = ref<boolean>(true)
  const loading = ref<boolean>(false)
  const handoverCount = ref<number>(1)
  const totalKbCount = ref<number>(8)
  const authorizedKbCountValue = ref<number | null>(null)
  const toasts = ref<ToastItem[]>([])
  const processImprovements = ref<ProcessImprovement[]>([
    {
      id: 'PROC-01',
      tag: '风险分级绿通',
      title: 'OA 常规请假合规后自动绿通直通（消除 16.4h 排队）',
      bottleneck: '审计 X 光发现 96% 员工常规请假均无异议通过，但平均在科长待办箱积压 16.4 小时。',
      effect: '审批等待 16.4h → 0 秒（RULE-OA-03 前置核验通过即生效并事后抄送）',
      status: 'pending'
    },
    {
      id: 'PROC-02',
      tag: '串联改并联',
      title: '公交高压告警派单同步并联预锁库房高频备件',
      bottleneck: '调度派单 → 维修到场拆检 → 再向库房申请备件，环环串行导致平均空转等待 3.8 小时。',
      effect: '跨部门串行空转 3.8h → 12 分钟，抢修总周期压缩 65%',
      status: 'pending'
    },
    {
      id: 'PROC-03',
      tag: '考勤联动 AB 角',
      title: '审批人休假/超 2 小时未响应自动转办 B 角',
      bottleneck: 'HR 考勤显示审批人外勤或休假时，流程仍在原节点静默阻塞。',
      effect: '消除单点审批血栓，超时积压工单归零',
      status: 'pending'
    }
  ])

  let toastSeq = 1
  let initPromise: Promise<void> | null = null

  const isAuthenticated = computed(() => Boolean(token.value && currentUser.value))

  const scopeDisplayText = computed(() => {
    const u = currentUser.value
    if (!u) return '未登录'
    if (u.allowedDepotIds.includes('ALL')) return '全集团跨场站'
    if (u.allowedDepotIds.length === 0) return u.depotName || '本部门'
    const labels = u.allowedDepotIds.map((d) => deptLabelMap.value[d] || d)
    return labels.length > 3 ? `${labels.slice(0, 2).join('、')} 等 ${labels.length} 域` : labels.join('、')
  })

  const authorizedKbCount = computed(() => {
    if (authorizedKbCountValue.value !== null) return authorizedKbCountValue.value
    const u = currentUser.value
    if (!u) return 0
    if (u.allowedKbIds.includes('ALL')) return totalKbCount.value
    return u.allowedKbIds.length
  })

  function hasMenu(menuCode: string): boolean {
    return Boolean(currentUser.value?.allowedMenus?.includes(menuCode))
  }

  function showToast(message: string, tone: 'info' | 'success' | 'danger' | 'amber' = 'info') {
    const id = toastSeq++
    toasts.value.push({ id, message, tone })
    setTimeout(() => {
      toasts.value = toasts.value.filter((t) => t.id !== id)
    }, 3600)
  }

  function setIntercept(intercept: RedCardIntercept | null) {
    lastIntercept.value = intercept
    if (intercept) {
      showToast(`红牌拦截 [${intercept.code}]：${intercept.dimension || '四维权限网关'}已拒绝并留痕`, 'danger')
    }
  }

  function setScenario(sc: 'bus' | 'water') {
    scenario.value = sc
    showToast(`已切换业务场景模板包：${sc === 'bus' ? '公交运营' : '水务泵站'}`, 'info')
  }

  function applyProcessImprovement(id: string) {
    const item = processImprovements.value.find((p) => p.id === id)
    if (item) {
      item.status = 'applied'
      showToast(`已审定发布 L3 过程改进 [${item.id}]，流程耗时 X 光已实时联动提速！`, 'success')
    }
  }

  async function loadDeptOptions() {
    try {
      const res = await http.get<ApiResponse<{ labelMap?: Record<string, string> }>>('/iam/departments/options')
      if (res.data.data?.labelMap) {
        deptLabelMap.value = { ...DEFAULT_DEPT_LABEL_MAP, ...res.data.data.labelMap }
      }
    } catch {
      // 忽略非关键字典加载失败，保留默认映射
    }
  }

  async function loadDomainOptions() {
    try {
      const res = await http.get<ApiResponse<{ items?: IndustryDomainOption[]; labelMap?: Record<string, string> }>>(
        '/iam/domains/options'
      )
      if (Array.isArray(res.data.data?.items) && res.data.data.items.length > 0) {
        industryDomains.value = res.data.data.items
      }
      if (res.data.data?.labelMap) {
        domainLabelMap.value = { ...domainLabelMap.value, ...res.data.data.labelMap }
      }
    } catch {
      // 忽略非关键字典加载失败，保留默认映射
    }
  }

  async function loadRoleOptions() {
    try {
      const res = await http.get<ApiResponse<SystemRoleOption[]>>('/iam/roles/options')
      if (Array.isArray(res.data.data)) {
        systemRoles.value = res.data.data
      }
    } catch {
      // 忽略非关键字典加载失败
    }
  }

  async function loadKbStats() {
    try {
      const res = await http.get<ApiResponse<{ kbId: string; authorized: boolean }[]>>('/kb/catalog')
      const list = res.data.data || []
      totalKbCount.value = list.length
      authorizedKbCountValue.value = list.filter((k) => k.authorized).length
    } catch {
      // 忽略统计加载失败
    }
  }

  async function loadPresetRoles() {
    if (!demoQuickSwitchEnabled.value) {
      presetRoles.value = []
      return
    }
    try {
      const res = await http.get<ApiResponse<UserContext[]>>('/auth/preset-roles')
      presetRoles.value = res.data.data || []
    } catch {
      presetRoles.value = []
    }
  }

  async function initSession() {
    if (sessionInitialized.value) return
    if (initPromise) return initPromise

    initPromise = (async () => {
      loading.value = true
      try {
        try {
          const cfgRes = await http.get<ApiResponse<{ demoQuickSwitchEnabled: boolean }>>('/auth/config')
          demoQuickSwitchEnabled.value = cfgRes.data.data?.demoQuickSwitchEnabled ?? true
          backendReady.value = true
        } catch {
          backendReady.value = false
        }

        if (backendReady.value && demoQuickSwitchEnabled.value) {
          await loadPresetRoles()
        }

        if (token.value && backendReady.value) {
          try {
            const meRes = await http.get<ApiResponse<UserContext>>('/auth/me')
            currentUser.value = meRes.data.data
            await Promise.all([loadDeptOptions(), loadDomainOptions(), loadRoleOptions(), loadKbStats()])
          } catch {
            clearSessionLocal()
          }
        }
      } finally {
        loading.value = false
        sessionInitialized.value = true
        initPromise = null
      }
    })()

    return initPromise
  }

  async function loginWithPassword(username: string, password: string) {
    lastIntercept.value = null
    const res = await http.post<ApiResponse<{ token: string; user: UserContext }>>('/auth/login', {
      username: username.trim(),
      password
    })
    token.value = res.data.data.token
    currentUser.value = res.data.data.user
    localStorage.setItem('baize_jwt_token', token.value)
    await Promise.all([loadDeptOptions(), loadDomainOptions(), loadRoleOptions(), loadKbStats()])
    showToast(`欢迎回来，${currentUser.value.displayName}（${currentUser.value.roleName}）`, 'success')
    return currentUser.value
  }

  async function switchRole(userCode: string, silent = false) {
    lastIntercept.value = null
    const res = await http.post<ApiResponse<{ token: string; user: UserContext }>>('/auth/switch-role', {
      userCode
    })
    token.value = res.data.data.token
    currentUser.value = res.data.data.user
    localStorage.setItem('baize_jwt_token', token.value)
    await Promise.all([loadDeptOptions(), loadDomainOptions(), loadRoleOptions(), loadKbStats()])
    if (!silent) {
      showToast(`已切换身份：${currentUser.value.displayName}（${currentUser.value.roleName}）`, 'info')
    }
    return currentUser.value
  }

  async function refreshCurrentUser() {
    if (!token.value) return
    try {
      const meRes = await http.get<ApiResponse<UserContext>>('/auth/me')
      currentUser.value = meRes.data.data
      await Promise.all([loadDeptOptions(), loadDomainOptions(), loadRoleOptions(), loadKbStats()])
      if (demoQuickSwitchEnabled.value) {
        await loadPresetRoles()
      }
    } catch {
      clearSessionLocal()
    }
  }

  async function changePassword(oldPassword: string, newPassword: string) {
    await http.post<ApiResponse<{ changed: boolean }>>('/auth/change-password', {
      oldPassword,
      newPassword
    })
    if (currentUser.value) {
      currentUser.value = { ...currentUser.value, mustChangePassword: false }
    }
    showToast('个人登录密码已更新，下次登录请使用新密码', 'success')
  }

  async function logout(silent = false) {
    try {
      if (token.value) {
        await http.post('/auth/logout')
      }
    } catch {
      // 忽略网络错误，确保本地会话彻底清空
    } finally {
      clearSessionLocal()
      if (!silent) {
        showToast('已安全退出登录', 'info')
      }
    }
  }

  function clearSessionLocal() {
    token.value = ''
    currentUser.value = null
    lastIntercept.value = null
    authorizedKbCountValue.value = null
    localStorage.removeItem('baize_jwt_token')
  }

  function resetDemo() {
    lastIntercept.value = null
    scenario.value = 'bus'
    processImprovements.value.forEach((p) => (p.status = 'pending'))
    showToast('已重置前端演示状态（后端 PostgreSQL 审计账本保持不可篡改）', 'info')
  }

  return {
    presetRoles,
    currentUser,
    token,
    demoQuickSwitchEnabled,
    sessionInitialized,
    deptLabelMap,
    industryDomains,
    domainLabelMap,
    systemRoles,
    scenario,
    lastIntercept,
    backendReady,
    loading,
    handoverCount,
    totalKbCount,
    toasts,
    processImprovements,
    isAuthenticated,
    scopeDisplayText,
    authorizedKbCount,
    hasMenu,
    showToast,
    setIntercept,
    setScenario,
    applyProcessImprovement,
    loadDeptOptions,
    loadDomainOptions,
    loadRoleOptions,
    loadKbStats,
    loadPresetRoles,
    initSession,
    loginWithPassword,
    switchRole,
    refreshCurrentUser,
    changePassword,
    logout,
    clearSessionLocal,
    resetDemo
  }
})

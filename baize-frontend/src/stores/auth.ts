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

const DEPOT_LABEL_MAP: Record<string, string> = {
  DEPOT_WEST: '城西场站',
  DEPOT_EAST: '城东场站',
  STATION_WATER_N1: '水务北一泵站',
  GROUP_HQ: '集团全辖域',
  GROUP_IT: '全平台',
  ALL: '全集团跨场站'
}

export const useAuthStore = defineStore('auth', () => {
  const presetRoles = ref<UserContext[]>([])
  const currentUser = ref<UserContext | null>(null)
  const token = ref<string>(localStorage.getItem('baize_jwt_token') || '')
  const scenario = ref<'bus' | 'water'>('bus')
  const lastIntercept = ref<RedCardIntercept | null>(null)
  const backendReady = ref<boolean>(true)
  const loading = ref<boolean>(false)
  const handoverCount = ref<number>(1)
  const totalKbCount = ref<number>(5)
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

  const isAuthenticated = computed(() => Boolean(token.value && currentUser.value))

  const scopeDisplayText = computed(() => {
    const u = currentUser.value
    if (!u) return '未连接'
    if (u.allowedDepotIds.includes('ALL')) return '全集团跨场站'
    return u.allowedDepotIds.map((d) => DEPOT_LABEL_MAP[d] || d).join('、')
  })

  const authorizedKbCount = computed(() => {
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
    showToast(`已切换业务场景模板包：${sc === 'bus' ? '🚌 公交运营' : '💧 水务泵站'}`, 'info')
  }

  function applyProcessImprovement(id: string) {
    const item = processImprovements.value.find((p) => p.id === id)
    if (item) {
      item.status = 'applied'
      showToast(`已审定发布 L3 过程改进 [${item.id}]，流程耗时 X 光已实时联动提速！`, 'success')
    }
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
        await switchRole(presetRoles.value[0].userCode, true)
      }
    } catch {
      backendReady.value = false
    } finally {
      loading.value = false
    }
  }

  async function switchRole(userCode: string, silent = false) {
    lastIntercept.value = null
    const res = await http.post<ApiResponse<{ token: string; user: UserContext }>>('/auth/switch-role', {
      userCode
    })
    token.value = res.data.data.token
    currentUser.value = res.data.data.user
    localStorage.setItem('baize_jwt_token', token.value)
    if (!silent) {
      showToast(`已切换身份：${currentUser.value.displayName}（${currentUser.value.roleName}）`, 'info')
    }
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
    initSession,
    switchRole,
    resetDemo
  }
})

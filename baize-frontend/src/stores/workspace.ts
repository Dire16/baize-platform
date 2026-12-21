import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import http, { type ApiResponse, extractErrorMessage } from '@/api/http'
import { useAuthStore } from './auth'

export interface Scope { id: string; name: string; depotId: string; industryDomain: string }
export interface Incident {
  instanceCode: string; depotId: string; industryDomain: string; title: string; severity: string
  status: string; properties: Record<string, string>; authorizedActions: string[]; externalRefNo?: string
}
export interface GraphNode { version?:number; docRefNo?:string; id: string; label: string; subtitle: string; category: string; status: string }
export interface GraphData {
  nodes: GraphNode[]; edges: {source: string; target: string; relation: string}[]
  center: Incident; experiences: {experienceTitle: string; experienceContent: string; contributorName: string}[]
  pendingTodos: {title: string}[]
}
export interface Plan { planId: string; title: string; metrics: {label: string; value: string; unit: string}[] }
export interface Entry {
  graph: GraphData; plans: Plan[]; assignees: {userCode:string; displayName:string}[]
  timeline: {operator?:string; type?:string; detail:string; time:string; traceId:string}[]; priority: string
}
export const useWorkspace = defineStore('workspace', () => {
  const auth = useAuthStore()
  const scopes = ref<Scope[]>([])
  const selected = ref('')
  const scope = computed(() => scopes.value.find(s => s.id === selected.value))
  const command = ref('')
  const pending = ref(false)
  const error = ref('')
  const epoch = ref(0)
  const dirty = ref(false)
  const saving = ref(false)
  const switching = ref(false)
  let generation = 0

  function mayLeave() {
    if(saving.value) {
      auth.showToast('正在提交，请稍后再切换','amber')
      return false
    }
    return !dirty.value || window.confirm('当前输入或草稿未提交，仍要离开吗？')
  }
  function reset() {
    generation++
    selected.value = ''
    scopes.value = []
    command.value = ''
    dirty.value = false
    error.value = ''
    pending.value = false
    auth.handoverCount = 0
    epoch.value++
  }
  function select(id:string, entry = '') {
    if (!scopes.value.some(s => s.id === id)) return
    selected.value = id
    localStorage.setItem('bz:scope:' + auth.currentUser?.userCode, id)
    dirty.value = false
    command.value = entry
    epoch.value++
  }
  async function load() {
    const user = auth.currentUser
    if (!user || !auth.hasMenu('workspace')) return
    const current = ++generation
    pending.value = true
    error.value = ''
    try {
      const {data} = await http.get<ApiResponse<Scope[]>>('/workspace/scopes')
      if (current !== generation) return
      scopes.value = data.data
      const saved = localStorage.getItem('bz:scope:' + user.userCode)
      const first = scopes.value.find(s => s.id === saved) || scopes.value.find(s => s.depotId === user.depotId) || scopes.value[0]
      if (first) select(first.id)
      else error.value = '暂无可用数据域'
    } catch (err) {
      if (current === generation) error.value = extractErrorMessage(err,'加载数据域失败')
    } finally {
      if (current === generation) pending.value = false
    }
  }
  return {scope, scopes, selected, command, pending, error, epoch, dirty, saving, switching, mayLeave, reset, select, load}
})

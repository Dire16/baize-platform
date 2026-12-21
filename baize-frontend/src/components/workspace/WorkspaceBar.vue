<template>
  <div v-if="route.name === 'workspace'" class="min-w-0">
    <el-select v-if="ws.scopes.length > 1" :model-value="ws.selected" filterable aria-label="切换数据域"
      class="scope-picker" :disabled="ws.switching" @change="switchScope">
      <el-option v-for="s in ws.scopes" :key="s.id" :label="s.name" :value="s.id"/>
    </el-select>
    <div v-else class="flex items-center gap-1.5 px-2 text-xs text-slate-600" title="当前数据域">
      <svg class="w-4 h-4 shrink-0 text-slate-400" fill="none" stroke="currentColor" stroke-width="1.7" viewBox="0 0 24 24">
        <path d="M20 10q0 5-8 12Q4 15 4 10a8 8 0 1 1 16 0"/><circle cx="12" cy="10" r="3"/>
      </svg>
      <span class="max-w-[30vw] truncate">{{ ws.scope?.name || (ws.pending ? '加载中' : '数据域') }}</span>
    </div>
  </div>
  <el-dropdown v-if="auth.demoQuickSwitchEnabled && auth.presetRoles.length" trigger="click" :disabled="ws.switching"
    placement="bottom-end" @command="launch">
    <button class="bz-btn-secondary h-8 px-2.5 text-xs" :disabled="ws.switching">
      <svg width="13" height="13" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.5"><path d="M4 2l9 6-9 6z"/></svg>
      {{ ws.switching ? '切换中' : '演示' }}
    </button>
    <template #dropdown>
      <el-dropdown-menu class="demo-menu">
        <el-dropdown-item v-for="item in examples" :key="item.id" :command="item" :disabled="!hasUser(item.user)">
          <b>{{ item.title }}</b><small>{{ item.name }}</small>
        </el-dropdown-item>
        <el-dropdown-item v-for="(role,i) in auth.presetRoles" :key="role.userCode" :divided="i===0"
          :command="{user:role.userCode}">{{ role.displayName }}<small>{{ role.roleName }}</small></el-dropdown-item>
        <el-dropdown-item v-for="(item,i) in checks" :key="item.id" :command="item" :divided="i===0" :disabled="!hasUser(item.user)">
          {{ item.title }}<small>{{ item.name }}</small>
        </el-dropdown-item>
        <el-dropdown-item divided :command="{id:'fresh',user:'EMP_ZHANG'}" :disabled="!hasUser('EMP_ZHANG')">新建演示事件</el-dropdown-item>
      </el-dropdown-menu>
    </template>
  </el-dropdown>
</template>
<script setup lang="ts">
import {watch} from 'vue'
import {useRouter,useRoute} from 'vue-router'
import {useAuthStore} from '@/stores/auth'
import {useWorkspace} from '@/stores/workspace'
import http,{extractErrorMessage} from '@/api/http'
const auth=useAuthStore(), ws=useWorkspace(), router=useRouter(), route=useRoute()
const examples=[
  {id:'leave',title:'OA 请假',user:'EMP_ZHANG',name:'张调度'},
  {id:'transit',title:'公交派单',user:'EMP_ZHANG',name:'张调度'},
  {id:'water',title:'水务抢修',user:'EMP_ZHAO',name:'赵工'}
]
const checks=[
  {id:'east',title:'跨站查询',user:'EMP_ZHANG',name:'张调度'},
  {id:'finance',title:'财务查询',user:'EMP_ZHANG',name:'张调度'},
  {id:'readonly',title:'监管派单校验',user:'EMP_WANG',name:'王主管'}
]
const hasUser=(code:string)=>auth.presetRoles.some(r=>r.userCode===code)
watch(()=>auth.currentUser,()=>{
  ws.reset()
  if (!ws.switching) void ws.load()
},{immediate:true,flush:'sync'})
function switchScope(id:string) {
  if (!ws.mayLeave()) return
  if (route.query.instanceCode) void router.replace('/workspace')
  ws.select(id)
}
async function launch({id='',user}:{id?:string;user:string}){
  if (ws.switching || !ws.mayLeave()) return
  const restartTransit=id==='fresh' || id==='transit'
  if(restartTransit && !confirm('重新开始城西公交派单演示？\n将归档未结束的公交演示事件，取消对应的交接提醒，释放仅由演示占用的备用车，再创建一条待派事件。\n普通工单和审计记录会保留。若要继续上次派单，请取消并切换到对应角色。')) return
  ws.switching=true
  try{
    ws.dirty=false
    if (user!==auth.currentUser?.userCode) await auth.switchRole(user,true)
    await ws.load()
    if(!ws.scope) throw Error(ws.error || '没有可用范围')
    const domain=id==='water'?'WATER':restartTransit?'TRANSIT':''
    const target=domain ? ws.scopes.find(s=>s.industryDomain===domain && (id==='water'||s.depotId==='DEPOT_WEST')) : ws.scope
    if (!target) throw Error('该岗位暂无对应的演示数据域')
    if(restartTransit){
      const response=await http.post('/workspace/demo/incident',null,{params:{resetPrevious:true}})
      id='event:'+response.data.data.instanceCode
      auth.showToast('公交演示已重置，已新建待派事件 '+response.data.data.instanceCode,'success')
    }
    if(!id && user==='EMP_WANG') await router.push('/audit')
    else if(!id && user==='EMP_ZHAO') await router.push('/extraction')
    else await router.push('/workspace')
    ws.select(target.id,id)
  } catch(e){
    auth.showToast(extractErrorMessage(e,'演示切换失败'),'danger')
    if (!auth.hasMenu(String(route.meta.menuCode))) await router.replace('/workspace')
  } finally {ws.switching=false}
}
</script>
<style scoped>
.scope-picker{width:min(220px,36vw)}
.scope-picker :deep(.el-select__wrapper){border-radius:8px;font-size:12px}
.demo-menu{max-height:75vh;overflow:auto;min-width:212px}
.demo-menu small{margin-left:auto;padding-left:20px;color:var(--bz-text-muted)}
.demo-menu b{font-weight:600}
</style>

<template>
  <section class="center flex-1 min-h-0 overflow-auto flex flex-col gap-3">
    <header class="bz-surface p-4">
      <div class="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 class="font-semibold text-base">事件与工单中心</h1>
          <p class="text-xs text-slate-500 mt-1">{{auth.currentUser?.displayName}} · {{auth.currentUser?.roleName}} · {{scopeLabel}}</p>
        </div>
        <div class="flex gap-2">
          <button class="bz-btn-secondary" :disabled="loading" @click="load()">刷新</button>
          <button class="bz-btn-secondary text-emerald-700" :disabled="!incidents.length || !!error" title="导出全部授权工单，CSV 格式可用 Excel 打开" @click="exportLedger">导出工单台账</button>
        </div>
      </div>
      <details class="projection text-xs text-slate-600 mt-3">
        <summary class="cursor-pointer w-fit">三层视图投影 · 查看当前权限</summary>
        <div class="flex flex-wrap gap-x-5 gap-y-1 mt-2">
          <span>行过滤 · {{scopeLabel}}</span><span>可见字段 · {{fields.join('、') || '暂无数据'}}</span>
          <span>授权操作 · {{permissions.join('、') || '查看详情'}}</span>
        </div>
      </details>
    </header>
    <div class="grid grid-cols-2 lg:grid-cols-4 gap-3">
      <button v-for="s in stats" :key="s.name" class="bz-card stat" :class="s.tone" :aria-pressed="filter===s.name" @click="setFilter(s.name)">
        {{s.name}}<strong class="tabular">{{ready?s.count:'—'}}</strong>
      </button>
    </div>
    <div class="bz-surface flex-1 min-w-0">
      <div class="flex items-center gap-3 flex-wrap justify-between px-4 py-3 border-b">
        <nav aria-label="清单分类" class="flex flex-wrap gap-x-4 gap-y-1">
          <button v-for="t in tabs" :key="t" class="tab" :aria-pressed="tab===t" @click="selectTab(t)">
            {{t}}<span v-if="t==='我的待办' && ready" class="ml-1 tabular">{{inbox.filter(isMine).length}}</span>
          </button>
        </nav>
        <div class="flex flex-wrap items-center gap-2">
          <select v-model="kindFilter" class="search" aria-label="业务类型">
            <option value="">全部类型</option><option value="event">事件工单</option>
            <option value="message">协同消息</option><option value="form">表单填报</option>
          </select>
          <select v-model="phaseFilter" class="search" aria-label="办理状态">
            <option value="">全部状态</option><option value="pending">待处理</option>
            <option value="processing">办理中</option><option value="done">已完成</option>
          </select>
          <select v-model="priorityFilter" class="search" aria-label="工单优先级">
            <option value="">全部优先级</option><option value="URGENT">特急</option><option value="HIGH">高优</option>
          </select>
        </div>
        <input v-model.trim="query" type="search" class="search" placeholder="搜索单号、人员、资产或内容" aria-label="搜索清单">
      </div>
      <p v-if="tab==='监管关注'" class="px-4 pt-3 text-xs text-slate-500">授权范围内尚未结束的事件，可查看进度或按权限督办，不计入个人待办。</p>
      <p v-if="error" class="p-4 text-red-700" role="alert">{{error}} <button class="underline" @click="load()">重新加载</button></p>
      <div v-if="filter" class="px-4 py-2 text-blue-700"><button @click="filter=''">{{filter}} ×</button></div>
      <div v-if="!error && filtered.length" class="overflow-x-auto">
        <table class="w-full text-left">
          <thead><tr>
            <th>事项 / 登记时间</th><th>资产 / 联系人</th><th>事项内容与规章</th>
            <th>{{mechanic?'维保记录':'影响与进度'}}</th><th>状态与交接</th><th class="text-right">操作</th>
          </tr></thead>
          <tbody>
            <tr v-for="row in pageRows" :key="row.id">
              <td>
                <button class="font-semibold text-left hover:text-blue-700" @click="open(row)">{{row.event?(row.event.externalRefNo?'关联工单':'报修事件'):(row.formTask?'表单填报':'协同消息')}}</button>
                <small>{{time(row.createdAt)}}</small>
              </td>
              <td>
                <b>{{row.event?.properties.assetCode || (row.event?row.owner:row.sent?row.recipient:row.sender) || '—'}}</b>
                <small>{{row.event?.depotName || (row.sent?'收件人':'发件人')}}</small>
              </td>
              <td class="subject">
                <button class="text-left hover:text-blue-700" @click="open(row)">
                  <span class="line-clamp-2">{{row.event?.title || row.content}}</span>
                </button>
                <div v-if="row.rules?.length" class="flex gap-1 flex-wrap mt-1">
                  <span v-for="rule in row.rules" :key="rule.code" class="rule"><BusinessLink :info="ruleInfo(rule)"/></span>
                </div>
                <small v-if="row.supervision" class="text-rose-700 line-clamp-2"><BusinessText :text="row.supervision" :names="ticketNames(row)"/></small>
              </td>
              <td class="progress-cell text-xs text-slate-600">
                <template v-if="row.event">
                  <b v-if="row.event.properties.affectedPassengers!=null" class="text-blue-700">影响 {{row.event.properties.affectedPassengers}} 人</b>
                  <span class="line-clamp-2"><BusinessText :text="row.event.properties.repairProgress || row.event.properties.historyRepair || row.event.properties.lineOrZone || '—'" :names="ticketNames(row)"/></span>
                </template>
                <span v-else class="line-clamp-2">{{row.result || (row.startedAt?'已接手，等待反馈':'暂无反馈')}}</span>
              </td>
              <td>
                <div class="flex flex-wrap gap-1">
                  <span class="status" :class="row.phase">{{row.label}}</span>
                  <span v-if="row.priority==='URGENT'" class="status bg-rose-50 text-rose-700">特急</span>
                  <span v-else-if="row.priority==='HIGH'" class="status bg-blue-50 text-blue-700">高优</span>
                  <span v-if="row.handover" class="rule">交接待办</span>
                  <span v-if="row.supervision" class="status bg-rose-50 text-rose-700">集团已督办</span>
                </div>
                <small v-if="row.handover">待补恢复时间</small>
                <small v-else-if="row.event?.properties.estimatedRecoveryTime">恢复 {{row.event.properties.estimatedRecoveryTime.replace('T',' ')}}</small>
              </td>
              <td>
                <div class="flex gap-1.5 flex-wrap justify-end">
                  <template v-if="row.dispatch">
                    <button class="bz-btn-primary" @click="workspace(row)">进入沙盘处置</button>
                    <button class="bz-btn-secondary" @click="open(row,'dispatch')">人工派单</button>
                  </template>
                  <template v-if="row.repair">
                    <button class="bz-btn-primary" @click="open(row,'repair')">回填进度</button>
                    <button class="bz-btn-secondary" @click="workspace(row)">对话回填</button>
                  </template>
                  <button v-if="row.supervise" class="bz-btn-secondary" @click="open(row,'supervise')">发起督办</button>
                  <button v-if="row.replay" class="bz-btn-primary" @click="router.push({path:'/audit',query:{instanceCode:row.id}})">一键复盘</button>
                  <button v-if="row.event && !row.dispatch && !row.repair && !row.replay" class="bz-btn-secondary" @click="open(row)">查看详情</button>
                  <button v-if="!row.event" :class="isMine(row)?'bz-btn-primary':'bz-btn-secondary'" @click="open(row)">
                    {{row.formTask?(isMine(row)?'立即填写':'查看表单'):isMine(row)?'去处置':row.result?'查看回执':'查看进度'}}
                  </button>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
      <p v-else-if="!error" class="text-center p-12 text-slate-500">{{!ready?'正在加载清单…':query||filter||kindFilter||phaseFilter||priorityFilter?'暂无匹配事项':tab==='我的待办'?'当前没有待办，可以查看全部事项或历史回执。':'暂无记录'}}</p>
      <footer class="border-t p-3 flex items-center justify-end gap-3 text-xs text-slate-500">
        <span class="mr-auto">共 {{filtered.length}} 条</span>
        <template v-if="pages>1">
          <button class="bz-btn-secondary" :disabled="page<=1" @click="page--">上一页</button>
          {{page}} / {{pages}}
          <button class="bz-btn-secondary" :disabled="page>=pages" @click="page++">下一页</button>
        </template>
      </footer>
    </div>

    <dialog ref="dialog" aria-labelledby="task-title" @cancel="busy && $event.preventDefault()" @close="selected=undefined;requestId='';dispatchReceipt=undefined">
      <article v-if="selected" class="p-5 space-y-4">
        <header class="flex gap-3 items-start justify-between">
          <div>
            <h2 id="task-title" class="text-base font-semibold">{{selected.event?.title || (selected.formTask?selected.content:'协同消息')}}</h2>
            <small>{{dispatchReceipt?'已派单':selected.label}} · {{time(selected.createdAt)}} · <BusinessLink v-if="selected.event" :info="eventInfo(selected.event)" label="事件档案"/><template v-else>{{selected.sender+' 发给 '+selected.recipient}}</template></small>
          </div>
          <button class="bz-btn-ghost text-lg" aria-label="关闭" :disabled="busy" @click="dialog?.close()">×</button>
        </header>
        <TaskForm v-if="selected.formTask" :key="selected.id" :code="selected.id" :completed="!!selected.completedAt"
          @busy="busy=$event" @success="success('填报已提交，待办已完成')"/>
        <template v-else-if="selected.event">
          <p v-if="!dispatchReceipt">{{selected.event.depotName}} · {{selected.owner||'暂无责任人'}} · <BusinessLink v-if="selected.event.externalRefNo" :info="orderInfo(selected.event.externalRefNo,selected.event.title)"/><template v-else>尚未生成工单</template></p>
          <dl class="grid gap-2 text-xs">
            <div v-for="(v,k) in selected.event.properties" :key="k" class="flex gap-3">
              <dt class="text-slate-500 w-24 shrink-0">{{labels[k]||k}}</dt>
              <dd v-if="k==='faultCode'"><BusinessLink :info="{kind:'故障诊断',title:'故障详情',description:selected.event.properties.faultSummary||selected.event.title,code:v}"/></dd>
              <dd v-else-if="k==='demo'">{{String(v)==='true'?'是':'否'}}</dd>
              <dd v-else><BusinessText :text="v" :names="ticketNames(selected)"/></dd>
            </div>
          </dl>
          <details v-if="mechanic && history.length">
            <summary class="cursor-pointer text-blue-700">同一资产历史维保 · {{history.length}} 条</summary>
            <p v-for="caseRow in history" :key="caseRow.id" class="text-xs mt-2">
              <BusinessLink v-if="caseRow.event" :info="caseRow.event.externalRefNo?orderInfo(caseRow.event.externalRefNo,caseRow.event.title):eventInfo(caseRow.event)" :label="time(caseRow.createdAt)"/> · <BusinessText :text="caseRow.event?.properties.repairProgress||caseRow.event?.title"/>
            </p>
          </details>
          <div v-if="selected.rules?.length" class="text-xs text-amber-800">
            <p v-for="rule in selected.rules" :key="rule.code"><BusinessLink :info="ruleInfo(rule)"/></p>
          </div>
          <p v-if="selected.supervision" class="text-rose-700"><BusinessText :text="selected.supervision" :names="ticketNames(selected)"/></p>
          <p v-if="selected.handover" class="text-amber-800">交接待办 · 请在结单时补齐恢复时间</p>
          <template v-if="mode==='repair'||mode==='dispatch'">
            <p v-if="mode==='dispatch'&&!dispatchReceipt" class="text-sm text-slate-600">人工派单无需调用模型。请核对方案、维修员和优先级，确认后写入白泽台账。</p>
            <p v-if="!entry && !detailError">正在核对工单…</p>
            <ActionForm v-if="entry" :entry="entry" :scope-id="scopeId(selected.event)" :request-id="requestId"
              :key="requestId" :action="mode==='dispatch'?'ACTION_DISPATCH_WORKORDER':'ACTION_REPAIR_FEEDBACK'"
              :disabled="false" :receipt="dispatchReceipt" @submitting="busy=$event" @success="finishOrder"/>
          </template>
          <form v-else-if="mode==='supervise'" @submit.prevent="handle('SUPERVISE')">
            <label>督办要求<textarea v-model="note" maxlength="200" required rows="3"/></label>
            <button class="bz-btn-primary" :disabled="busy||!note.trim()">确认督办</button>
          </form>
          <div v-else-if="auth.hasMenu('workspace')" class="flex gap-2 flex-wrap">
            <button class="bz-btn-primary" @click="workspace(selected)">{{selected.dispatch?'进入沙盘处置':'查看上下文'}}</button>
            <button v-if="selected.dispatch" class="bz-btn-secondary" @click="open(selected,'dispatch')">人工派单</button>
          </div>
        </template>
        <template v-else>
          <p class="message">{{selected.content}}</p>
          <p v-if="selected.startedAt" class="text-xs text-blue-700">{{selected.recipient}} 于 {{time(selected.startedAt)}} 接手</p>
          <div v-if="selected.result">
            <b class="text-emerald-700">处置回执 · {{time(selected.completedAt)}}</b>
            <p class="whitespace-pre-wrap mt-2">{{selected.result}}</p>
          </div>
          <form v-else-if="!selected.sent" @submit.prevent="handle('COMPLETE')">
            <label>处置结果<textarea v-model="note" required rows="4" maxlength="2000" placeholder="办结后，发件人可以查看处理结果"/></label>
            <div class="flex justify-end gap-2">
              <button v-if="!selected.startedAt && !note.trim()" type="button" class="bz-btn-secondary" :disabled="busy" @click="handle('START')">先接手</button>
              <button class="bz-btn-primary" :disabled="busy || !note.trim()">办结并反馈</button>
            </div>
          </form>
        </template>
        <p v-if="detailError" role="alert" class="text-red-700">{{detailError}}</p>
      </article>
    </dialog>
  </section>
</template>

<script setup lang="ts">
import {computed,ref,watch} from 'vue'
import TaskForm from '@/components/TaskForm.vue'
import {useRouter,useRoute} from 'vue-router'
import {useInbox,type TaskKind} from '@/stores/inbox'
import http,{extractErrorMessage,type ApiResponse} from '@/api/http'
import {useAuthStore} from '@/stores/auth'
import type {Entry,Incident} from '@/stores/workspace'
import ActionForm,{type Receipt} from '@/components/workspace/ActionForm.vue'

type Order=Incident & {depotName:string;ownerId:string;sourceMode:string}
import BusinessLink from '@/components/BusinessLink.vue'
import BusinessText from '@/components/BusinessText.vue'
import {eventInfo,orderInfo,type Names} from '@/components/business'
interface Rule {code:string;name:string;description:string;source?:string;version?:number}
function ruleInfo(rule:Rule){return {...rule,title:rule.name,kind:'适用规章'}}
function ticketNames(t:Row){
  const names:Names={}
  for(const rule of t.rules||[])names[rule.code]=ruleInfo(rule)
  const key=t.event?.properties.backupAssetCode
  if(key && t.backupName)names[key]={title:t.backupName,code:key,kind:'备用资源',description:'本次派单调配的备用资源。'}
  if(t.event && t.owner)names[t.event.ownerId]={title:t.owner,kind:'责任人',code:t.event.ownerId,description:t.event.depotName}
  return names
}
interface Ticket {
  priority?:string; backupName?:string; myHandover?:boolean; pendingKind:TaskKind|''
  event:Order; createdAt:string; updatedAt:string; owner?:string; handover:boolean; supervision?:string
  rules:Rule[]
}
interface Message {
  formTask?:boolean; pendingKind:TaskKind|''
  code:string; senderCode:string; sender:string; recipient:string; content:string; createdAt:string
  startedAt?:string; completedAt?:string; result?:string
}
type Row=Partial<Ticket & Message> & {
  id:string; createdAt:string; phase:string; label:string; sent?:boolean
  dispatch?:boolean; repair?:boolean; replay?:boolean; supervise?:boolean
}
const labels:Record<string,string>={
  backupAssetCode:'调配资源',planId:'派单方案',demo:'演示事件',assigneeCode:'维修员',busVoltageV:'母线电压（伏）',insulationMohm:'绝缘电阻（兆欧）',assetCode:'关联资产',faultCode:'故障码',faultSummary:'故障描述',affectedPassengers:'受影响乘客',
  lineOrZone:'线路或片区',backupAsset:'备用资源',estimatedCost:'预计费用',dispatchNote:'调度核实',
  repairProgress:'维修进度',estimatedRecoveryTime:'恢复时间',historyRepair:'历史维保',priority:'优先级'
}
const auth=useAuthStore(),router=useRouter(),route=useRoute(),personal=useInbox()
const incidents=ref<Ticket[]>([]),messages=ref<Message[]>([])
const loading=ref(false),ready=ref(false),error=ref('')
const mechanic=computed(()=>auth.currentUser?.rowScopeMode==='OWNER_ONLY')
const scopeLabel=computed(()=>({OWNER_ONLY:'仅本人负责的工单',DEPOT:'授权场站',GROUP_READONLY:'集团跨站只读',ALL:'全部场站'} as Record<string,string>)[auth.currentUser?.rowScopeMode||'']||'授权范围')
const fields=computed(()=>[...new Set(incidents.value.flatMap(t=>Object.keys(t.event.properties).map(k=>labels[k]||k)))])
const permissions=computed(()=>[
  ['dispatch','沙盘派单'],['repair','维修回填'],['supervise','发起督办'],['replay','一键复盘']
].filter(([k])=>orders.value.some(r=>r[k as keyof Row])).map(([,label])=>label))
const names:Record<string,string>={OPEN:'待派单',DISPATCHING:'已派单',IN_PROGRESS:'办理中',CLOSED:'已闭环'}
const orders=computed<Row[]>(()=>incidents.value.map(t=>{
  const e=t.event,active=['DISPATCHING','IN_PROGRESS'].includes(e.status)
  const replay=auth.hasMenu('audit')&&e.authorizedActions.includes('ACTION_AUDIT_REPLAY')
  return {...t,id:e.instanceCode,label:names[e.status]||e.status,
    phase:e.status==='OPEN'?'pending':active?'processing':e.status==='CLOSED'?'done':'other',
    dispatch:t.pendingKind==='dispatch',repair:t.pendingKind==='repair',
    replay,supervise:replay&&(active||e.status==='OPEN')&&e.authorizedActions.includes('ACTION_GROUP_SUPERVISE')}
}))
const letters=computed<Row[]>(()=>messages.value.map(m=>({...m,id:m.code,sent:m.senderCode===auth.currentUser?.userCode,
  phase:m.completedAt?'done':m.startedAt?'processing':'pending',label:m.formTask?(m.completedAt?'已填报':'待填报'):m.completedAt?'已办结':m.startedAt?'办理中':'待接手'})))
const inbox=computed(()=>[...orders.value,...letters.value.filter(m=>!m.sent)])
function isMine(r:Row){return !!r.pendingKind}
const categories=[
  {name:'待接手 / 待派单',tone:'pending',match:(r:Row)=>r.phase==='pending'},
  {name:'办理中',tone:'processing',match:(r:Row)=>r.phase==='processing'},
  {name:'交接班挂起待办',tone:'handover',match:(r:Row)=>r.handover},
  {name:'已闭环完成',tone:'done',match:(r:Row)=>r.phase==='done'}
]
const stats=computed(()=>categories.map(c=>({...c,count:inbox.value.filter(c.match).length})))
const tabs=computed(()=>['我的待办',...(auth.currentUser?.sodReadonly?['监管关注']:[]),'全部事项','事件工单','收到的消息','我发出的'])
const kindFilter=ref(''),phaseFilter=ref(''),priorityFilter=ref('')
function resetFilters(){filter.value=kindFilter.value=phaseFilter.value=priorityFilter.value='';page.value=1}
const tab=ref('我的待办'),filter=ref(''),query=ref(''),page=ref(1)
function selectTab(value:string){tab.value=value;resetFilters()}
function setFilter(value:string){
  const same=filter.value===value
  selectTab('全部事项')
  filter.value=same?'':value
}
const filtered=computed(()=>{
  const match=categories.find(c=>c.name===filter.value)?.match
  const source=tab.value==='我发出的'?letters.value.filter(m=>m.sent):inbox.value
  const q=query.value.toLowerCase()
  return source.filter(r=>{
    if(tab.value==='我的待办'&&!isMine(r)||tab.value==='事件工单'&&!r.event||tab.value==='收到的消息'&&r.event)return false
    if(tab.value==='监管关注' && (!r.event || !['OPEN','DISPATCHING','IN_PROGRESS'].includes(r.event.status)))return false
    if(kindFilter.value && kindFilter.value!==(r.event?'event':r.formTask?'form':'message'))return false
    if(phaseFilter.value && r.phase!==phaseFilter.value)return false
    if(priorityFilter.value && r.priority!==priorityFilter.value)return false
    if(match&&!match(r))return false
    return !q||[r.id,r.sender,r.recipient,r.content,r.result,r.owner,r.label,r.supervision,r.event?.title,r.event?.depotName,
      r.event?.externalRefNo,...Object.values(r.event?.properties||{})].join(' ').toLowerCase().includes(q)
  }).sort((a,b)=>Number(a.phase==='done')-Number(b.phase==='done')||
    (tab.value==='我的待办'?Number(b.priority==='URGENT')-Number(a.priority==='URGENT'):0)||Date.parse(b.completedAt||b.updatedAt||b.createdAt)-Date.parse(a.completedAt||a.updatedAt||a.createdAt))
})
const pages=computed(()=>Math.max(1,Math.ceil(filtered.value.length/15)))
const pageRows=computed(()=>filtered.value.slice((page.value-1)*15,page.value*15))
watch([query,filter,kindFilter,phaseFilter,priorityFilter],()=>page.value=1)
watch(pages,n=>page.value=Math.min(n,page.value))
function time(value?:string){return value?new Date(value).toLocaleString('zh-CN',{month:'2-digit',day:'2-digit',hour:'2-digit',minute:'2-digit',hour12:false}):''}
const scopeId=(e:Incident)=>e.depotId+'/'+e.industryDomain
function workspace(r:Row){
  if(r.event)void router.push({path:'/workspace',query:{scopeId:scopeId(r.event),instanceCode:r.id,
    actionCode:r.dispatch?'ACTION_DISPATCH_WORKORDER':r.repair?'ACTION_REPAIR_FEEDBACK':undefined}})
}
let version=0
async function load(){
  const ticket=++version
  loading.value=true
  try{
    const [a,b]=await Promise.all([
      http.get<ApiResponse<Ticket[]>>('/events/incidents'),
      http.get<ApiResponse<Message[]>>('/events/messages')
    ])
    if(ticket!==version)return
    incidents.value=a.data.data
    messages.value=b.data.data
    personal.centerCount=inbox.value.filter(isMine).length
    if(!ready.value && route.query.view==='attention' && auth.currentUser?.sodReadonly)
      selectTab('监管关注')
    else if(!ready.value && route.query.view!=='mine' && !personal.centerCount)
      selectTab(auth.currentUser?.sodReadonly?'监管关注':'全部事项')
    ready.value=true;error.value=''
    if(typeof route.query.task==='string'){
      const row=inbox.value.find(r=>r.id===route.query.task && isMine(r))
      const action=route.query.mode
      void router.replace({path:'/events',query:{view:'mine'}})
      if(row)void open(row,action==='repair'&&row.repair?'repair':action==='dispatch'&&row.dispatch?'dispatch':'')
      else auth.showToast('该待办已完成、已转派或不在当前范围内','amber')
    }
  }catch(e){if(ticket===version){personal.centerCount=undefined;error.value=extractErrorMessage(e,'清单刷新失败')}}
  finally{if(ticket===version)loading.value=false}
}
const selected=ref<Row>(),dialog=ref<HTMLDialogElement>(),entry=ref<Entry>()
const history=computed(()=>{
  const e=selected.value?.event
  if(!e?.properties.assetCode)return []
  return orders.value.filter(r=>r.id!==e.instanceCode && r.phase==='done' && r.event?.depotId===e.depotId &&
    r.event.industryDomain===e.industryDomain && r.event.properties.assetCode===e.properties.assetCode)
})
const mode=ref(''),busy=ref(false),note=ref(''),detailError=ref(''),requestId=ref('')
const dispatchReceipt=ref<Receipt>()
function finishOrder(receipt:Receipt){
  if(mode.value!=='dispatch')return success(receipt.detail)
  dispatchReceipt.value=receipt
  void load()
}
async function open(row:Row,action=''){
  dispatchReceipt.value=undefined
  mode.value=action;selected.value=row;note.value=detailError.value='';entry.value=undefined
  if(!dialog.value?.open)dialog.value?.showModal()
  if(!['repair','dispatch'].includes(action)||!row.event)return
  const id=requestId.value=Array.from(crypto.getRandomValues(new Uint8Array(16)),n=>n.toString(16).padStart(2,'0')).join('')
  try{
    const {data}=await http.get<ApiResponse<Entry>>('/workspace/detail',{params:{scopeId:scopeId(row.event),instanceCode:row.id}})
    if(requestId.value!==id||selected.value?.id!==row.id)return
    const current=data.data.graph.center
    if(action==='dispatch'){
      if(!row.dispatch||current.status!=='OPEN'||current.industryDomain!=='TRANSIT'||
         !current.authorizedActions.includes('ACTION_DISPATCH_WORKORDER')||auth.currentUser?.sodReadonly){
        detailError.value='当前事件已无法派单，请关闭后刷新清单'
        return
      }
      if(!data.data.plans.length||!data.data.assignees.length||!data.data.ruleFingerprint){
        detailError.value='缺少可用方案、同站维修员或规章信息，请核对配置后重试'
        return
      }
      entry.value=data.data
    }else entry.value={...data.data,plans:[]}
  }catch(e){if(requestId.value===id)detailError.value=extractErrorMessage(e)}
}
function success(text:string){
  dialog.value?.close()
  auth.showToast(text,'success')
  void load()
}
async function handle(action:'SUPERVISE'|'START'|'COMPLETE'){
  const row=selected.value
  if(!row||busy.value)return
  busy.value=true;detailError.value=''
  try{
    if(action==='SUPERVISE')await http.post('/audit/supervise',{instanceCode:row.id,note:note.value.trim()})
    else await http.post('/events/messages/'+row.id+'/handle',{action,result:note.value.trim()})
    if(selected.value===row)success(action==='START'?'已接手':action==='COMPLETE'?'已办结，发件人可查看回执':'已发起督办')
  }catch(e){if(selected.value===row)detailError.value=extractErrorMessage(e)}
  finally{busy.value=false}
}
watch(()=>auth.currentUser,(user,_,onCleanup)=>{
  dialog.value?.close();selected.value=undefined;entry.value=undefined;requestId.value=''
  personal.centerCount=undefined
  incidents.value=[];messages.value=[];ready.value=false;query.value=error.value=''
  selectTab('我的待办')
  if(!user || !auth.hasMenu('events'))return
  void load()
  function refresh(){if(!document.hidden&&!loading.value&&!selected.value)void load()}
  const timer=setInterval(refresh,30000)
  document.addEventListener('visibilitychange',refresh)
  onCleanup(()=>{version++;clearInterval(timer);document.removeEventListener('visibilitychange',refresh)})
},{immediate:true})

function exportLedger(){
  const columns=[...new Set(orders.value.flatMap(r=>Object.keys(r.event!.properties)))]
  const rows=[['事件编号','工单编号','接报时间','标题','所属单位','责任人','状态','交接待办','最近督办','关联规章','数据模式',...columns.map(k=>labels[k]||k)]]
  for(const row of orders.value){
    const e=row.event!
    rows.push([row.id,e.externalRefNo||'',new Date(row.createdAt).toLocaleString('zh-CN'),e.title,e.depotName,row.owner||'',row.label,
      row.handover?'是':'否',row.supervision||'',row.rules?.map(r=>r.code).join('、')||'',e.sourceMode,...columns.map(k=>e.properties[k]??'')])
  }
  const quote=(v:string)=>'"'+String(v).replace(/^(?=\s*[=+@-])/,"'").replace(/"/g,'""')+'"'
  const csv=rows.map(row=>row.map(quote).join(',')).join('\r\n')
  const url=URL.createObjectURL(new Blob(['\uFEFF'+csv],{type:'text/csv;charset=utf-8;'}))
  const a=document.createElement('a')
  a.href=url;a.download='白泽-授权工单台账.csv';a.click()
  setTimeout(()=>URL.revokeObjectURL(url),1000)
}
</script>

<style scoped>
.center{font-size:13px}
.center>*{flex-shrink:0}
.center :is(.bz-btn-secondary,.bz-btn-primary,.bz-btn-ghost){padding:0 11px;min-height:32px;font-size:12px}
.center :focus-visible{outline:2px solid var(--bz-accent);outline-offset:2px}
.stat{text-align:left;padding:12px 16px;font-size:12px;font-weight:500}
.stat strong{display:block;font-size:24px;line-height:1.35;margin-top:4px;font-weight:600}
.stat:hover,.stat[aria-pressed=true]{border-color:var(--bz-accent);box-shadow:inset 0 -2px var(--bz-accent)}
.processing{color:#1d4ed8}
.stat.handover,.rule{background:#fffbeb;color:#92400e;border-color:#fde68a}
.done{color:#047857}
.tab{color:#475569;height:32px;font-weight:500;border-bottom:2px solid transparent}
.tab[aria-pressed=true]{color:var(--bz-accent);border-color:currentColor;font-weight:600}
.center select.search{width:auto;max-width:100%;padding:7px 8px}
.search,textarea{border-radius:8px;border:1px solid var(--bz-border-strong);padding:7px 10px;background:white;font-size:12px}
.search{width:min(240px,100%)}
td,th{padding:14px 12px;border-bottom:1px solid #eef0f4;overflow-wrap:anywhere}
th{font-size:12px;font-weight:500;color:#475569;background:#f8fafc;white-space:nowrap;padding-block:10px}
td:first-child,th:first-child{padding-left:16px}
td:first-child{width:18%}
td:last-child{width:18%}
td.subject{width:25%}
.progress-cell{width:15%}
td small,article small{display:block;margin-top:4px;font-size:11.5px;color:#64748b}
td small.text-rose-700{color:#be123c}
tbody tr:hover{background:#f8fafc}
.rule{max-width:100%}.rule,.status{display:inline-block;font-size:11px;padding:2px 7px;border-radius:6px;font-weight:500;white-space:nowrap}
.status.pending{background:#f1f5f9}
.status.processing{background:#eff6ff}
.status.done{background:#ecfdf5}
dialog{margin:auto;border-radius:14px;width:min(520px,94vw);max-height:90dvh;color:#0f172a;overflow-wrap:anywhere}
dialog::backdrop{background:#0f172a55}
.message{white-space:pre-wrap;padding:14px;background:#f8fafc;border-left:3px solid #93b5ef;line-height:1.8}
textarea{width:100%;display:block;margin:6px 0 12px;font-size:13px}
@media(max-width:1000px){
  table,tbody{display:block}
  thead{display:none}
  tr{display:grid;grid-template-columns:minmax(0,1fr) minmax(0,1fr);gap:9px;padding:16px;border-bottom:1px solid var(--bz-border)}
  tr td:nth-child(n){padding:0;border:none;width:auto}
  td:nth-child(2){text-align:right}
  td:nth-child(n+3){grid-column:1/-1}
  td.subject{font-weight:500}
  .search{width:100%}
  .stat{padding:9px 12px}
  .stat strong{font-size:20px}
  nav{width:100%;gap:10px;font-size:12px;justify-content:space-between}
}
</style>

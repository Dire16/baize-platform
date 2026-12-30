<template>
  <div v-if="ws.switching || !ws.scope" class="bz-surface flex-1 grid place-items-center">
    <LatticeLoader v-if="ws.pending || ws.switching" label="载入数据域"/>
    <div v-else class="text-slate-500 text-center">{{ws.error || '暂无可用数据域'}}
      <button class="bz-btn-secondary ml-3 px-3 h-8" @click="ws.load">重试</button>
    </div>
  </div>
  <div v-else class="workbench" :class="{anchored:!!entry}">
    <div v-if="drawer" class="shade" @click="drawer=''"></div>
    <aside class="inbox bz-surface" :class="{opened:drawer==='inbox'}">
      <div class="flex items-center gap-3 px-3 shrink-0 border-b">
        <button v-for="t in tabs" :key="t" class="h-12 text-[12.5px] text-slate-500" :class="{active:t===tab}" @click="selectTab(t)">
          {{t}}<span v-if="t==='待办' && taskCount" class="text-blue-700 tabular ml-1">{{taskCount}}</span>
        </button>
        <button @click="tab==='会话'?loadHistory():tab==='待办'?refreshTasks():reload()" class="bz-btn-ghost ml-auto w-6 h-7" aria-label="刷新列表" title="刷新列表">
          <svg width="15" height="15" viewBox="0 0 20 20" stroke="currentColor" fill="none" stroke-width="1.6"><path d="M17 4v5h-5M17 9a7 7 0 1 0-1 5"/></svg>
        </button>
      </div>
      <div class="p-2 flex-1 overflow-y-auto">
        <template v-if="tab==='会话'">
          <p v-if="historyError" role="alert" class="notice">{{historyError}} <button class="text-blue-700" @click="loadHistory">重试</button></p>
          <p v-if="historyLoading" class="notice">正在加载会话…</p>
          <ChatList v-else :key="ws.epoch" :scope-id="ws.selected" :projects="projects" :chats="chats" :active="session.id"
            @start="change(undefined,$event)" @select="openChat" @created="projects.unshift($event)"
            @removed="removeProject" @renamed="renameProject" @edited="updateChat"/>
        </template>
        <template v-else-if="tab==='待办'">
          <div class="px-2 py-2 text-xs text-slate-500 flex justify-between">
            <span>{{auth.hasMenu('events')?'全部授权范围':'当前工作范围'}}</span>
            <span v-if="taskCount!=null">共 {{taskCount}} 件</span>
          </div>
          <p v-if="tasksError" class="notice" role="alert">{{tasksError}} <button class="text-blue-700" @click="refreshTasks">重试</button></p>
          <p v-else-if="!taskRows" class="notice">正在核对待办…</p>
          <template v-else>
            <p v-if="!taskRows.length" class="notice">当前没有待办事项</p>
            <InboxList :items="taskRows" compact :scope-id="ws.selected" :disabled="submitting||running" @inspect="inspectTask"/>
          </template>
        </template>
        <div v-else-if="error" class="notice"><BusinessText :text="error"/><button @click="reload()" class="ml-2 text-blue-700">重试</button></div>
        <template v-else>
          <button v-for="row in events" :key="row.instanceCode" class="event" :class="{current:entry?.graph.center.instanceCode===row.instanceCode}"
            :disabled="submitting" @click="inspect(row)">
            <span class="flex items-center gap-2">
              <b class="truncate" :title="row.title">{{row.properties.assetCode||row.title}}</b>
              <i class="ml-auto shrink-0" :class="{urgent:row.status==='OPEN'}">{{status(row.status)}}</i>
            </span>
            <span class="line-clamp-2 text-xs text-slate-500 leading-5 mt-1">{{row.title}}</span>
          </button>
          <p v-if="!events.length" class="notice">{{loading?'正在加载…':'当前范围暂无事件'}}</p>
        </template>
      </div>
      <button class="bz-btn-secondary m-3 h-8 shrink-0" @click="change(undefined,session.projectId)">＋ 新建会话</button>
    </aside>
    <section class="dialog bz-surface" :class="{empty:!session.messages.length}" :aria-busy="reading">
      <header class="px-3 sm:px-4 flex h-12 items-center gap-2 border-b shrink-0">
        <button class="bz-btn-secondary open-inbox px-2 h-7 text-xs shrink-0" @click="drawer='inbox'">会话与待办</button>
        <h2 class="font-semibold text-sm truncate">
          <span v-if="projectName" class="text-slate-500 font-normal">{{projectName}} / </span>
          {{entry?.graph.center.properties.assetCode || (session.messages.length || projectName ? session.name : '智能协同工作台')}}
        </h2>
        <button v-if="entry" class="bz-btn-ghost text-xs px-1 h-7" :disabled="running||submitting" @click="unlink">解除关联</button>
        <button v-if="entry" class="bz-btn-secondary open-map px-2 h-7 ml-auto" @click="drawer='map'">白泽图</button>
        <button v-else class="bz-btn-ghost ml-auto h-8 w-8 shrink-0" aria-label="新建会话" title="新建会话" @click="change(undefined,session.projectId)">
          <svg width="17" height="17" viewBox="0 0 20 20" stroke="currentColor" stroke-width="1.6" fill="none"><path d="M9 3H3v14h14v-6M9 9l7-7 2 2-7 7-3 1z"/></svg>
        </button>
      </header>
      <div v-if="!session.messages.length" class="welcome">
        <img :src="logo" width="54" height="54" class="rounded-xl mx-auto mb-4" alt="">
        <h1 class="font-semibold tracking-tight text-[22px]">今天想聊什么？</h1>
      </div>
      <div v-else ref="scroll" class="stream min-h-0 overflow-y-auto flex-1">
        <div class="lane space-y-7 py-5">
          <div v-for="m in session.messages" :key="m.id" class="space-y-3">
            <div v-if="m.files?.length" class="flex flex-wrap gap-2 justify-end">
              <details v-for="(file,i) in m.files" :key="i" class="bz-card text-xs p-2 max-w-full">
                <summary class="cursor-pointer break-all">{{file.name}}</summary>
                <img v-if="file.url" :src="file.url" alt="上传的图片" class="max-h-52 mt-2">
                <p class="max-h-40 overflow-auto whitespace-pre-wrap">{{file.preview||'仅预览 · 未提取文字'}}</p>
              </details>
            </div>
            <div class="bubble">{{m.question}}</div>
            <div v-if="m.chosen" class="text-right text-xs text-blue-700">已选择 · {{m.chosen}}</div>
            <FormDispatch v-if="m.distribute && !m.text && m===session.messages[session.messages.length-1]" :scope-id="ws.selected"
              :question="m.question==='下发表单'?'':m.question" :disabled="running"
              @submitting="submitting=$event" @sent="finishDraft(m,$event)"/>
            <p v-else-if="m.distribute && !m.text" class="text-xs text-slate-500">未下发，草稿已失效</p>
            <SendTask v-if="m.task && auth.hasMenu('events') && m===session.messages[session.messages.length-1]"
              :draft="m.task" :disabled="running" @submitting="submitting=$event" @done="finishDraft(m,{text:$event})"/>
            <p v-else-if="m.task" class="text-xs text-slate-500">未发送，草稿已失效</p>
            <p v-if="m.attached" class="text-xs text-slate-500">本轮含临时附件，预览已过期</p>
            <div v-if="m.source" class="border-l-2 pl-3 leading-5 text-slate-600">
              <div class="text-xs text-slate-500 mb-1"><BusinessLink label="事件台账" :info="eventInfo(m.source)"/> · {{status(m.source.status)}}</div>
              <BusinessText :text="m.source.properties.faultSummary || m.source.title" :names="directories[m.id]"/>
            </div>
            <details v-if="m.steps.length" class="steps text-xs text-slate-500">
              <summary class="cursor-pointer">
                <LatticeLoader v-if="m.busy" :label="m.steps[m.steps.length-1]" :glow="false" :font-size="12" :cell-size="3" :show-timer="true"/>
                <span v-else>{{m.error?'处理结束':'已完成 '+m.steps.length+' 步'}} · {{m.elapsed}}</span>
              </summary>
              <div class="border-l pl-3 ml-1 mt-1 leading-6" v-for="(step,i) in m.steps" :key="i"><BusinessText :text="step" :names="directories[m.id]"/></div>
            </details>
            <div v-if="m.model" class="flex flex-wrap items-center gap-2 text-xs text-slate-500">
              <span class="font-semibold text-blue-700">白泽 · {{m.model}}</span>
              <span v-if="m.objectType">{{m.objectType}}</span>
              <BusinessLink v-if="m.traceId" :info="directories[m.id][m.traceId]"/>
              <span v-if="m.action&&!m.receipt">{{session.active===m.id?'待确认草稿':'已失效'}}</span>
            </div>
            <p v-if="m.recording" class="text-xs text-slate-500" role="status">正在保存处理结果…</p>
            <ReplyText v-else-if="m.text && !(m.form && m.receipt)" :text="m.text" :names="directories[m.id]"/>
            <InboxList v-if="m.inbox" :items="m.inbox" :scope-id="ws.selected" :disabled="submitting||running" @inspect="inspectTask"/>
            <button v-else-if="m.model==='我的待办'" class="text-xs text-blue-700" @click="send(m.question)">重新查询最新待办 →</button>
            <p v-if="m.saveError && !m.busy" role="alert" class="text-xs text-red-700">保存失败 · <BusinessText :text="m.saveError" :names="directories[m.id]"/>
              <button class="ml-2 underline" @click="persist(session,m)">重新保存</button>
            </p>
            <div v-if="m.choices?.length && m===session.messages[session.messages.length-1] && !m.busy"
              class="intents" role="group" :aria-label="m.text">
              <button v-for="(choice,i) in m.choices" :key="i" :disabled="running||submitting" @click="choose(m,choice)">
                <span class="letter" aria-hidden="true">{{'ABC'[i]}}</span>
                <span><b>{{choice.label}}</b><small>{{choice.detail}}</small></span>
              </button>
              <button :disabled="running||submitting" @click="composer?.supplement(m.question)">
                <span class="letter" aria-hidden="true">…</span><span>其他，我再补充</span>
              </button>
            </div>
            <div v-else-if="m.choices && !m.busy" class="text-xs text-slate-500">已继续对话，这组选项已失效</div>
            <details v-for="(doc,i) in m.documents" :key="i" class="evidence">
              <summary>依据 · {{doc.title}}</summary>
              <p><BusinessText :text="doc.excerpt" :names="directories[m.id]"/></p>
            </details>
            <p v-if="m.advice" class="text-xs text-slate-500"><BusinessText :text="m.advice" :names="directories[m.id]"/></p>
            <p v-if="m.error" role="alert" class="text-red-700 bg-red-50 p-3 rounded-lg"><BusinessText :text="m.error" :names="directories[m.id]"/>
              <button v-if="!running && m.target" class="ml-2 underline" @click="send(m.question,[],m.target)">重试分析</button>
              <button v-else-if="!running&&!m.choices" class="ml-2 underline" @click="composer?.restore(m.question)">重新编辑</button>
              <RouterLink v-if="!running && auth.hasMenu('events') && !auth.currentUser?.sodReadonly &&
                m.source?.status==='OPEN' && m.source.industryDomain==='TRANSIT' &&
                m.source.authorizedActions.includes('ACTION_DISPATCH_WORKORDER')"
                class="bz-btn-secondary ml-2" :to="{path:'/events',query:{view:'mine',task:m.source.instanceCode,mode:'dispatch'}}">人工派单</RouterLink>
            </p>
            <div v-for="r in m.candidates" :key="r.instanceCode" class="bz-card p-3 flex flex-wrap gap-2 items-center">
              <BusinessLink :info="eventInfo(r)"/><small>{{status(r.status)}}</small>
              <button class="text-blue-700 ml-auto text-xs" @click="inspect(r)">分析事件 →</button>
            </div>
            <template v-if="m.entry">
              <div class="flex flex-wrap gap-2 text-xs text-slate-500">
                <BusinessLink v-if="!m.source" :info="eventInfo(m.entry.graph.center)"/>
                <span v-if="!m.source">{{status(m.entry.graph.center.status)}}</span>
                <span v-if="m.entry.priority">{{m.entry.priority==='URGENT'?'特急':'高优'}}</span>
                <BusinessLink v-if="m.entry.graph.center.externalRefNo" :info="orderInfo(m.entry.graph.center.externalRefNo,m.entry.graph.center.title)"/>
                <RouterLink v-if="auth.hasMenu('audit')" :to="{path:'/audit',query:{instanceCode:m.entry.graph.center.instanceCode}}" class="text-blue-700">一键复盘 →</RouterLink>
              </div>
              <details v-if="m.entry.graph.experiences.length" class="evidence">
                <summary>相关经验 · {{m.entry.graph.experiences.length}}</summary>
                <p v-for="exp in m.entry.graph.experiences" :key="exp.experienceTitle">{{exp.contributorName}} · <BusinessText :text="exp.experienceContent" :names="directories[m.id]"/></p>
              </details>
              <details v-if="m.entry.graph.nodes.some(n=>n.category==='rule')" class="evidence">
                <summary>适用规章</summary>
                <p v-for="rule in m.entry.graph.nodes.filter(n=>n.category==='rule')" :key="rule.id"><BusinessLink :info="nodeInfo(rule)"/></p>
              </details>
              <div v-if="m.entry.plans.length&&!m.action" class="grid gap-2">
                <button v-for="p in m.entry.plans" :key="p.planId" class="bz-card text-left p-3 hover:border-blue-300"
                  @click="preview(m.entry,p.planId)">
                  <strong>{{p.title}}</strong><span v-if="p.planId===m.draft?.planId" class="text-blue-700 ml-2 text-xs">模型建议</span>
                  <span class="mt-1 block text-xs text-slate-500">配置估算 · {{p.metrics.map(x=>x.label+' '+x.value+x.unit).join(' · ')}}</span>
                </button>
              </div>
              <p v-if="m.entry.graph.center.properties.repairProgress" class="text-xs text-slate-600">进度 · <BusinessText :text="m.entry.graph.center.properties.repairProgress" :names="directories[m.id]"/></p>
            </template>
            <ActionForm v-if="m.action" :entry="m.action==='ACTION_DISPATCH_WORKORDER'?m.entry:withoutPlans(m.entry)"
              :action="m.action" :draft="m.draft" :form="m.form" :request-id="m.requestId!" :decision-trace="m.traceId" :receipt="m.receipt" :disabled="session.active!==m.id || running" @resource="session.resource=$event" @submitting="submitting=$event"
              @dirty="edited=true" @success="saved(m,$event)"/>
          </div>
        </div>
      </div>
      <div v-if="reading" class="grid place-items-center py-5"><LatticeLoader label="读取会话"/></div>
      <div v-show="!reading" class="lane pb-4 shrink-0">
        <ChatComposer ref="composer" :key="session.id" :scope-id="ws.selected" :running="running" :locked="submitting||reading"
          :placeholder="entry?'继续询问当前事件，或聊点别的…':auth.hasMenu('events')?'输入问题，或说「通知李师傅，明早九点开会」':'直接描述你的问题或想办的事…'" @dirty="typing=$event" @send="(q,files,excerpt)=>send(q,files,undefined,undefined,excerpt)" @stop="stop"/>
        <div v-if="!session.messages.length" class="flex items-center justify-center flex-wrap mt-4 gap-2">
          <button class="bz-btn-ghost h-8 px-3" @click="send('我现在有哪些待办？')">我的待办</button>
          <button v-if="events.length" class="bz-btn-ghost h-8 px-3" @click="send('查看当前事件')">查看事件</button>
          <button v-if="canLeave" class="bz-btn-ghost h-8 px-3" @click="send('我要请假')">我要请假</button>
          <button v-if="auth.hasMenu('events') && !auth.currentUser?.sodReadonly" class="bz-btn-ghost h-8 px-3" @click="send('下发表单')">下发表单</button>
          <button class="bz-btn-ghost h-8 px-3" @click="composer?.restore('查询制度 ')">查询制度</button>
        </div>
        <p v-if="error" class="text-center text-red-700 text-xs mt-2"><BusinessText :text="error"/> <button @click="reload()">重试</button></p>
      </div>
    </section>
    <aside class="map bz-surface" v-if="entry" :class="{opened:drawer==='map'}">
      <BaizeGraph :key="entry.graph.center.instanceCode" :entry="entry" :active-resource="session.resource"/>
    </aside>
  </div>
</template>

<script setup lang="ts">
import {useModels,levels} from '@/stores/models'
import {computed,ref,watch,nextTick,onBeforeUnmount} from 'vue'
import {onBeforeRouteLeave,useRoute} from 'vue-router'
import {useAuthStore} from '@/stores/auth'
import {useWorkspace,type Entry,type Incident} from '@/stores/workspace'
import http,{extractErrorMessage,extractIntercept} from '@/api/http'
import {consult,type Draft,type BusinessForm,type PendingForm,type IntentChoice} from '@/api/workspaceDecision'
import logo from '@/assets/baize-logo.png'
import LatticeLoader from '@/components/LatticeLoader.vue'
import BaizeGraph from '@/components/workspace/BaizeGraph.vue'
import ActionForm,{type Receipt} from '@/components/workspace/ActionForm.vue'
import ChatComposer,{type Attachment} from '@/components/workspace/ChatComposer.vue'
import SendTask,{type TaskDraft} from '@/components/workspace/SendTask.vue'
import ChatList,{type Chat,type Project} from '@/components/workspace/ChatList.vue'
import FormDispatch from '@/components/workspace/FormDispatch.vue'

import BusinessLink from '@/components/BusinessLink.vue'
import BusinessText from '@/components/BusinessText.vue'
import {eventInfo,orderInfo,nodeInfo,entryNames,type Names} from '@/components/business'
import type {RecordName} from '@/api/workspaceDecision'
import {useInbox,type InboxItem} from '@/stores/inbox'
import InboxList from '@/components/workspace/InboxList.vue'
import ReplyText from '@/components/workspace/ReplyText.vue'
interface Message {
  inbox?:InboxItem[]
  recordNames?:RecordName[]
  task?:TaskDraft; attached?:boolean; saveError?:string; recording?:boolean
  batchId?:string
  distribute?:boolean
  choices?:IntentChoice[]; chosen?:string; attachmentText?:string; focusCode?:string
  pending?:PendingForm; form?:BusinessForm; objectType?:string; requestId?:string
  id:string; question:string; steps:string[]; busy:boolean; elapsed:string
  source?:Incident; target?:Incident; advice?:string; model?:string; traceId?:string; draft?:Draft; documents?:{title:string;excerpt:string}[]
  text?:string; error?:string; entry?:Entry; action?:string; receipt?:Receipt; files?:Attachment[]; candidates?:Incident[]
}
interface Session extends Chat {messages:Message[];entry?:Entry;resource?:string;active?:string;loaded:boolean}
const models=useModels()
const auth=useAuthStore(), ws=useWorkspace(), route=useRoute()
const events=ref<Incident[]>([])
const inbox=useInbox(), scopedTasks=ref<InboxItem[]>()
const taskRows=computed(()=>auth.hasMenu('events')?inbox.items:scopedTasks.value)
const taskCount=computed(()=>taskRows.value?.length)
const tasksError=computed(()=>auth.hasMenu('events')?inbox.error:error.value)
function selectTab(t:string){
  tab.value=t
  if(t==='待办')void refreshTasks()
}
function refreshTasks(){return auth.hasMenu('events')?inbox.refresh():reload()}
function inspectTask(task:InboxItem){
  const row=events.value.find(e=>e.instanceCode===task.id)
  if(!row){auth.showToast('该事件已变更，请刷新清单','amber');void reload();return}
  inspect(row)
}
const businessRecords=computed(()=>{
  const names:Names=Object.create(null)
  for(const e of events.value)addEvent(names,e)
  for(const scope of ws.scopes)names[scope.id]={kind:'业务范围',title:scope.name,description:'本次查询或办理所在的业务范围。',code:scope.id}
  return names
})
function addEvent(names:Names,e:Incident){
  names[e.instanceCode]=eventInfo(e)
  if(e.externalRefNo)names[e.externalRefNo]=orderInfo(e.externalRefNo,e.title)
}
const directories=computed(()=>Object.fromEntries(session.value.messages.map(m=>[m.id,directory(m)])))
function directory(m:Message){
  const focused=m.entry || (m.focusCode===entry.value?.graph.center.instanceCode?entry.value:undefined)
  const names:Names={...businessRecords.value,...entryNames(focused)}
  if(m.source)addEvent(names,m.source)
  for(const e of m.candidates||[])addEvent(names,e)
  for(const r of m.recordNames||[]){
    if(names[r.code])continue
    names[r.code]={kind:m.objectType||'台账记录',title:r.title,description:'本次查询返回的台账记录。',code:r.code}
    if(r.reference)names[r.reference]=orderInfo(r.reference,r.title)
  }
  const isInbox=m.model==='我的待办'
  if(m.traceId)names[m.traceId]={kind:isInbox?'待办查询':'白泽建议',title:isInbox?'查询记录':'本次分析',description:[m.model,m.question].filter(Boolean).join(' · '),code:m.traceId}
  return names
}
const tabs=['会话','待办','事件'],tab=ref('会话'),drawer=ref('')
const canLeave=computed(()=>auth.currentUser?.allowedActions.some(a=>['ALL','ACTION_OA_LEAVE'].includes(a)))
const loading=ref(false),error=ref(''),running=ref(false),typing=ref(false),edited=ref(false),submitting=ref(false)
const composer=ref<InstanceType<typeof ChatComposer>>(),scroll=ref<HTMLElement>()
function uuid(){
  // randomUUID is unavailable on intranet HTTP origins.
  const bytes=crypto.getRandomValues(new Uint8Array(16))
  bytes[6]=(bytes[6]&15)|64
  bytes[8]=(bytes[8]&63)|128
  return Array.from(bytes,(n,i)=>([4,6,8,10].includes(i)?'-':'')+n.toString(16).padStart(2,'0')).join('')
}
function blank(projectId?:string|null):Session{return {id:uuid(),name:'新会话',projectId:projectId||null,messages:[],loaded:true}}
const sessions=ref<Session[]>([blank()]),session=ref<Session>(sessions.value[0])
const projects=ref<Project[]>([]),historyLoading=ref(false),historyError=ref(''),reading=ref(false)
const projectName=computed(()=>projects.value.find(p=>p.id===session.value.projectId)?.name)
const chats=computed(()=>sessions.value.filter(s=>!s.loaded||s.messages.length))
const entry=computed(()=>session.value.entry)
const withoutPlans=(value?:Entry)=>value?{...value,plans:[]}:undefined
const status=(s:string)=>({OPEN:'待派单',DISPATCHING:'已派单',IN_PROGRESS:'处理中',CLOSED:'已完成'} as Record<string,string>)[s]||s
let controller:AbortController|undefined, listController:AbortController|undefined
let historyController:AbortController|undefined,readController:AbortController|undefined
async function loadHistory(){
  historyController?.abort()
  const signal=(historyController=new AbortController()).signal
  historyLoading.value=true
  historyError.value=''
  try{
    const {data}=await http.get('/workspace/history',{params:{scopeId:ws.selected},signal})
    if(signal.aborted)return
    projects.value=data.data.projects
    const local=new Map(sessions.value.map(s=>[s.id,s]))
    const history:Session[]=data.data.chats.map((chat:Chat)=>{
      const existing=local.get(chat.id)
      local.delete(chat.id)
      return existing ? Object.assign(existing,chat) : {...chat,loaded:false,messages:[]}
    })
    sessions.value=[...local.values(),...history]
    if(session.value.projectId&&!projectName.value)session.value.projectId=null
  }catch(e){
    if(!signal.aborted)historyError.value=extractErrorMessage(e,'无法加载会话')
  }finally{if(!signal.aborted)historyLoading.value=false}
}
function removeProject(id:string){
  projects.value=projects.value.filter(p=>p.id!==id)
  for(const chat of sessions.value)if(chat.projectId===id)chat.projectId=null
}
function renameProject(project:Project){
  const item=projects.value.find(p=>p.id===project.id)
  if(item)item.name=project.name
}
function updateChat(chat:Chat){
  const item=sessions.value.find(s=>s.id===chat.id)
  if(item)Object.assign(item,chat)
}
async function openChat(id:string){
  cancelRead()
  const target=sessions.value.find(s=>s.id===id)
  if(!target)return
  if(!target.loaded){
    const signal=(readController=new AbortController()).signal
    reading.value=true
    try{
      const {data}=await http.get('/workspace/history/chats/'+id,{params:{scopeId:ws.selected},signal})
      if(signal.aborted)return
      target.messages=data.data.map((m:Partial<Message>)=>({...m,id:uuid(),steps:[],busy:false,elapsed:''}))
      const code=target.messages[target.messages.length-1]?.focusCode
      if(code){
        // Recheck current access instead of replaying an old event snapshot.
        try{target.entry=await queryDetail(code,signal)}
        catch{if(!signal.aborted)auth.showToast('关联事件已不可用，已恢复会话文字','amber')}
        if(signal.aborted)return
      }
      target.loaded=true
    }catch(e){
      if(!signal.aborted)auth.showToast(extractErrorMessage(e,'会话加载失败'),'danger')
      return
    }finally{if(!signal.aborted)reading.value=false}
  }
  change(target)
}
function cancelRead(){readController?.abort();reading.value=false}
const writes=new WeakMap<Session,Promise<void>>()
function persist(chat:Session,m:Message){
  if(!sessions.value.includes(chat)||!ws.selected)return
  let text=m.text
  if(m.busy)text='本轮尚未收到完整回复。'
  else if(m.task)text='协同消息草稿已失效。发送记录可在「我发出的」查看。'
  else if(m.distribute&&!m.batchId)text='下发表单草稿已失效。'
  else if(m.receipt&&!m.form)text=[text,m.receipt.detail,m.receipt.receiptNo].filter(Boolean).join('\n')
  else if(m.action&&!m.receipt)text=[text,'办理草稿已失效。'].filter(Boolean).join('\n')
  const turn={question:m.question,text,error:m.error,model:m.model,traceId:m.traceId,batchId:m.batchId,
    attached:!!m.files?.length,chosen:m.chosen,focusCode:chat.entry?.graph.center.instanceCode}
  const scopeId=ws.selected,token=auth.token
  m.saveError=undefined
  // Keep the initial question, answer and any subsequent confirmation in order.
  const write=async()=>{
    if(token!==localStorage.getItem('baize_jwt_token')){
      m.saveError='登录状态已改变'
      return
    }
    try{
      const body={name:chat.name,projectId:chat.projectId,turn}
      // Small writes can finish even if the user reloads the page.
      const keepalive=new Blob([JSON.stringify(body)]).size<60000
      await http.put('/workspace/history/chats/'+chat.id+'/turns/'+m.id,body,
        {params:{scopeId},adapter:'fetch',fetchOptions:{keepalive}})
      m.saveError=undefined
    }catch(e){m.saveError=extractErrorMessage(e)}
  }
  const pending=(writes.get(chat)||Promise.resolve()).then(write)
  writes.set(chat,pending)
  return pending
}
async function finishDraft(m:Message,result:{text:string;batchId?:string}){
  Object.assign(m,result)
  m.task=undefined
  m.recording=true
  await persist(session.value,m)
  m.recording=false
  void bottom()
}
watch([typing,edited,submitting],()=>{ws.dirty=typing.value||edited.value;ws.saving=submitting.value},{flush:'sync'})
function stop(){controller?.abort();running.value=false}
function clear(){
  stop();listController?.abort();historyController?.abort();cancelRead()
  sessions.value.forEach(s=>s.messages.forEach(m=>m.files?.forEach(f=>{if(f.url)URL.revokeObjectURL(f.url)})))
  sessions.value=[blank()];session.value=sessions.value[0]
  projects.value=[];historyError.value='';historyLoading.value=false
  drawer.value='';events.value=[];scopedTasks.value=undefined;tab.value='会话';error.value=''
  typing.value=edited.value=submitting.value=false
}
function change(target?:Session,projectId?:string|null){
  cancelRead()
  if(target===session.value){drawer.value='';return}
  if(submitting.value||!ws.mayLeave())return
  stop()
  if(!session.value.messages.length)sessions.value=sessions.value.filter(s=>s!==session.value)
  if(!target){
    sessions.value.unshift(blank(projectId));target=sessions.value[0]
  }
  tab.value='会话'
  session.value=target||session.value
  edited.value=typing.value=false;drawer.value='';void bottom(true)
}
function unlink(){
  if(edited.value&&!ws.mayLeave())return
  session.value.entry=undefined;session.value.active=undefined;edited.value=false
}
function preview(item:Entry,plan:string){
  if(submitting.value||running.value)return
  if(session.value.entry!==item){
    if(edited.value&&!ws.mayLeave())return
    unlinkDraft(session.value)
  }
  session.value.entry=item
  session.value.resource=plan==='PLAN_A'?item.graph.nodes.find(n=>n.category==='asset')?.id:undefined
}
async function bottom(showStart=false){
  await nextTick()
  const panel=scroll.value
  if(!panel)return
  const latest=panel.firstElementChild?.lastElementChild
  if(showStart && latest){
    panel.scrollTop+=latest.getBoundingClientRect().top-panel.getBoundingClientRect().top-20
  }else panel.scrollTop=panel.scrollHeight
}
async function reload(initial=false){
  if(!ws.scope)return
  listController?.abort()
  const signal=(listController=new AbortController()).signal
  loading.value=true;error.value=''
  try{
    const res=await http.get('/workspace/bootstrap',{params:{scopeId:ws.selected},signal})
    if(signal.aborted)return
    events.value=res.data.data.events
    scopedTasks.value=res.data.data.inbox
    if((!initial||ws.command) && auth.hasMenu('events'))void inbox.refresh()
    if(!initial)return
    const command=ws.command
    ws.command=''
    const code=command.startsWith('event:')?command.slice(6):String(route.query.instanceCode||'')
    if (code) {
      const record=events.value.find(e=>e.instanceCode===code)
      if(record && route.query.actionCode==='ACTION_REPAIR_FEEDBACK' && record.authorizedActions.includes('ACTION_REPAIR_FEEDBACK')){
        void send('请核对这张工单的当前进度和待补项，我要回填维修进度。',[],record)
      }else if(record)inspect(record,command.startsWith('event:') || route.query.actionCode==='ACTION_DISPATCH_WORKORDER'?'fresh':undefined)
      else error.value='当前数据域未找到该事件'
    }else if(command==='water'){
      const domainEvents=events.value.filter(e=>e.properties.assetCode==='PUMP-N1-02')
      const record=domainEvents.find(e=>e.status==='OPEN')||domainEvents[0]
      if(record)inspect(record,command)
      else error.value='该数据域缺少演示样例'
    }else if(command){
      const labels:Record<string,string>={east:'查询城东场站',finance:'查看财务招采制度',readonly:'监管派单校验',leave:'我要请假'}
      if(labels[command])void send(labels[command],[],undefined,command)
    }
  }catch(e){
    if(!signal.aborted)error.value=extractErrorMessage(e,'工作台加载失败')
  }finally{if(!signal.aborted)loading.value=false}
}
watch(()=>[ws.epoch,ws.switching,route.query.instanceCode],()=>{
  clear()
  if(ws.switching||!ws.scope)return
  const target=ws.scopes.find(s=>s.id===route.query.scopeId)
  if(target&&target.id!==ws.selected){ws.select(target.id);return}
  void loadHistory()
  void reload(true)
},{immediate:true})
onBeforeRouteLeave(()=>ws.switching||(!submitting.value&&ws.mayLeave()))
onBeforeUnmount(clear)
function inspect(row:Incident,demo?:string){
  if(submitting.value||edited.value&&!ws.mayLeave())return
  stop();drawer.value='';edited.value=false
  const name=row.properties.assetCode||row.title
  const question=demo==='fresh'
    ? '请分析 '+name+' 的告警，比选方案，优先减少乘客等待。若尚未派单，请拟一份派单草稿。'
    : '请分析 '+name+' 的当前状况，给出处置建议和我可以办理的下一步草稿。'
  void send(question,[],row,demo)
}
async function queryDetail(code:string,signal:AbortSignal):Promise<Entry>{
  const result=await http.get('/workspace/detail',{params:{scopeId:ws.selected,instanceCode:code},signal})
  return result.data.data
}
async function saved(m:Message,receipt:Receipt){
  const epoch=ws.epoch
  if(!session.value.messages.includes(m))return
  m.receipt=receipt
  m.pending=undefined
  if(m.form)m.text=receipt.detail+' · '+receipt.receiptNo
  persist(session.value,m)
  session.value.active=undefined;edited.value=false
  void bottom()
  await reload()
  if(ws.epoch!==epoch||!m.entry)return
  try{
    const result=await queryDetail(receipt.instanceCode,new AbortController().signal)
    if(ws.epoch===epoch&&session.value.messages.includes(m)){
      if(session.value.entry===m.entry){
        session.value.entry=result
        session.value.resource=undefined
      }
      m.source=undefined
      m.entry=result
    }
  }catch{if(ws.epoch===epoch)error.value='办理已提交，详情刷新失败'}
}
function choose(m:Message,choice:IntentChoice){
  if(m!==session.value.messages[session.value.messages.length-1] || !m.choices?.includes(choice))return
  void send(m.question,m.files,undefined,undefined,m.attachmentText,choice)
}
async function send(question:string,files:Attachment[]=[],target?:Incident,demo?:string,attachmentText?:string,
                    selection?:IntentChoice){
  if(running.value||submitting.value||reading.value||!ws.scope)return
  const current=session.value
  const signal=(controller=new AbortController()).signal
  const started=performance.now()
  running.value=true
  const q=question||(attachmentText?'请提炼附件中的关键信息和待办事项':'查看附件')
  if(!current.messages.length)current.name=Array.from(q).slice(0,32).join('')
  sessions.value=[current,...sessions.value.filter(s=>s!==current)]
  if(!selection)current.messages.push({id:uuid(),question:q,busy:true,elapsed:'',steps:[],files,target,
    focusCode:target?.instanceCode||entry.value?.graph.center.instanceCode})
  const m=current.messages[current.messages.length-1]
  if(selection){
    m.busy=true
    m.error=undefined
    m.chosen=selection.label
  }
  const stage=(label:string)=>{if(!signal.aborted)m.steps.push(label)}
  if(!selection)persist(current,m)
  void bottom()
  try{
    if(!selection && !target && !files.length && auth.hasMenu('events') && q==='下发表单'){
      m.distribute=true
      return
    }
    if(files.length && !question && !attachmentText){
      stage('查看本次上传')
      m.text='附件已就绪，仅供本次会话预览。未发送给模型。'
      return
    }
    // Explicit access checks have no AI-generated content and must reach the real guard.
    if(demo==='east'||demo==='finance'||demo==='readonly'){
      stage('仅校验访问权限，不调用模型')
      if(demo==='east')await http.get('/ontology/instances',{params:{objectType:'Incident',depotId:'DEPOT_EAST'},signal})
      if(demo==='finance')await http.get('/kb/search',{params:{kbId:'KB_FIN_SECRET'},signal})
      if(demo==='readonly')await http.post('/actions/verify-execute',{actionCode:'ACTION_DISPATCH_WORKORDER',targetDepotId:ws.scope.depotId,checkOnly:true},{signal})
      m.text='校验通过，未办理任何业务。'
      return
    }
    if(target){
      stage('读取当前事件与白泽图')
      const context=await queryDetail(target.instanceCode,signal)
      if(signal.aborted)return
      unlinkDraft(current)
      current.entry=context
      m.source=context.graph.center
      void bottom(true)
    }
    stage('识别请求')
    const history=current.messages.slice(0,-1).filter(t=>(t.traceId||t.batchId) && t.text && !t.error && !t.files?.length && !t.attached)
      .slice(-4).map(t=>({question:t.question.slice(0,400),reply:t.text!.slice(0,600),pending:t.pending,batchId:t.batchId}))
    const answer=await consult({
      ...models.params,question:q,scopeId:ws.selected,focusCode:m.focusCode,intent:selection?.intent,
      selected:!!target,history,attachmentText
    },signal,stage)
    if(signal.aborted)return
    const {entry:detail,draft,meta,action}=answer
    if(meta.tool==='MESSAGE'){
      m.task={recipient:answer.recipient||'',code:'',content:answer.content||''}
      return
    }
    m.batchId=answer.batchId
    if(meta.tool==='DISTRIBUTE'){
      m.distribute=true
      m.traceId=answer.traceId
      return
    }
    if(meta.tool==='TODOS'){
      m.text=answer.reply
      m.inbox=answer.inbox?.length?answer.inbox:answer.relatedRepairs||[]
      m.traceId=answer.traceId
      m.model='我的待办'
      void refreshTasks()
      return
    }
    m.choices=answer.choices
    m.attachmentText=answer.choices?.length?attachmentText:undefined
    m.text=answer.reply
    m.recordNames=answer.recordNames
    m.traceId=answer.traceId
    m.objectType=answer.objectType
    m.documents=answer.documents
    m.candidates=answer.candidates
    m.model=meta.tool==='FORM_STATUS'?'填报记录':[meta.calls[meta.calls.length-1]?.model,meta.reasoningEffort?levels[meta.reasoningEffort]+'强度':''].filter(Boolean).join(' · ')
    for(const call of meta.calls){
      stage([call.phase==='route'?'请求识别':'建议生成',call.model,(call.elapsedMs/1000).toFixed(1)+' 秒',call.tokens?call.tokens+' tokens':''].filter(Boolean).join(' · '))
    }
    stage('已保存分析记录')
    if(meta.tool==='CLARIFY')return
    if(detail||action||answer.pending||current.messages.some(t=>t.id===current.active&&t.form)){
      if(edited.value&&!ws.mayLeave()){
        m.advice='已保留此前编辑的草稿，本轮建议未应用。'
        return
      }
      unlinkDraft(current)
      m.pending=answer.pending
      m.form=answer.form
      current.entry=m.entry=detail
      m.draft=draft
      current.resource=draft.resource
      if(action){
        m.requestId=Array.from(crypto.getRandomValues(new Uint8Array(16)),n=>n.toString(16).padStart(2,'0')).join('')
        current.active=m.id
        m.action=action
      }
    }
  }catch(e){
    if(selection)m.chosen=undefined
    if(signal.aborted){m.error='已停止';return}
    const intercept=extractIntercept(e)
    m.error=intercept?intercept.message+' · '+intercept.code+(intercept.traceId?' · '+intercept.traceId:''):extractErrorMessage(e,'处理失败')
  }finally{
    m.busy=false;const seconds=(performance.now()-started)/1000
    m.elapsed=seconds<.1?'不到 0.1 秒':seconds.toFixed(1)+' 秒'
    persist(current,m)
    if(controller?.signal===signal){running.value=false;void bottom(true)}
  }
}
function unlinkDraft(s:Session){edited.value=false;s.active=undefined;s.resource=undefined}
</script>

<style scoped>
.workbench{container-type:inline-size;display:flex;flex:1;gap:12px;min-height:0;position:relative}
.inbox,.map,.dialog{display:flex;flex-direction:column;min-height:0;min-width:0}
.inbox{width:clamp(228px,21%,288px);flex-shrink:0}
.dialog{flex:1}
.map{width:320px;flex-shrink:0}
.active{color:var(--bz-accent);border-bottom:2px solid;font-weight:600}
.event{display:block;width:100%;text-align:left;padding:12px 10px;border-radius:8px;color:var(--bz-text-primary);margin-bottom:4px;overflow-wrap:anywhere}
.event:hover{background:var(--bz-bg-hover)}
.event.current{color:var(--bz-accent);background:var(--bz-accent-soft);box-shadow:inset 2px 0 var(--bz-accent)}
.event small{color:var(--bz-text-muted);font-size:11px}
.event i{font-size:11px;color:var(--bz-text-muted);font-style:normal}
.event i.urgent{color:#b45309}
.lane{width:min(100%,760px);padding-left:clamp(14px,2.2vw,32px);padding-right:clamp(14px,2.2vw,32px);margin:0 auto;overflow-wrap:anywhere}
.welcome{margin:auto 0 24px;text-align:center}
.empty .lane{margin-bottom:auto}
.bubble{margin-left:auto;max-width:85%;width:fit-content;padding:10px 14px;border-radius:10px;background:#f2f5fa;color:#1e293b;white-space:pre-wrap}
.steps summary{width:fit-content;line-height:20px}
.intents{max-width:490px;border:1px solid var(--bz-border);border-radius:10px;overflow:hidden}
.intents button{display:flex;align-items:center;gap:12px;width:100%;padding:12px 14px;text-align:left;line-height:1.5}
.intents button+button{border-top:1px solid var(--bz-border)}
.intents button:last-child{font-size:13px;color:var(--bz-text-secondary)}
.intents button:is(:hover,:focus-visible):enabled{background:var(--bz-accent-soft);color:var(--bz-accent)}
.intents button:focus-visible{outline:2px solid var(--bz-accent);outline-offset:-2px}
.intents .letter{flex:none;width:26px;line-height:24px;text-align:center;border:1px solid var(--bz-border-strong);border-radius:6px;font-size:13px}
.intents button:is(:hover,:focus-visible):enabled .letter{border-color:var(--bz-accent);background:var(--bz-accent);color:white}
.intents b{font-weight:600}
.intents small{display:block;margin-top:2px;font-size:12px;color:var(--bz-text-secondary)}
.notice{padding:16px 8px;color:var(--bz-text-muted);font-size:12px}
.evidence{border-left:2px solid var(--bz-accent-border);padding-left:12px;color:var(--bz-text-secondary);font-size:12px}
.evidence summary{cursor:pointer;color:var(--bz-accent)}
.evidence p{margin-top:6px}
.open-map,.open-inbox{display:none}
.shade{position:absolute;inset:0;background:rgb(15 23 42/.28);border-radius:12px;z-index:10}
@container (max-width:1119px){
  .anchored .inbox{display:none}
  .anchored .open-inbox{display:inline-flex}
  .map{width:288px}
}
@container (max-width:859px){
  .map,.inbox{display:none}
  .open-map,.open-inbox{display:inline-flex}
}
.inbox.opened,.map.opened{position:absolute;display:flex;top:0;bottom:0;z-index:12;width:min(88%,360px);box-shadow:var(--bz-shadow-sm)}
.map.opened{right:0}
@media(max-width:520px){.lane{padding-left:12px;padding-right:12px}.welcome{margin-bottom:18px}}
</style>

<template>
 <div class="review work" :class="{reading:mobileDetail}">
  <aside class="bz-surface min-w-0 flex flex-col overflow-hidden">
   <form class="tools divider p-3" @submit.prevent="search()">
    <input v-model="q" class="bz-input flex-1 min-w-0" placeholder="事件、工单号、追踪号" aria-label="搜索事件">
    <button class="bz-btn-secondary">查询</button>
    <div class="grid grid-cols-2 gap-2 w-full">
     <select v-model="depot" class="bz-input" aria-label="场站" @change="search()">
      <option value="">全部场站</option><option v-for="s in list?.sites" :key="s.depot" :value="s.depot">{{s.site}}</option>
     </select>
     <select v-model="status" class="bz-input" aria-label="状态" @change="search()">
      <option value="">全部状态</option><option v-for="s in list?.statuses" :key="s" :value="s">{{name(s)}}</option>
     </select>
    </div>
   </form>
   <div class="work" ref="scroll">
    <p v-if="listError" class="failure">{{listError}}</p>
    <p v-else-if="!list?.items.length" class="blank">{{busy?'正在加载事件…':'没有符合条件的事件'}}</p>
    <button v-for="item in list?.items" :key="item.code" class="row divider" :class="{selected:item.code===code}" @click="choose(item.code)">
     <span class="flex justify-between items-center gap-2"><small class="truncate">{{item.site}}</small><span class="text-xs shrink-0" :class="item.status==='CLOSED'?'text-emerald-700':'text-blue-700'">{{name(item.status)}}</span></span>
     <strong class="line-clamp-2 my-1.5 font-medium">{{item.title}}</strong>
     <code>{{item.code}}</code>
    </button>
   </div>
   <div class="pager" v-if="list">
    <button :disabled="list.page===1" @click="search(list.page-1)">上一页</button>
    <span>{{list.page}} / {{Math.ceil(list.total/list.size)||1}} 页 · {{list.total}} 条</span>
    <button :disabled="list.page*list.size>=list.total" @click="search(list.page+1)">下一页</button>
   </div>
  </aside>
  <section class="bz-surface work min-w-0" ref="pane">
   <button class="link back m-3" @click="mobileDetail=false">← 返回事件列表</button>
   <p v-if="error" class="failure">{{error}}</p>
   <p v-else-if="loading||!detail" class="blank">{{loading?'正在读取审计凭证…':'请选择左侧事件查看复盘'}}</p>
   <template v-else>
    <div class="p-5 divider">
     <div class="flex flex-wrap gap-2 items-center mb-2">
      <span class="mark">{{name(detail.item.status)}}</span><small>{{detail.item.site}}</small><code>{{detail.item.code}}</code>
      <button v-if="canSupervise" class="bz-btn-primary btn ml-auto" @click="editing=!editing">{{editing?'取消':'发起督办'}}</button>
     </div>
     <h3>{{detail.item.title}}</h3>
     <div class="quiet mt-2 flex flex-wrap gap-x-5 gap-y-1">
      <span>登记于 {{stamp(detail.item.started)}}</span><span>{{name(detail.item.source)}}</span>
      <span v-if="detail.item.reference">业务编号 {{detail.item.reference}}</span>
      <span>{{detail.logs.length}} 条凭证</span>
     </div>
     <form v-if="editing" class="mt-3" @submit.prevent="send">
      <textarea v-model="note" maxlength="200" required class="bz-input w-full p-3" placeholder="填写督办要求，将显示在一线工作台的事件时间轴中"></textarea>
      <div class="tools justify-between mt-1"><small>仅登记提醒，工单状态与责任人保持不变</small>
       <button class="bz-btn-primary" :disabled="sending||!note.trim()">确认督办</button>
      </div>
     </form>
     <p v-if="notice" class="mt-2 text-xs" role="status">{{notice}}</p>
    </div>
    <div class="flow">
     <article>
      <h4>原始记录 <small>{{original?'登记快照':'台账登记时间'}}</small></h4>
      <p v-if="original">{{original.data.initialTitle}} · {{name(original.data.status)}} · {{original.operator}}</p>
      <p v-else>登记时间 {{stamp(detail.item.started)}}，未留存原始快照。</p>
      <code v-if="original">{{original.trace}}</code>
     </article>
     <article>
      <h4>规章与交接 <small>核验依据及待补信息</small></h4>
      <div v-for="rule in rules" :key="rule" class="inline-block mr-2 my-1"><span class="mark">{{rule}}</span></div>
      <p v-if="!rules.length">暂无规章引用记录</p>
      <p v-for="todo in detail.todos" :key="todo.started" :class="todo.resolved?'':'text-amber-700'">
       {{todo.title}} · {{name(todo.status)}} <small>{{stamp(todo.resolved||todo.started)}}</small>
      </p>
      <p v-if="!detail.todos.length" class="quiet">未登记交接待办</p>
     </article>
     <article>
      <h4>方案比选与人工修改 <small>{{decisions.length}} 次模型建议</small></h4>
      <p v-if="!decisions.length">暂无关联的模型建议快照</p>
      <details v-for="(l,index) in decisions" :key="l.trace" :open="index===decisions.length-1">
       <summary>{{stamp(l.time)}}　{{l.data.modelId}} {{l.data.reasoningEffort?'· '+name(l.data.reasoningEffort):''}}
        <b class="ml-2 text-blue-700" v-if="l.data.planId">建议{{name(l.data.planId)}}</b>
       </summary>
       <div class="plans" v-if="l.data.plans?.length">
        <div v-for="plan in l.data.plans" :key="plan.planId" :class="{picked:plan.planId===l.data.planId}">
         <h4>{{plan.title}}</h4><div v-for="m in plan.metrics" :key="m.label" class="flex justify-between gap-2"><span>{{m.label}}</span><b>{{m.value}}{{m.unit}}</b></div>
        </div>
       </div>
       <p v-if="l.data.draft?.assigneeCode">建议派给 {{l.data.draft.assigneeCode}} · {{name(l.data.draft.priority)}} {{l.data.draft.resource}}</p>
       <code>{{l.trace}}</code>
      </details>
      <div v-for="l in submissions" :key="l.trace" class="mt-2">
       <p v-for="(pair,key) in l.changes" :key="key" class="change">{{name(String(key))}}　<del>{{name(pair.before)}}</del> → <b>{{name(pair.after)}}</b></p>
       <p v-if="!l.data.decisionTrace">派单已确认，未关联模型草稿，无法比较。</p>
       <p v-else-if="!Object.keys(l.changes).length">派单方案、资源、优先级和维修员与模型建议一致。</p>
       <code v-if="l.data.decisionTrace">对应建议 {{l.data.decisionTrace}}</code>
      </div>
     </article>
     <article>
      <h4>确认与回执 <small>按发生时间排列</small></h4>
      <p v-if="!receipts.length">尚未产生办理回执</p>
      <div v-for="l in receipts" :key="l.trace" class="receipt">
       <div class="flex flex-wrap items-center gap-2">
        <b>{{name(l.data.actionCode||l.type)}}</b><small>{{stamp(l.time)}} · {{l.operator}} / {{name(l.role)}}</small>
       </div>
       <p>{{l.detail}}</p>
       <p v-if="l.data.receiptNo">{{name(detail.item.source)}}回执　<b>{{l.data.receiptNo}}</b> · {{name(l.data.status)}}</p>
       <p v-if="l.data.fromStatus" class="quiet">{{name(l.data.fromStatus)}} → {{name(l.data.status)}} · {{l.data.scopeId}}</p>
       <p v-if="l.rules.length" class="quiet">执行依据　{{l.rules.join('、')}}</p>
       <p v-if="l.t1" class="quiet">历史节点　接报 {{stamp(l.t1)}} · 接单 {{stamp(l.t2)}} · 提交 {{stamp(l.t3)}} · 审批 {{stamp(l.t4)}}</p>
       <code>{{l.account}} · {{l.trace}}</code>
      </div>
     </article>
    </div>
   </template>
  </section>
 </div>
</template>
<script setup lang="ts">
import {computed,ref,watch} from 'vue'
import {useAuthStore} from '@/stores/auth'
import http,{extractErrorMessage} from '@/api/http'
import {name,stamp,useRead,type Page,type Site,type CaseItem} from './review'
import type {Plan} from '@/stores/workspace'
interface Log{
 trace:string;time:string;operator:string;role:string;account:string;type:string;detail:string;rules:string[]
 changes:Record<string,{before:string;after:string}>;t1?:string;t2?:string;t3?:string;t4?:string
 data:{initialTitle?:string;status:string;fromStatus?:string;actionCode?:string;decisionTrace?:string;modelId?:string
  reasoningEffort?:string;planId?:string;plans?:Plan[];draft?:Record<string,string>;scopeId?:string;receiptNo?:string}
}
interface Replay{item:CaseItem;logs:Log[];todos:{started:string;resolved?:string;title:string;status:string}[]}
const props=defineProps<{target:string;revision:number}>()
const auth=useAuthStore()
const {data:list,read:cases,error:listError,loading:busy}=useRead<Page<CaseItem>&{sites:Site[];statuses:string[]}>('cases')
const {data:detail,read,error,loading}=useRead<Replay>('replay')
const q=ref(''),depot=ref(''),status=ref(''),code=ref(''),mobileDetail=ref(false)
const pane=ref<HTMLElement>(),scroll=ref<HTMLElement>()
const editing=ref(false),sending=ref(false),note=ref(''),notice=ref('')
const logs=computed(()=>detail.value?.logs||[])
const original=computed(()=>logs.value.find(l=>l.data.initialTitle))
const rules=computed(()=>[...new Set(logs.value.flatMap(l=>l.rules))])
const decisions=computed(()=>logs.value.filter(l=>l.data.modelId))
const submissions=computed(()=>logs.value.filter(l=>l.data.actionCode==='ACTION_DISPATCH_WORKORDER'))
const receipts=computed(()=>logs.value.filter(l=>!l.data.initialTitle&&!l.data.modelId))
const canSupervise=computed(()=>detail.value?.item.kind==='Incident'&&['OPEN','DISPATCHING','IN_PROGRESS'].includes(detail.value.item.status)
 &&auth.currentUser?.allowedActions.some(a=>a==='ALL'||a==='ACTION_GROUP_SUPERVISE'))
function choose(id:string,show=true){
 code.value=id
 mobileDetail.value=show
 editing.value=false
 note.value=notice.value=error.value=''
 pane.value?.scrollTo(0,0)
 if(id)void read({instanceCode:id})
 else detail.value=undefined
}
async function search(page=1,preserve=''){
 const res=await cases({page,q:q.value,status:status.value,depot:depot.value})
 if(!res)return
 scroll.value?.scrollTo(0,0)
 const target=res.items.find(i=>i.code===preserve)?.code
 choose(target||res.items[0]?.code||'',!!target&&mobileDetail.value)
}
watch(()=>props.target,id=>{
 q.value=id;status.value=depot.value=''
 mobileDetail.value=!!id
 void search(1,id)
},{immediate:true})
watch(()=>props.revision,()=>search(list.value?.page,code.value))
async function send(){
 const instanceCode=code.value
 sending.value=true
 try{
  await http.post('/audit/supervise',{instanceCode,note:note.value})
  if(code.value!==instanceCode)return
  editing.value=false
  note.value=''
  notice.value='督办已登记，一线人员可在事件时间轴查看。'
  await read({instanceCode})
 }catch(e){if(code.value===instanceCode)notice.value=extractErrorMessage(e)}
 finally{sending.value=false}
}
</script>
<style scoped>
.review{display:grid;grid-template-columns:clamp(268px,27%,360px) minmax(0,1fr);gap:12px}
.row{display:block;width:100%;padding:14px 15px;text-align:left;border-left:3px solid transparent}
.row:hover{background:var(--bz-bg-hover)}
.row.selected{background:var(--bz-accent-soft);border-left-color:var(--bz-accent)}
.flow{counter-reset:step;padding:22px 22px 8px 34px;overflow-wrap:anywhere}
article{border-left:1px solid var(--bz-accent-border);position:relative;padding:1px 0 24px 26px}
article:last-child{border-color:transparent}
article:before{counter-increment:step;content:counter(step);position:absolute;left:-13px;top:-1px;display:grid;place-items:center;width:25px;height:25px;border-radius:50%;background:var(--bz-accent-soft);color:var(--bz-accent);font-weight:600;border:1px solid var(--bz-accent-border)}
article>h4{display:flex;align-items:center;flex-wrap:wrap;gap:10px;font-size:14px;margin-bottom:7px}
p{margin-top:4px;line-height:1.65;color:var(--bz-text-secondary)}
details,.receipt{font-size:12px;border-top:1px solid var(--bz-border);padding:10px 0}
summary{cursor:pointer}
.plans{display:grid;grid-template-columns:repeat(auto-fit,minmax(min(185px,100%),1fr));gap:8px;margin:10px 0}
.plans>div{padding:12px;border:1px solid var(--bz-border);border-radius:8px;line-height:1.9}
.plans .picked{border-color:var(--bz-accent-border);background:var(--bz-accent-soft)}
.picked h4,.change b{color:var(--bz-accent)}
.back{display:none}
@media(max-width:820px){.review{grid-template-columns:1fr}.review.reading aside,.review:not(.reading) section{display:none}.back{display:block}.flow{padding:16px 12px 8px 23px}article{padding-left:20px}}
</style>

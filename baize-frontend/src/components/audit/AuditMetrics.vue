<template>
 <section class="bz-surface work p-5">
  <div class="tools justify-between">
   <h3>{{compare?'试点成效 · 相邻周期对比':'事件处置时长分布'}}</h3>
   <div class="tools">
    <select v-model="depot" class="bz-input" aria-label="场站">
     <option value="">全部场站</option><option v-for="s in data?.sites" :key="s.depot" :value="s.depot">{{s.site}}</option>
    </select>
    <select class="bz-input" v-model="days" aria-label="周期"><option v-for="n in [7,30,90]" :key="n" :value="n">近 {{n}} 天</option></select>
   </div>
  </div>
  <p class="quiet mt-2">按事件登记时间分组，统计截至 {{stamp(data?.asOf)}}。仅使用已记录的业务节点，缺失值显示为 —。</p>
  <p v-if="error" class="failure">{{error}}</p>
  <p v-else-if="loading||!data" class="blank">正在计算实际耗时…</p>
  <template v-else-if="compare">
   <div class="overflow-x-auto mt-5">
    <table class="min-w-[550px]">
     <thead><tr><th>指标</th><th>前 {{days}} 天</th><th>近 {{days}} 天</th><th>变化</th></tr></thead>
     <tbody><tr v-for="m in measures" :key="m.title">
      <td><h4>{{m.title}}</h4><small>{{m.caption}}</small></td>
      <td>{{m.before}}</td><td class="text-blue-700 font-semibold">{{m.now}}</td><td>{{m.delta}}</td>
     </tr></tbody>
    </table>
   </div>
   <div class="quiet mt-4 leading-6">
    <p>本期登记 {{now.samples}} 件，已派单 {{now.dispatched}} 件，已关单 {{now.completed}} 件。上期登记 {{before.samples}} 件，已派单 {{before.dispatched}} 件，已关单 {{before.completed}} 件。</p>
    <p>每件最多观察 {{days}} 天，本期仍有事件在办理。{{!before.samples||!now.samples?'缺少可比周期样本，暂不计算变化。':'两期的观察时长和事件构成可能不同，变化仅供参考。'}}</p>
   </div>
  </template>
  <template v-else>
   <div class="numbers divider">
    <div v-for="m in measures.slice(0,3)" :key="m.title"><small>{{m.title}}</small><strong>{{m.now}}</strong></div>
    <div><small>尚未关单</small><strong>{{now.active}} 件</strong></div>
   </div>
   <div class="tools py-4">
    <span v-for="(label,i) in stages" :key="label" class="quiet mr-2"><i :class="'key c'+i"></i>{{label}}</span>
    <span class="quiet"><i class="key pending"></i>进行中</span>
    <RouterLink v-if="auth.hasMenu('governance')" class="link ml-auto" to="/governance?tab=opt">查看 L3 过程改进 →</RouterLink>
   </div>
   <p v-if="!rows.length" class="blank">该周期没有登记事件，请切换周期或场站。</p>
   <div v-for="r in rows" :key="r.code" class="timing divider">
    <RouterLink :to="{path:'/audit',query:{instanceCode:r.code}}" class="truncate">
     <h4 class="truncate text-blue-700" :title="r.title">{{r.title}}</h4><small>{{r.site}} · {{name(r.status)}}</small>
    </RouterLink>
    <div>
     <small v-if="!r.sent&&r.status!=='OPEN'">缺少派单时间，无法拆分阶段</small>
     <small v-else-if="r.status==='CLOSED'&&!r.closed">缺少关单时间</small>
     <div v-if="r.parts.length" class="bar">
      <i v-for="part in r.parts" :key="part.title" :class="['c'+part.index,{pending:part.open}]"
       :style="{width:(part.value/longest*100)+'%'}" :title="part.title+' '+duration(part.value)"></i>
     </div>
     <div class="mt-1 flex gap-x-4 flex-wrap">
      <small v-for="part in r.parts" :key="part.title" :class="{'text-amber-700':r.parts.length>1&&part.value>r.total/2}">
       {{part.title}} {{duration(part.value)}}{{part.open?'（至今）':''}}
      </small>
     </div>
    </div>
    <b>{{duration(r.total)}}</b>
   </div>
   <div v-if="data.historical.length" class="mt-5">
    <h4>历史接单与审批节点 <small>独立时间戳，未计入派单统计</small></h4>
    <div v-for="h in data.historical" :key="h.trace" class="divider py-3">
     <RouterLink class="link" :to="{path:'/audit',query:{instanceCode:h.code}}">{{h.title}}</RouterLink>
     <div class="flex flex-wrap gap-x-5 mt-2">
      <span>接报至接单　{{duration(gap(h.alert,h.accepted))}}</span>
      <span>接单至提交　{{duration(gap(h.accepted,h.submitted))}}</span>
      <span>提交至审批　{{duration(gap(h.submitted,h.approved))}}</span>
     </div>
    </div>
   </div>
   <p v-if="rows.length" class="quiet mt-4 leading-6">统一时间刻度，按历时降序显示前 100 件。缺少模型建议时合并为登记至派单。橙色文字标出超过总历时一半的阶段，阶段历时包含处理与等待。</p>
  </template>
 </section>
</template>
<script setup lang="ts">
import {computed,ref,watch} from 'vue'
import {useAuthStore} from '@/stores/auth'
import {useRead,stamp,duration,gap,name,type Site} from './review'
interface Times{code:string;title:string;site:string;status:string;started:string;suggested?:string;sent?:string;closed?:string}
interface Historical{code:string;title:string;trace:string;alert:string;accepted?:string;submitted?:string;approved?:string}
interface Stats{active:number;present:boolean;samples:number;dispatched:number;completed:number;compared:number;checked:number;edited:number;dispatch:number|null;duration:number|null}
const props=defineProps<{revision:number;compare:boolean}>()
const auth=useAuthStore(),depot=ref(''),days=ref(30)
const {read,data,error,loading}=useRead<{items:Times[];historical:Historical[];sites:Site[];stats:Stats[];asOf:string}>('performance')
watch([depot,days,()=>props.revision],()=>read({depot:depot.value,days:days.value}),{immediate:true})
function period(present:boolean):Stats{
 return data.value?.stats.find(s=>s.present===present)||{active:0,samples:0,dispatched:0,completed:0,compared:0,checked:0,edited:0,dispatch:null,duration:null,present}
}
const now=computed(()=>period(true)),before=computed(()=>period(false))
function metric(title:string,caption:string,get:(s:Stats)=>number|null,unit:string){
 const n=get(now.value),p=get(before.value)
 const fmt=(v:number)=>unit==='s'?duration(v):unit==='%'?v.toFixed(1)+'%':v+' 件'
 const diff=n!=null&&p!=null?n-p:null
 return {title,caption,now:n==null?'—':fmt(n),before:p==null?'—':fmt(p),
  delta:diff==null?'—':diff===0?'持平':(diff>0?'+':'−')+(unit==='%'?Math.abs(diff).toFixed(1)+' 个百分点':fmt(Math.abs(diff)))}
}
const measures=computed(()=>[
 metric('登记事件','按事件编号去重',s=>s.samples,'件'),
 metric('登记至派单中位时长','仅计有派单回执的事件',s=>s.dispatch,'s'),
 metric('登记至关单中位时长','仅计有关闭回执的事件',s=>s.duration,'s'),
 metric('关单率','有关闭回执 / 登记事件',s=>s.samples?s.completed/s.samples*100:null,'%'),
 metric('派单规章引用率','含规则凭证的派单 / 已派单',s=>s.dispatched?s.checked/s.dispatched*100:null,'%'),
 metric('派单人工修改率','修改四项关键字段之一 / 可对比草稿',s=>s.compared?s.edited/s.compared*100:null,'%')
])
const stages=['登记至建议','建议至派单','派单至关单','登记至派单']
const rows=computed(()=>(data.value?.items||[]).map(r=>{
 const parts:{title:string;value:number;index:number;open:boolean}[]=[]
 const until=r.closed||(r.status==='CLOSED'?undefined:data.value?.asOf)
 function add(index:number,start?:string,end?:string,open=false){
  const value=gap(start,end)
  if(value!=null&&value>=0)parts.push({index,title:stages[index],value,open})
 }
 if(!r.sent&&r.status!=='OPEN')return {...r,parts,total:gap(r.started,until)??-1}
 if(r.suggested&&(!r.sent||Date.parse(r.suggested)<=Date.parse(r.sent))){
  add(0,r.started,r.suggested)
  add(1,r.suggested,r.sent||until,!r.sent)
 }else add(3,r.started,r.sent||until,!r.sent)
 if(r.sent)add(2,r.sent,until,!r.closed)
 return {...r,parts,total:gap(r.started,until)??-1}
}))
const longest=computed(()=>Math.max(1,...rows.value.map(r=>r.total)))
</script>
<style scoped>
.numbers{display:grid;grid-template-columns:repeat(4,1fr);gap:12px;padding:24px 0}
.numbers strong{display:block;font-size:22px;font-weight:600;margin-top:6px}
.timing{display:grid;grid-template-columns:minmax(160px,26%) 1fr 86px;gap:16px;align-items:center;padding:16px 0}
.timing b{text-align:right;font-weight:500}
.bar{display:flex;border-radius:6px;height:16px;overflow:hidden;background:var(--bz-bg-subtle)}
.key{display:inline-block;width:10px;height:10px;border-radius:2px;margin-right:5px}
.c0{background:var(--bz-accent)}.c1{background:#93c5fd}.c2{background:#f59e0b}.c3{background:var(--bz-text-muted)}
.pending{background-image:repeating-linear-gradient(120deg,transparent 0 3px,#ffffff80 3px 5px)}
.key.pending{background-color:var(--bz-text-muted)}
@media(max-width:860px){.timing{grid-template-columns:1fr auto}.timing>div{grid-area:2/1/3/3}.numbers{grid-template-columns:1fr 1fr}}
</style>

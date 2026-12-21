<template>
 <section class="bz-surface work">
  <form class="tools p-4 divider" @submit.prevent="load()">
   <input v-model.trim="filter.q" aria-label="查找记录" class="bz-input min-w-0 flex-1" placeholder="姓名、工号、追踪号或操作内容">
   <select v-model="filter.dept" class="bz-input" aria-label="所属部门" @change="load()">
    <option value="">全部部门及下级</option>
    <option v-for="d in tree" :key="d.code" :value="d.code">{{d.label}}</option>
   </select>
   <select v-model="filter.role" class="bz-input" aria-label="操作角色" @change="load()">
    <option value="">全部角色</option><option v-for="r in data?.roles" :key="r" :value="r">{{name(r)}}</option>
   </select>
   <button class="bz-btn-primary">查询</button><button class="bz-btn-secondary" type="button" @click="reset">重置</button>
  </form>
  <p v-if="error" class="failure">{{error}}</p>
  <div v-else-if="data">
   <div class="summary divider">
    <div>
     <h4>访问与操作 <small>当前筛选范围</small></h4>
     <div class="flex gap-6 mt-3">
      <button v-for="m in metrics" :key="m.key" class="text-left" @click="category(m.value)">
       <small>{{m.label}}</small><strong class="block text-xl mt-1" :class="m.value&&data.counts[m.key]?'text-red-700':''">{{data.counts[m.key]}}</strong>
      </button>
     </div>
     <p class="quiet mt-2">其中锁定拒绝 {{data.counts.locked}} 次</p>
    </div>
    <div>
     <h4>越权原因 <small>点击查看记录</small></h4>
     <button v-for="r in data.reasons" :key="r.code" class="reason" @click="category('blocked',r.code)">
      <span>{{name(r.code)}}</span><i><em :style="{width:r.hits/data.counts.blocked*100+'%'}"></em></i><b>{{r.hits}}</b>
     </button>
     <p v-if="!data.reasons.length" class="quiet mt-3">暂无越权拦截</p>
    </div>
    <div>
     <h4>越权次数前五 <small>按工号统计</small></h4>
     <button v-for="u in data.ranking" :key="u.code" class="flex items-center justify-between w-full mt-2 text-xs hover:text-blue-700"
      @click="filter.operator=u.code;category('blocked')"><span>{{u.name}}</span><b>{{u.hits}} 次</b></button>
     <p v-if="!data.ranking.length" class="quiet mt-3">暂无记录</p>
    </div>
   </div>
   <div class="tools py-3 px-4">
    <button v-for="(v,k) in categories" :key="k" :class="filter.category===k?'mark':'quiet'" @click="category(String(k))">{{v}}</button>
    <button v-if="filter.operator" class="link" @click="filter.operator='';load()">{{data.ranking.find(u=>u.code===filter.operator)?.name||data.items.find(r=>r.operatorCode===filter.operator)?.operatorName||'已选人员'}} ×</button>
    <button v-if="filter.reason" class="link" @click="filter.reason='';load()">{{name(filter.reason)}} ×</button>
   </div>
   <p v-if="loading" class="blank">正在查询记录…</p>
   <div v-else class="overflow-x-auto">
    <table class="min-w-[730px]">
     <thead><tr><th class="w-36">时间 / 凭证</th><th class="w-44">操作人 / 部门</th><th class="w-32">结果 / 类型</th><th>操作摘要与依据</th></tr></thead>
     <tbody>
      <tr v-for="l in data.items" :key="l.id">
       <td>{{stamp(l.createdAt)}}<br><BusinessLink :info="{kind:'审计记录',title:'操作凭证',description:[stamp(l.createdAt),l.operatorName,name(l.eventType),l.decisionResult==='ALLOWED'?'通过':'拒绝'].join(' · '),code:l.traceId}"/></td>
       <td><button class="link" @click="filter.operator=l.operatorCode;load()">{{l.operatorName}}</button>
        <div>{{l.department||'—'}}</div><small>{{roles(l)}}</small></td>
       <td><b :class="l.decisionResult==='ALLOWED'?'text-emerald-700':'text-red-700'">{{l.decisionResult==='ALLOWED'?'通过':'拒绝'}}</b>
        <div>{{name(l.eventType)}}</div><BusinessLink v-if="l.denyCode" :info="lookup(l.denyCode)"/></td>
       <td><BusinessText :text="l.detailMessage" :names="rowNames(l)"/>
        <div><BusinessLink v-if="l.targetResource" :info="{title:l.resourceName||'操作对象',kind:name(l.eventType),description:l.resourceName?'本次操作关联的业务记录。':'本次操作涉及的功能或数据。',code:l.code||l.targetResource}"/>
         <RouterLink v-if="l.code" class="link ml-3" :to="{path:'/audit',query:{instanceCode:l.code}}">复盘</RouterLink>
        </div>
        <small v-if="l.citedRuleCodes!=='[]'">规章 <BusinessLink v-for="id in JSON.parse(l.citedRuleCodes)" :key="id" class="mr-2" :info="lookup(l.ruleKeys?.[id]||id,data.names)"/></small>
       </td>
      </tr>
     </tbody>
    </table>
   </div>
   <p v-if="!data.items.length" class="blank">未查到匹配记录，可切换至全部账本或重置筛选。</p>
   <div class="pager">
    <button :disabled="data.page<=1" @click="load(data.page-1)">上一页</button>
    <span>{{data.page}} / {{Math.ceil(data.total/data.size)||1}} 页 · {{data.total}} 条</span>
    <button :disabled="data.page*data.size>=data.total" @click="load(data.page+1)">下一页</button>
   </div>
  </div>
  <p v-else-if="loading" class="blank">正在读取账本…</p>
 </section>
</template>
<script setup lang="ts">
import {computed,reactive,watch} from 'vue'
import {useRead,stamp,name,type Page} from './review'
import BusinessLink from '@/components/BusinessLink.vue'
import BusinessText from '@/components/BusinessText.vue'
import {lookup,type Names} from '../business'
function rowNames(l:RecordRow){
 const names:Names={...data.value?.names}
 if(l.operatorName)names[l.operatorCode]={kind:'操作人',title:l.operatorName,code:l.operatorCode,description:roles(l)}
 if(l.code && l.resourceName)names[l.code]={kind:'关联记录',title:l.resourceName,code:l.code,description:name(l.eventType)}
 return names
}
interface RecordRow{
 resourceName?:string;ruleKeys?:Record<string,string>
 id:number;createdAt:string;traceId:string;operatorCode:string;operatorName:string;department:string;operatorRole:string
 roles:string;decisionResult:string;eventType:string;denyCode:string;detailMessage:string;targetResource:string;code?:string;citedRuleCodes:string
}
interface Count{code:string;name:string;hits:number}
interface Ledger extends Page<RecordRow>{
 names?:Names
 counts:Record<string,number>;roles:string[];departments:{code:string;name:string;parent?:string}[];ranking:Count[];reasons:Count[]
}
const props=defineProps<{revision:number}>()
const categories={'':'全部账本',blocked:'越权拦截',login:'登录异常',iam:'权限变更',action:'业务操作'}
const metrics=[{key:'total',label:'账本记录',value:''},{key:'blocked',label:'越权拦截',value:'blocked'},{key:'login',label:'登录异常',value:'login'}]
const initial={q:'',dept:'',role:'',category:'',operator:'',reason:''}
const filter=reactive({...initial})
const {read,data,error,loading}=useRead<Ledger>('ledger')
function roles(l:RecordRow){return (JSON.parse(l.roles)||[]).map(name).join('、')||name(l.operatorRole)}
const tree=computed(()=>{
 const items=data.value?.departments||[]
 const rows:{code:string;label:string}[]=[]
 const seen=new Set<string>()
 function add(parent?:string,level=0){
  for(const d of items){
   if(seen.has(d.code)||(parent?d.parent!==parent:items.some(p=>p.code===d.parent)))continue
   seen.add(d.code)
   rows.push({code:d.code,label:'　'.repeat(level)+d.name})
   add(d.code,level+1)
  }
 }
 add()
 return rows
})
function load(page=1){void read({...filter,page})}
function category(value:string,reason=''){filter.category=value;filter.reason=reason;load()}
function reset(){Object.assign(filter,initial);load()}
watch(()=>props.revision,()=>load(data.value?.page),{immediate:true})
</script>
<style scoped>
.summary{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:16px;padding:18px}
.summary>div+div{border-left:1px solid var(--bz-border);padding-left:18px}
.summary h4 small{margin-left:6px}
.reason{display:grid;grid-template-columns:auto 1fr 30px;width:100%;text-align:left;align-items:center;gap:10px;margin-top:9px;font-size:12px}
.reason i,.reason em{display:block;height:6px;background:var(--bz-bg-subtle);border-radius:6px}
.reason em{background:var(--bz-accent)}
.reason b{text-align:right}
@media(max-width:1024px){.summary{grid-template-columns:1fr}.summary>div+div{border:0;padding:0}}
</style>

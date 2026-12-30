<template>
  <article class="bz-card bg-white overflow-hidden">
    <div v-if="receipt" role="status" class="px-4 py-3 space-y-1 bg-emerald-50 text-emerald-900">
      <p class="font-semibold"><BusinessText :text="receipt.detail" :names="directory"/></p>
      <p class="text-xs tabular break-all"><BusinessLink :info="{title:form?.actionName||'办理回执',kind:'业务单据',code:receipt.receiptNo,description:entry?.graph.center.title||'本次业务提交后生成的回执。'}"/> ·
        <BusinessLink :info="{title:'办理凭证',kind:'审计记录',code:receipt.traceId,description:'用于核对本次提交的办理过程和结果。'}"/></p>
    </div>
    <div v-else-if="form" class="flex items-center justify-between gap-3 px-4 py-3">
      <strong class="text-sm">{{form.actionName}}</strong>
      <button class="bz-btn-secondary h-8 px-3" :disabled="disabled" @click="dialog?.showModal()">
        {{disabled?'仅供回顾':'填写表单'}}
      </button>
      <dialog ref="dialog" aria-labelledby="form-title" @cancel="busy && $event.preventDefault()">
        <form @submit.prevent="confirmAction">
          <header class="flex items-center justify-between gap-3 p-5 border-b">
            <div>
              <h3 id="form-title" class="font-semibold">{{form.actionName}}</h3>
              <p class="text-xs mt-1 text-slate-500">申请人 · {{auth.currentUser?.displayName}}</p>
            </div>
            <button type="button" aria-label="收起表单" class="bz-btn-ghost px-3 h-8" :disabled="busy" @click="dialog?.close()">×</button>
          </header>
          <fieldset class="grid grid-cols-2 gap-4 p-5" :disabled="busy||disabled">
            <label v-for="field in form.fields" :key="field.name"
              :class="{'col-span-2':!form.dateRange || !['startDate','endDate','period','leaveType'].includes(field.name)}">
              {{field.label}} <span v-if="field.required" class="text-red-600">*</span>
              <select v-if="field.type==='enum'" v-model="values[field.name]" :required="field.required">
                <option value="">请选择</option>
                <option v-for="o in field.options" :key="o.value" :value="o.value">{{o.label}}</option>
              </select>
              <textarea v-else-if="field.type==='textarea'" v-model="values[field.name]" rows="3" maxlength="2000" :required="field.required"/>
              <input v-else v-model="values[field.name]" :type="field.type" :required="field.required" maxlength="2000"
                :min="form.dateRange && field.name==='endDate'?values.startDate:undefined" step="any">
            </label>
          </fieldset>
          <p v-if="error" class="mx-5 mb-4 text-red-700 text-sm" role="alert"><BusinessText :text="error" :names="directory"/></p>
          <footer class="flex justify-end gap-2 border-t px-5 py-4">
            <button type="button" class="bz-btn-secondary h-9 px-4" :disabled="busy" @click="dialog?.close()">稍后填写</button>
            <button class="bz-btn-primary h-9 px-4" :disabled="disabled||busy">{{busy?'提交中…':'确认提交'}}</button>
          </footer>
        </form>
      </dialog>
    </div>
    <form v-else @submit.prevent="confirmAction">
      <div v-if="entry?.plans.length" class="p-3 space-y-2 border-b">
        <div class="text-xs text-slate-500">方案比选 · 配置估算</div>
        <button v-for="plan in entry.plans" :key="plan.planId" type="button"
          class="plan" :class="{chosen:data.planId===plan.planId}" :disabled="disabled||busy||unavailable(plan.planId)"
          @click="data.planId=plan.planId; emit('resource',plan.planId==='PLAN_A'?data.resource:'')">
          <strong>{{plan.title}}</strong>
          <span v-if="plan.planId===draft?.planId" class="text-blue-700 text-xs ml-2">模型建议</span>
          <span v-if="unavailable(plan.planId)" class="block text-xs mt-1 text-amber-800">{{ unavailableReason }}</span>
          <div class="flex flex-wrap gap-x-3 gap-y-1 mt-1">
            <span v-for="metric in plan.metrics" :key="metric.label" class="text-xs text-slate-500">
              {{metric.label}} <b class="text-slate-800 tabular">{{metric.value}}{{metric.unit}}</b>
            </span>
          </div>
        </button>
      </div>
      <fieldset class="p-4 space-y-3" :disabled="busy||disabled">
        <div class="font-semibold">{{repair?'维修进度':'工单派发'}}</div>
        <template v-if="repair">
          <label>处置记录<textarea v-model="data.repairProgress" required maxlength="2000" rows="2"/></label>
          <label class="inline"><input type="checkbox" v-model="data.close"> 完成维修并关闭工单</label>
          <template v-if="data.close">
            <label>恢复时间<input v-model="data.estimatedRecoveryTime" type="datetime-local" required></label>
            <template v-if="entry?.graph.center.industryDomain==='TRANSIT'">
              <label>实测电压（V）<input type="number" min="0" step="any" v-model="data.busVoltageV" required></label>
              <label>绝缘阻值（MΩ）<input type="number" min="0" step="any" v-model="data.insulationMohm" required></label>
            </template>
            <label class="inline" v-if="entry?.graph.center.authorizedActions.includes('ACTION_EXP_SAVE')">
              <input type="checkbox" v-model="data.saveAsExperience"> 保存为署名经验
            </label>
          </template>
        </template>
        <template v-else>
          <label v-if="data.planId==='PLAN_A'">备用车
            <select v-model="data.resource" required @change="emit('resource',data.resource)">
              <option value="">请选择待命车辆</option>
              <option v-for="n in resources" :key="n.id" :value="n.id">{{n.subtitle}}</option>
            </select>
          </label>
          <label>指派维修员<select v-model="data.assigneeCode" required>
            <option value="">选择同站维修员</option>
            <option v-for="u in entry?.assignees" :key="u.userCode" :value="u.userCode">{{u.displayName}}</option>
          </select></label>
          <label>优先级<select v-model="data.priority" required><option value="">选择优先级</option><option value="HIGH">高优</option><option value="URGENT">特急</option></select></label>
          <label>预计恢复时间（选填）<input type="datetime-local" v-model="data.estimatedRecoveryTime"></label>
          <p class="text-xs text-slate-500">{{data.estimatedRecoveryTime?'已填写，派单后无需交接补录。':'留空会提醒维修员补录恢复时间，与维修工单合并为一件待办。'}}</p>
          <label class="inline"><input type="checkbox" v-model="data.notifySafety"> 抄送安全科（仅记录）</label>
        </template>
        <p v-if="error" class="text-red-700 text-xs" role="alert"><BusinessText :text="error" :names="directory"/></p>
        <div class="flex justify-end">
          <button class="bz-btn-primary px-3 h-8" :disabled="disabled||busy||(!repair&&(!data.planId||unavailable(data.planId)))">
            {{disabled?'仅供回顾':busy?'提交中':repair?'确认回填':'确认派单'}}
          </button>
        </div>
      </fieldset>
    </form>
  </article>
</template>
<script setup lang="ts">
import {useAuthStore} from '@/stores/auth'
import type { BusinessForm, Draft } from '@/api/workspaceDecision'
import {computed,onMounted,reactive,ref,watch} from 'vue'
import {useWorkspace,type Entry} from '@/stores/workspace'
import http,{extractErrorMessage} from '@/api/http'
import BusinessLink from '@/components/BusinessLink.vue'
import BusinessText from '@/components/BusinessText.vue'
import {entryNames,fragments} from '../business'
const directory=computed(()=>entryNames(props.entry))
export interface Receipt {instanceCode:string;detail:string;traceId:string;receiptNo:string}
const props=defineProps<{entry?:Entry;scopeId?:string;form?:BusinessForm;requestId:string;decisionTrace?:string;action:string;disabled:boolean;receipt?:Receipt;draft?:Draft}>()
const emit=defineEmits<{success:[Receipt];resource:[string];submitting:[boolean];dirty:[]}>()
const auth=useAuthStore()
const dialog=ref<HTMLDialogElement>()
const values=reactive<Record<string,string>>(Object.fromEntries((props.form?.fields||[]).map(f=>[f.name,props.draft?.[f.name]||''])))
onMounted(()=>{if(!props.disabled && !props.receipt)dialog.value?.showModal()})
const repair=props.action==='ACTION_REPAIR_FEEDBACK'
const ws=useWorkspace()
const assets=computed(()=>props.entry?.graph.nodes.filter(n=>n.category==='asset')||[])
const resources=computed(()=>assets.value.filter(n=>n.status==='STANDBY'))
const unavailableReason=computed(()=>{
  const reasons=assets.value.map(n=>{
    if(n.status==='RESERVED') return n.label+' 已被占用'
    if(n.status==='INELIGIBLE') return fragments(n.subtitle,directory.value).map(part=>typeof part==='string'?part:part.title).join('')
    return ''
  }).filter(Boolean)
  return reasons.length ? reasons.join('；') : '本站暂无待命车辆，请选其他方案'
})
const unavailable=(plan:string)=>plan==='PLAN_A'&&!resources.value.length
const data=reactive({
  planId:props.draft?.planId||'',assigneeCode:props.draft?.assigneeCode||'',
  priority:props.draft?.priority||'',resource:props.draft?.resource||'',estimatedRecoveryTime:'',notifySafety:false,
  close:false,saveAsExperience:false,repairProgress:props.draft?.repairProgress||'',busVoltageV:'',insulationMohm:''
})
const error=ref(''),busy=ref(false)
watch([data,values],()=>{error.value='';emit('dirty')})
async function confirmAction(){
  if (busy.value||props.disabled||props.receipt)return
  if(!repair&&!props.form&&(!data.planId||unavailable(data.planId))){
    error.value='请选择可用的派单方案'
    return
  }
  busy.value=true;error.value='';emit('submitting',true)
  const fields=repair?['close','saveAsExperience','repairProgress','estimatedRecoveryTime','busVoltageV','insulationMohm']:
    ['assigneeCode','priority','planId','resource','estimatedRecoveryTime','notifySafety']
  const formData:Record<string,string>=props.form?values:Object.fromEntries(Object.entries(data).filter(([k])=>fields.includes(k)).map(([k,v])=>[k,String(v)]))
  if(props.action==='ACTION_DISPATCH_WORKORDER'&&!props.decisionTrace&&props.entry?.ruleFingerprint)
    formData.ruleFingerprint=props.entry.ruleFingerprint
  try{
    const {data:response}=await http.post('/actions/verify-execute',{actionCode:props.action,
      scopeId:props.scopeId||ws.selected,instanceCode:props.entry?.graph.center.instanceCode,requestId:props.requestId,decisionTrace:props.decisionTrace,formData},{timeout:70000})
    if(!response.success || !response.data?.receiptNo)throw new Error('未取得有效回执，请核实办理结果')
    dialog.value?.close()
    emit('success',response.data)
  }catch(e){error.value=extractErrorMessage(e,'结果待核实，请重试查询')}
  finally{busy.value=false;emit('submitting',false)}
}
</script>
<style scoped>
dialog{margin:auto;width:min(480px,calc(100vw - 28px));max-height:90dvh;padding:0;border:none;border-radius:16px;color:var(--bz-text-primary);box-shadow:0 18px 60px #0f172a30}
dialog::backdrop{background:rgb(15 23 42/.36)}
dialog label{min-width:0}
dialog :is(input,textarea,select):focus{outline:2px solid var(--bz-accent);outline-offset:1px}
.plan{display:block;width:100%;border:1px solid var(--bz-border);padding:10px;border-radius:8px;text-align:left}
.plan.chosen{background:var(--bz-accent-soft);border-color:#93b4f4;color:var(--bz-accent)}
label{display:block;font-size:12px;color:var(--bz-text-secondary)}
label.inline{display:flex;gap:6px;align-items:center}
select,textarea,input:not([type=checkbox]){display:block;margin-top:5px;width:100%;min-width:0;border:1px solid var(--bz-border-strong);background:white;border-radius:8px;padding:7px 9px;color:var(--bz-text-primary);font-size:13px}
fieldset{min-width:0}
.plan:disabled{cursor:default;background:var(--bz-bg)}
</style>

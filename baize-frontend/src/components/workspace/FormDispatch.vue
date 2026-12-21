<template>
  <section class="bz-card p-4 space-y-3">
    <p v-if="sent" class="text-emerald-700" role="status">已下发「{{title}}」，每人收到一份填报待办。</p>
    <template v-else>
      <h3 class="font-semibold">下发表单</h3>
      <form v-if="!question" class="flex items-center gap-2" @submit.prevent="preview(instruction)">
        <input v-model="instruction" aria-label="下发要求" maxlength="2000" :disabled="busy||loading" @input="invalidate"
          class="border rounded-lg p-2 min-w-0 flex-1" placeholder="例如，把员工基础信息采集表发给公交运营一公司">
        <button class="bz-btn-secondary h-8 px-3" :disabled="busy||loading||!instruction.trim()">匹配</button>
      </form>
      <fieldset v-if="draft" class="grid sm:grid-cols-2 gap-3" :disabled="disabled || loading || busy">
        <label>已发布表单
          <select v-model="actionCode" @change="preview('')">
            <option value="">请选择表单</option>
            <option v-for="f in draft.forms" :key="f.code" :value="f.code">{{f.name}}</option>
          </select>
        </label>
        <label>接收组织（含下级）
          <select v-model="orgCode" @change="preview('')">
            <option value="">请选择组织</option>
            <option v-for="org in draft.orgs" :key="org.code" :value="org.code">{{org.name}}</option>
          </select>
        </label>
      </fieldset>
      <p v-if="loading" class="text-slate-500 text-xs" role="status">正在匹配表单和接收人…</p>
      <p v-else-if="error" class="text-red-700 text-xs" role="alert">{{error}}
        <button v-if="!disabled" class="underline" @click="preview(draft?'':question)">重新预览</button>
      </p>
      <p v-else-if="draft?.hint" class="text-amber-800 text-xs">{{draft.hint}}</p>
      <template v-if="draft?.fingerprint && draft.people && !loading">
        <p class="text-xs text-slate-600">填报内容 · {{draft.fields?.map(f=>f.label).join('、')}}</p>
        <details class="bg-slate-50 px-3 py-2 rounded-lg text-xs" :open="draft.people.length<=6">
          <summary class="cursor-pointer font-medium">接收名单（{{draft.people.length}} 人）</summary>
          <ul class="max-h-40 overflow-auto">
            <li v-for="person in draft.people" :key="person.code" class="mt-2">
              <BusinessLink :info="{title:person.name,kind:'填报人',code:person.code,description:person.site}"/> · {{person.site}}
            </li>
          </ul>
        </details>
        <div class="flex flex-wrap items-center gap-2">
          <span class="text-xs text-slate-500">仅含授权范围内可接收待办的在职同事，不含本人。</span>
          <button class="bz-btn-primary ml-auto h-8 px-3" :disabled="disabled || busy" @click="confirm">
            {{disabled?'草稿已失效':busy?'下发中…':'确认下发给 '+draft.people.length+' 人'}}
          </button>
        </div>
      </template>
    </template>
  </section>
</template>
<script setup lang="ts">
import BusinessLink from '@/components/BusinessLink.vue'
import {computed,onMounted,ref} from 'vue'
import http,{type ApiResponse,extractErrorMessage} from '@/api/http'
import {useModels} from '@/stores/models'
interface Option {name:string;code:string}
interface Preview {
  forms:Option[];orgs:Option[];actionCode:string;orgCode:string;hint:string
  fields?:{label:string}[];people?:(Option & {site:string})[];fingerprint?:string
}
const props=defineProps<{scopeId:string;question:string;disabled:boolean}>()
const emit=defineEmits<{submitting:[boolean];sent:[{text:string;batchId:string}]}>()
const models=useModels()
const instruction=ref('')
const draft=ref<Preview>(),actionCode=ref(''),orgCode=ref(''),error=ref('')
const busy=ref(false),loading=ref(false),sent=ref(false)
const title=computed(()=>draft.value?.forms.find(f=>f.code===actionCode.value)?.name)
let requestId=''
function invalidate(){
  if(draft.value)draft.value.fingerprint=undefined
}
async function preview(question:string){
  loading.value=true
  error.value=''
  invalidate()
  try{
    const {data}=await http.post<ApiResponse<Preview>>('/events/forms/preview',{
      scopeId:props.scopeId,question,actionCode:question?'':actionCode.value,orgCode:question?'':orgCode.value,...models.params
    },{timeout:70000})
    draft.value=data.data
    actionCode.value=data.data.actionCode
    orgCode.value=data.data.orgCode
    requestId=Array.from(crypto.getRandomValues(new Uint8Array(16)),n=>n.toString(16).padStart(2,'0')).join('')
  }catch(e){error.value=extractErrorMessage(e)}
  finally{loading.value=false}
}
onMounted(()=>preview(props.question))
async function confirm(){
  if(!draft.value?.fingerprint||busy.value||props.disabled||sent.value)return
  busy.value=true;error.value='';emit('submitting',true)
  try{
    const {data}=await http.post<ApiResponse<{batchId:string}>>('/events/forms/send',{scopeId:props.scopeId,actionCode:actionCode.value,
      orgCode:orgCode.value,fingerprint:draft.value.fingerprint,requestId})
    sent.value=true
    emit('sent',{text:'已下发「'+title.value+'」，每人收到一份填报待办。可以继续问“他们填完了吗？”',batchId:data.data.batchId})
  }catch(e){error.value=extractErrorMessage(e)}
  finally{busy.value=false;emit('submitting',false)}
}
</script>
<style scoped>
label{font-size:12px;color:var(--bz-text-secondary);min-width:0}
select{display:block;width:100%;border:1px solid var(--bz-border-strong);border-radius:8px;margin-top:5px;padding:8px;background:white;color:var(--bz-text-primary);font-size:13px}
</style>

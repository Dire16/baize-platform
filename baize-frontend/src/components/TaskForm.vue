<template>
  <p v-if="!form && !error" role="status">正在打开表单…</p>
  <form v-if="form" @submit.prevent="submit">
    <fieldset :disabled="!!busy" class="space-y-4">
      <div v-if="form.automatic?.targetCode || form.automatic?.surveyWeek" class="text-xs text-slate-500 flex flex-wrap gap-x-4 gap-y-1">
        <BusinessLink v-if="form.automatic.targetCode" :info="{title:'问卷信息',kind:'填报任务',description:'本次下发的问卷，用于核对填报记录。',code:form.automatic.targetCode}"/>
        <span v-if="form.automatic.surveyWeek">周次 {{form.automatic.surveyWeek}}</span>
      </div>
      <details v-if="form.writable && (form.fields.length>1 || !['text','textarea'].includes(form.fields[0]?.type))" class="bg-blue-50 p-3 rounded-lg space-y-2">
        <summary class="cursor-pointer text-sm text-blue-800">用一句话预填（可选）</summary>
        <label>描述要填写的内容
          <textarea v-model="text" rows="2" maxlength="4000" placeholder="直接描述要填的信息，也可以在下方逐项填写。"/>
        </label>
        <div class="flex items-center gap-2 justify-between">
          <small class="text-slate-600">将这段话交给当前模型，只补空白项。</small>
          <button class="bz-btn-secondary h-8 px-3 text-xs" :disabled="!text.trim()" type="button" @click="prefill">
            {{busy==='prefill'?'识别中…':'智能预填'}}
          </button>
        </div>
        <p v-if="hint" role="status" class="text-xs text-blue-800">{{hint}}</p>
      </details>
      <div class="grid sm:grid-cols-2 gap-4">
        <label v-for="field in form.fields" :key="field.name" :class="{'sm:col-span-2':field.type==='textarea' || form.fields.length===1}">
          {{field.label}}<span v-if="field.required && form.writable" class="text-red-700"> *</span>
          <strong v-if="!form.writable" class="block mt-1 whitespace-pre-wrap">
            {{field.options.find(o=>o.value===values[field.name])?.label || values[field.name] || '—'}}
          </strong>
          <select v-else-if="field.type==='enum'" v-model="values[field.name]" :required="field.required">
            <option value="">请选择</option>
            <option v-for="o in field.options" :key="o.value" :value="o.value">{{o.label}}</option>
          </select>
          <textarea v-else-if="field.type==='textarea'" v-model="values[field.name]" :required="field.required" rows="3" maxlength="2000"/>
          <input v-else v-model="values[field.name]" :type="field.type" :required="field.required" maxlength="2000" step="any">
        </label>
      </div>
      <div v-if="form.writable" class="flex gap-3 items-center justify-between">
        <small class="text-slate-500">核对后提交，发起人可查看本次填报。</small>
        <button class="bz-btn-primary h-9 px-4">{{busy==='submit'?'提交中…':'确认提交'}}</button>
      </div>
      <p v-else-if="!completed" class="text-slate-500">等待收件人填报</p>
    </fieldset>
  </form>
  <p v-if="error" class="text-red-700 text-sm" role="alert">{{error}}</p>
</template>
<script setup lang="ts">
import BusinessLink from '@/components/BusinessLink.vue'
import {onMounted,ref} from 'vue'
import type {BusinessForm} from '@/api/workspaceDecision'
import http,{extractErrorMessage,type ApiResponse} from '@/api/http'
import {useModels} from '@/stores/models'

interface Detail {fields:BusinessForm['fields'];writable:boolean;values:Record<string,string|number>;automatic?:Record<string,string>}
const props=defineProps<{code:string;completed:boolean}>()
const emit=defineEmits<{busy:[boolean];success:[]}>()
const models=useModels()
const url='/events/forms/'+props.code
const form=ref<Detail>(),values=ref<Record<string,string>>({})
const text=ref(''),busy=ref(''),error=ref(''),hint=ref('')
onMounted(async()=>{
  try{
    const {data}=await http.get<ApiResponse<Detail>>(url)
    form.value=data.data
    values.value=Object.fromEntries(data.data.fields.map(f=>[f.name,String(data.data.values[f.name]??'')]))
  }catch(e){error.value=extractErrorMessage(e)}
})
async function prefill(){
  if(busy.value||!form.value?.writable)return
  busy.value='prefill';error.value=hint.value=''
  try{
    const {data}=await http.post<ApiResponse<Record<string,string>>>(url+'/prefill',{text:text.value,...models.params},{timeout:70000})
    let count=0
    for(const f of form.value.fields){
      const raw=data.data[f.name]
      if(String(values.value[f.name]??'').trim()||!raw)continue
      values.value[f.name]=raw
      count++
    }
    hint.value=count?'已补充 '+count+' 项，请核对。':'没有可补充的空白项，请手动核对。'
  }catch(e){error.value=extractErrorMessage(e)}
  finally{busy.value=''}
}
async function submit(){
  if(busy.value||!form.value?.writable)return
  busy.value='submit';error.value='';emit('busy',true)
  try{
    await http.post(url+'/submit',values.value)
    form.value.writable=false
    emit('success')
  }catch(e){error.value=extractErrorMessage(e)}
  finally{busy.value='';emit('busy',false)}
}
</script>
<style scoped>
label{display:block;color:var(--bz-text-secondary);font-size:13px;min-width:0}
input,select,textarea{width:100%;min-width:0;display:block;margin-top:5px;border-radius:8px;background:white;border:1px solid var(--bz-border-strong);color:var(--bz-text-primary);padding:8px}
:is(input,select,textarea):focus-visible{outline:2px solid var(--bz-accent)}
</style>

<template>
  <form class="bz-card p-4 space-y-3 max-w-lg" @submit.prevent="send">
    <h3 class="font-semibold">协同消息 · 待确认</h3>
    <label>收件人
      <select v-model="draft.code" required :disabled="busy || loading">
        <option value="">{{loading?'正在加载…':people.length?'选择同事':'当前范围暂无可接收待办的同事'}}</option>
        <option v-for="p in people" :key="p.code" :value="p.code">{{p.name}} · {{p.site}} · {{p.role}}</option>
      </select>
    </label>
    <BusinessLink v-if="selected" label="核对收件人" :info="{title:selected.name,code:selected.code,kind:'协同消息收件人',description:selected.site+' · '+selected.role}"/>
    <p v-if="!loading && draft.recipient && !draft.code" class="text-xs text-amber-700">
      未能唯一匹配「{{draft.recipient}}」，请手动选择收件人。
    </p>
    <label>消息正文
      <textarea v-model="draft.content" required rows="3" maxlength="2000" placeholder="请输入要发送的内容" :disabled="busy"/>
    </label>
    <p class="text-xs text-slate-500">仅发送以上文字。可在事件与工单中心的「我发出的」查看回执。</p>
    <p v-if="error" role="alert" class="text-red-700">{{error}}
      <button v-if="!people.length" type="button" class="underline" @click="load">重试</button>
    </p>
    <div class="flex gap-2 justify-end">
      <button type="button" class="bz-btn-secondary px-4 h-9" :disabled="busy" @click="emit('done','已取消，未发送协同消息。')">取消</button>
      <button class="bz-btn-primary px-4 h-9" :disabled="disabled || busy || loading || !selected || !draft.content.trim() || draft.content.length>2000">
        {{busy?'发送中…':'确认发送'}}
      </button>
    </div>
  </form>
</template>

<script setup lang="ts">
import BusinessLink from '@/components/BusinessLink.vue'
import {computed,onMounted,ref,watch} from 'vue'
import http,{extractErrorMessage} from '@/api/http'

export interface TaskDraft {recipient:string;code:string;content:string;requestId?:string;initialized?:boolean}
const props=defineProps<{draft:TaskDraft;disabled:boolean}>()
const emit=defineEmits<{done:[string];submitting:[boolean]}>()
const people=ref<{code:string;name:string;role:string;site:string}[]>([])
const selected=computed(()=>people.value.find(p=>p.code===props.draft.code))
const error=ref(''),busy=ref(false),loading=ref(false)
watch(()=>[props.draft.content,props.draft.code],()=>{props.draft.requestId=undefined})
async function load(){
  loading.value=true
  error.value=''
  try{
    const {data}=await http.get('/events/messages/recipients')
    people.value=data.data
    const draft=props.draft
    if(!draft.initialized){
      const matches=people.value.filter(p=>p.code===draft.recipient || p.name===draft.recipient)
      draft.code=matches.length===1?matches[0].code:''
      draft.initialized=true
    }else if(!selected.value)draft.code=''
  }catch(e){error.value=extractErrorMessage(e)}
  finally{loading.value=false}
}
onMounted(load)
async function send(){
  const person=selected.value, draft=props.draft, content=draft.content.trim()
  if(props.disabled||busy.value||loading.value||!person||!content||content.length>2000)return
  busy.value=true
  emit('submitting',true)
  try{
    draft.requestId ||= Array.from(crypto.getRandomValues(new Uint8Array(16)),n=>n.toString(16).padStart(2,'0')).join('')
    await http.post('/events/messages',{recipientCode:person.code,content,requestId:draft.requestId})
    emit('done','已发送给 '+person.name+'（'+person.site+'）\n'+content)
  }catch(e){error.value=extractErrorMessage(e)}
  finally{busy.value=false;emit('submitting',false)}
}
</script>

<style scoped>
label{display:block;color:var(--bz-text-secondary);font-size:13px}
select,textarea{display:block;width:100%;background:white;color:var(--bz-text-primary);border:1px solid var(--bz-border-strong);border-radius:8px;padding:9px;margin-top:5px}
</style>

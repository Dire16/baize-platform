<template>
  <button class="bz-btn-secondary h-8 px-3 text-xs shrink-0" @click="open()">发协同消息</button>
  <dialog ref="dialog" aria-labelledby="send-title" @cancel="busy && $event.preventDefault()">
    <form @submit.prevent="send" class="p-5 space-y-4">
      <h2 id="send-title" class="font-semibold text-base">发协同消息</h2>
      <label>收件人
        <select v-model="recipient" required :disabled="busy || loading">
          <option value="">{{loading?'正在加载…':people.length?'选择同事':'当前范围暂无可接收待办的同事'}}</option>
          <option v-for="p in people" :key="p.code" :value="p.code">{{p.name}} · {{p.site}} · {{p.role}} ({{p.code}})</option>
        </select>
      </label>
      <label>待办内容
        <textarea v-model="content" required rows="5" maxlength="2000" placeholder="请说明需要同事处理的事项和期望的反馈" :disabled="busy"/>
      </label>
      <p class="text-xs text-slate-500">仅发送以上文字。对方在事件与工单中心接收，你可以在「我发出的」查看进度和回执。</p>
      <p v-if="error" role="alert" class="text-red-700">{{error}}</p>
      <div class="flex gap-2 justify-end">
        <button type="button" class="bz-btn-secondary px-4 h-9" :disabled="busy" @click="dialog?.close()">取消</button>
        <button class="bz-btn-primary px-4 h-9" :disabled="busy || !recipient || !content.trim()">{{busy?'发送中…':'发送待办'}}</button>
      </div>
    </form>
  </dialog>
</template>

<script setup lang="ts">
import {ref,watch} from 'vue'
import http,{extractErrorMessage} from '@/api/http'
import {useAuthStore} from '@/stores/auth'

const auth=useAuthStore()
const dialog=ref<HTMLDialogElement>()
const people=ref<{code:string;name:string;role:string;site:string}[]>([])
const content=ref(''),recipient=ref(''),error=ref(''),busy=ref(false),loading=ref(false)
let requestId=''
watch([content,recipient],()=>{requestId=''})
async function open(text?:string){
  if(text!==undefined)content.value=text
  error.value=''
  loading.value=true
  dialog.value?.showModal()
  try{
    const {data}=await http.get('/events/messages/recipients')
    people.value=data.data
    if(!people.value.some(p=>p.code===recipient.value))recipient.value=''
  }catch(e){people.value=[];recipient.value='';error.value=extractErrorMessage(e)}
  finally{loading.value=false}
}
async function send(){
  if(busy.value||loading.value)return
  busy.value=true
  const user=auth.currentUser?.userCode
  try{
    requestId ||= Array.from(crypto.getRandomValues(new Uint8Array(16)),n=>n.toString(16).padStart(2,'0')).join('')
    await http.post('/events/messages',{recipientCode:recipient.value,content:content.value.trim(),requestId})
    dialog.value?.close()
    content.value=recipient.value=''
    if(auth.currentUser?.userCode===user)auth.showToast('已送达，可在事件与工单中心查看回执','success')
  }catch(e){error.value=extractErrorMessage(e)}
  finally{busy.value=false}
}
defineExpose({open})
</script>

<style scoped>
dialog{margin:auto;border-radius:14px;width:min(460px,94vw);color:var(--bz-text-primary)}
dialog::backdrop{background:#0f172a55}
label{display:block;color:var(--bz-text-secondary)}
select,textarea{display:block;width:100%;background:white;color:var(--bz-text-primary);border:1px solid var(--bz-border-strong);border-radius:8px;padding:9px;margin-top:5px}
</style>

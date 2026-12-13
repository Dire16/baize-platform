<template>
  <form class="composer bz-surface" :class="{over}" @submit.prevent="send" @dragover.prevent="over=true" @dragleave.self="over=false" @drop.prevent="drop">
    <div v-if="files.length" class="flex gap-2 overflow-x-auto pb-3">
      <div v-for="item in files" :key="item.id" class="file bz-card">
        <img v-if="item.url" :src="item.url" class="rounded-md w-8 h-8 object-cover" alt="附件缩略图">
        <svg v-else width="21" height="23" viewBox="0 0 20 22" fill="none" stroke="currentColor" stroke-width="1.5"><path d="M3 1h9l5 5v15H3ZM11 1v6h6M6 11h8m-8 4h5"/></svg>
        <div class="min-w-0">
          <div class="truncate max-w-36" :title="item.name">{{item.name}}</div>
          <button v-if="item.error" type="button" class="text-red-700 text-xs" :title="item.error" @click="upload(item)">失败 · 重试</button>
          <div v-else class="text-slate-500 text-[11px]">{{item.ready?'已就绪':item.progress+'%'}}</div>
        </div>
        <button type="button" class="bz-btn-ghost px-1" :aria-label="'移除 '+item.name" @click="remove(item)">×</button>
      </div>
    </div>
    <label v-if="files.some(f=>f.preview)" class="flex items-center gap-2 text-xs text-slate-500 pb-2">
      <input type="checkbox" v-model="shareText"> 将本次附件的文本节选发给模型（合计最多 6000 字）
    </label>
    <textarea ref="input" v-model="text" :placeholder="over?'松开以添加文件':placeholder" rows="1"
      aria-label="输入问题或办理请求" @input="resize" @paste="paste" @keydown.enter="enter"/>
    <div class="flex items-center justify-between mt-3">
      <input type="file" ref="picker" hidden multiple accept=".jpg,.jpeg,.png,.pdf,.docx,.xlsx,.csv,.txt"
        @change="pick">
      <button type="button" class="bz-btn-ghost w-8 h-8" title="添加文件或图片" aria-label="添加文件" @click="picker?.click()">
        <svg viewBox="0 0 24 24" width="21" height="21" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><path d="M5 12h14M12 5v14"/></svg>
      </button>
      <ModelPicker class="ml-auto mr-2" :disabled="running||locked"/>
      <button v-if="running" type="button" class="bz-btn-secondary h-8 w-8" title="停止生成" aria-label="停止生成" @click="emit('stop')">
        <svg width="14" height="14"><rect x="1" y="1" width="12" height="12" fill="currentColor" rx="2"/></svg>
      </button>
      <button v-else class="bz-btn-primary w-8 h-8" :disabled="!ready" title="发送" aria-label="发送">
        <svg width="20" height="20" viewBox="0 0 20 20" stroke="currentColor" stroke-width="2" fill="none" stroke-linecap="round" stroke-linejoin="round"><path d="M10 16V4M4 10l6-6 6 6"/></svg>
      </button>
    </div>
  </form>
</template>
<script setup lang="ts">
import ModelPicker from '@/components/ModelPicker.vue'
import {computed,nextTick,onBeforeUnmount,ref,watch} from 'vue'
import {useAuthStore} from '@/stores/auth'
import http,{extractErrorMessage} from '@/api/http'
export interface Attachment {name:string;preview:string;url?:string}
interface Pending extends Attachment {id:number;file:File;ready:boolean;progress:number;error:string}
const props=defineProps<{running:boolean;locked:boolean;scopeId:string;placeholder:string}>()
const emit=defineEmits<{send:[string,Attachment[],string?];stop:[];dirty:[boolean]}>()
const auth=useAuthStore()
const text=ref(''),files=ref<Pending[]>([]),over=ref(false)
const picker=ref<HTMLInputElement>(),input=ref<HTMLTextAreaElement>()
const shareText=ref(false)
const tasks=new Map<number,AbortController>()
let seq=0
const ready=computed(()=>!props.running && !props.locked && !!(text.value.trim()||files.value.length) && files.value.every(f=>f.ready))
watch(()=>!!(text.value||files.value.length),v=>emit('dirty',v))
function resize(){
  if(input.value){input.value.style.height='auto';input.value.style.height=Math.min(144,input.value.scrollHeight)+'px'}
}
function enter(e:KeyboardEvent){if(!e.isComposing && !e.shiftKey && e.keyCode!==229){e.preventDefault();send()}}
function send(){
  if(!ready.value)return
  const excerpt=shareText.value?files.value.map(f=>f.preview).filter(Boolean).join('\n').slice(0,6000):undefined
  emit('send',text.value.trim(),files.value.map(({name,url,preview})=>({name,url,preview})),excerpt)
  shareText.value=false
  files.value=[];text.value='';void nextTick(resize)
}
function pick(){if(picker.value?.files){add(picker.value.files);picker.value.value=''}}
function paste(e:ClipboardEvent){
  if(e.clipboardData?.files.length){e.preventDefault();add(e.clipboardData.files)}
}
function drop(e:DragEvent){over.value=false;if(e.dataTransfer)add(e.dataTransfer.files)}
function add(list:FileList){
  shareText.value=false
  for(const file of Array.from(list)){
    if(!/\.(png|jpe?g|pdf|docx|xlsx|csv|txt)$/i.test(file.name)||!file.size||file.size>20*1024**2){
      auth.showToast('请选择 20 MB 以内的图片、PDF、Word、表格或文本','amber');continue
    }
    if(files.value.length>=5||files.value.reduce((sum,f)=>sum+f.file.size,file.size)>50*1024**2){
      auth.showToast('最多 5 个附件，合计不超过 50 MB','amber');break
    }
    const url=/\.(png|jpe?g)$/i.test(file.name)?URL.createObjectURL(file):undefined
    files.value.push({file,id:++seq,name:file.name,url,preview:'',ready:false,progress:0,error:''})
    void upload(files.value[files.value.length-1])
  }
}
async function upload(item:Pending){
  item.error='';item.progress=0
  const data=new FormData()
  data.append('file',item.file);data.append('scopeId',props.scopeId)
  const ctrl=new AbortController()
  tasks.set(item.id,ctrl)
  try{
    const response=await http.post('/workspace/attachments',data,{signal:ctrl.signal,timeout:60000,
      onUploadProgress:p=>item.progress=Math.min(99,Math.round((p.progress||0)*100))})
    item.preview=response.data.data.preview
    item.ready=true
  }catch(e){
    if(!ctrl.signal.aborted){item.error=extractErrorMessage(e,'上传失败');auth.showToast(item.error,'danger')}
  }finally{tasks.delete(item.id)}
}
function remove(item:Pending){
  shareText.value=false
  tasks.get(item.id)?.abort()
  if(item.url)URL.revokeObjectURL(item.url)
  files.value=files.value.filter(f=>f.id!==item.id)
}
function restore(value:string){
  text.value=value
  void nextTick(()=>{resize();input.value?.focus()})
}
function supplement(question:string){
  if(!text.value.trim())restore(question+'，')
  else input.value?.focus()
}
defineExpose({restore,supplement})
onBeforeUnmount(()=>files.value.forEach(remove))
</script>
<style scoped>
.composer{padding:14px 12px 10px;box-shadow:var(--bz-shadow-sm);transition:border-color .18s,box-shadow .18s}
.composer:focus-within,.composer.over{border-color:#93b4f4;box-shadow:0 0 0 3px var(--bz-accent-soft)}
.composer.over{background:var(--bz-accent-soft)}
textarea{display:block;width:100%;resize:none;line-height:24px;font:inherit;font-size:14px;padding:0 4px;min-height:24px;outline:none;background:transparent}
textarea::placeholder{color:var(--bz-text-subtle)}
.file{display:flex;align-items:center;gap:7px;flex-shrink:0;padding:6px 8px;font-size:12px}
</style>

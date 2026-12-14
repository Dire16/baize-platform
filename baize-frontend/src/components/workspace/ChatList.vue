<template>
  <div class="history">
    <input v-model.trim="search" type="search" aria-label="搜索项目和会话" placeholder="搜索项目或会话" class="field"/>
    <div class="flex items-center justify-between my-2 pl-2">
      <span class="text-xs text-slate-500">项目</span>
      <button class="bz-btn-ghost h-7 px-2 text-xs" @click="open('create')">＋ 新建项目</button>
    </div>
    <div v-for="group in groups" :key="group.id" class="mb-1">
      <div class="row">
        <button class="label" :aria-expanded="!closed(group.id)" @click="toggle(group.id)" :title="group.name">
          <svg width="14" height="14" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.6" aria-hidden="true">
            <path :d="closed(group.id)?'M7 4l6 6-6 6':'M4 7l6 6 6-6'"/>
          </svg>
          <svg v-if="group.id" width="16" height="16" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.4" aria-hidden="true">
            <path d="M2 5a1 1 0 0 1 1-1h5l2 2h7a1 1 0 0 1 1 1v8a1 1 0 0 1-1 1H3a1 1 0 0 1-1-1z"/>
          </svg>
          <b class="truncate font-medium">{{group.name}}</b>
          <small class="text-slate-400">{{group.chats.length}}</small>
        </button>
        <button class="tool" :aria-label="'在'+group.name+'中新建会话'" title="新建会话" @click="start(group.id)">＋</button>
        <button v-if="group.id" class="tool" :aria-label="'管理项目 '+group.name" title="管理项目" @click="open('project',group)">⋯</button>
      </div>
      <div v-if="!closed(group.id)" class="ml-3 pl-1 border-l">
        <div v-for="chat in group.chats" :key="chat.id" class="row" :class="{current:active===chat.id}">
          <button class="label" :title="chat.name" @click="emit('select',chat.id)">
            <span class="truncate">{{chat.name}}</span>
          </button>
          <button class="tool" :aria-label="'管理会话 '+chat.name" title="重命名或移动会话" @click="open('chat',chat)">⋯</button>
        </div>
        <button v-if="!group.chats.length" class="text-xs px-2 py-2 text-slate-500 hover:text-blue-700" @click="start(group.id)">新建第一条会话</button>
      </div>
    </div>
    <p v-if="!groups.length" class="p-3 text-xs text-slate-500">没有匹配的项目或会话</p>
    <dialog ref="dialog" aria-labelledby="history-title" @cancel="busy && $event.preventDefault()">
      <form @submit.prevent="submit()" class="p-5 space-y-4">
        <h3 id="history-title" class="font-semibold text-base">{{mode==='create'?'新建项目':mode==='project'?'管理项目':'管理会话'}}</h3>
        <label>{{mode==='chat'?'会话标题':'项目名称'}}
          <input ref="input" v-model="name" class="field mt-1" required :maxlength="mode==='chat'?100:60" :disabled="busy"/>
        </label>
        <label v-if="mode==='chat'">移至项目
          <select v-model="projectId" class="field mt-1" :disabled="busy">
            <option value="">未分类</option>
            <option v-for="p in projects" :key="p.id" :value="p.id">{{p.name}}</option>
          </select>
        </label>
        <p v-if="error" role="alert" class="text-red-700">{{error}}</p>
        <div class="flex gap-2">
          <button v-if="mode==='project'" type="button" class="text-red-700 text-xs" :disabled="busy" @click="submit(true)">删除项目</button>
          <button type="button" class="bz-btn-secondary h-9 px-3 ml-auto" :disabled="busy" @click="dialog?.close()">取消</button>
          <button class="bz-btn-primary h-9 px-3" :disabled="busy || !name.trim()">{{mode==='create'?'创建':'保存'}}</button>
        </div>
      </form>
    </dialog>
  </div>
</template>

<script setup lang="ts">
import {computed,ref,watch,nextTick} from 'vue'
import http,{extractErrorMessage} from '@/api/http'

export interface Project {id:string;name:string}
export interface Chat extends Project {projectId?:string|null}
const props=defineProps<{scopeId:string;projects:Project[];chats:Chat[];active:string}>()
const emit=defineEmits<{select:[string];start:[string];created:[Project];removed:[string];renamed:[Project];edited:[Chat]}>()
const search=ref(''),collapsed=ref(new Set<string>())
const groups=computed(()=>{
  const matches=(s:string)=>s.toLowerCase().includes(search.value.toLowerCase())
  return [...props.projects,{id:'',name:'未分类'}].map(p=>({
    ...p,chats:props.chats.filter(c=>(c.projectId||'')===p.id && (matches(p.name)||matches(c.name)))
  })).filter(p=>matches(p.name)||p.chats.length)
})
const closed=(id:string)=>!search.value && collapsed.value.has(id)
function toggle(id:string){
  if(closed(id))collapsed.value.delete(id)
  else collapsed.value.add(id)
}
function start(id:string){
  search.value=''
  collapsed.value.delete(id)
  emit('start',id)
}
watch(()=>props.active,()=>collapsed.value.delete(props.chats.find(c=>c.id===props.active)?.projectId||''))
const dialog=ref<HTMLDialogElement>(),input=ref<HTMLInputElement>()
const mode=ref<'create'|'project'|'chat'>('create')
const name=ref(''),projectId=ref(''),error=ref(''),busy=ref(false)
let id=''
async function open(kind:typeof mode.value,item?:Chat){
  mode.value=kind
  name.value=item?.name||''
  id=item?.id||''
  projectId.value=item?.projectId||''
  error.value=''
  await nextTick()
  dialog.value?.showModal()
  input.value?.select()
}
async function submit(remove=false){
  if(busy.value||remove&&!confirm('删除此项目？其中的会话将保留在「未分类」。'))return
  busy.value=true
  const config={params:{scopeId:props.scopeId}}, root='/workspace/history/', title=name.value.trim()
  try{
    if(remove){
      await http.delete(root+'projects/'+id,config)
      emit('removed',id)
      collapsed.value.delete('')
    }else if(mode.value==='create'){
      const {data}=await http.post(root+'projects',{name:title},config)
      emit('created',data.data)
    }else if(mode.value==='project'){
      await http.put(root+'projects/'+id,{name:title},config)
      emit('renamed',{id,name:title})
    }else{
      const chat={id,name:title,projectId:projectId.value||null}
      await http.put(root+'chats/'+id,chat,config)
      emit('edited',chat)
      collapsed.value.delete(projectId.value)
    }
    search.value=''
    dialog.value?.close()
  }catch(e){error.value=extractErrorMessage(e)}
  finally{busy.value=false}
}
</script>

<style scoped>
.history{font-size:13px}
.row,.label{display:flex;align-items:center;min-width:0}
.row{border-radius:7px;margin-bottom:2px;color:var(--bz-text-secondary)}
.row:hover,.tool:hover{background:var(--bz-bg-hover);color:var(--bz-text-primary)}
.row.current{color:var(--bz-accent);background:var(--bz-accent-soft)}
.label{padding:8px 6px;flex:1;gap:5px;text-align:left}
.label svg,.tool{flex:none}
.tool{width:26px;height:28px;border-radius:6px;font-size:16px}
.field{display:block;width:100%;border:1px solid var(--bz-border-strong);border-radius:8px;padding:7px 9px;background:white;color:var(--bz-text-primary)}
dialog{margin:auto;border-radius:14px;width:min(400px,92vw);color:var(--bz-text-primary)}
dialog::backdrop{background:#0f172a55}
label{display:block}
</style>

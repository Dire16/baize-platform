import {defineStore} from 'pinia'
import {computed,ref} from 'vue'
import http,{extractErrorMessage,type ApiResponse} from '@/api/http'
import {useAuthStore} from './auth'

export type TaskKind='dispatch'|'repair'|'handover'|'message'|'form'
export interface InboxItem {
  id:string
  kind:TaskKind
  title:string
  site:string
  scopeId:string
  status:string
  priority:string
  supervised:boolean
  handover:boolean
}
export const kindLabels:Record<TaskKind,string>={
  dispatch:'待派单', repair:'维修工单', handover:'交接待办', message:'协同消息', form:'表单填报'
}

export const useInbox=defineStore('inbox',()=>{
  const auth=useAuthStore()
  const items=ref<InboxItem[]>()
  const error=ref('')
  const loading=ref(false)
  const centerCount=ref<number>()
  const count=computed(()=>centerCount.value??items.value?.length)
  let controller:AbortController|undefined
  function reset(){
    controller?.abort()
    items.value=undefined
    centerCount.value=undefined
    error.value=''
    loading.value=false
  }
  async function refresh(){
    if(!auth.hasMenu('events'))return
    controller?.abort()
    const {signal}=controller=new AbortController()
    loading.value=true
    error.value=''
    try{
      const {data}=await http.get<ApiResponse<InboxItem[]>>('/events/inbox',{signal})
      if(signal.aborted)return
      if(!data.success||!Array.isArray(data.data))throw new Error('待办清单暂不可用')
      items.value=data.data
      centerCount.value=undefined
    }catch(e){
      if(signal.aborted)return
      items.value=undefined
      centerCount.value=undefined
      error.value=extractErrorMessage(e,'待办加载失败')
    }finally{if(!signal.aborted)loading.value=false}
  }
  return {items,error,loading,count,centerCount,refresh,reset}
})

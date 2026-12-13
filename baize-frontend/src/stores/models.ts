import {computed, ref, watch} from 'vue'
import {defineStore} from 'pinia'
import {useAuthStore} from './auth'
import http, {type ApiResponse, extractErrorMessage} from '@/api/http'

export const levels: Record<string,string> = {
  none:'关闭', minimal:'最低', low:'低', medium:'中', high:'高', xhigh:'超高', max:'最大'
}
export interface ModelSpec {
  id:string
  name:string
  modelId:string
  efforts:string[]
  defaultEffort:string
  enabled:boolean
}
export interface Provider {
  id:string
  name:string
  baseUrl:string
  configured:boolean
  apiKey?:string
  models:ModelSpec[]
}
export interface Settings {providers:Provider[]; defaultId:string; revision:number; enabled:boolean}
type Option = Omit<ModelSpec,'enabled'> & {provider:string}

export const useModels = defineStore('models',()=>{
  const auth=useAuthStore()
  const options=ref<Option[]>([])
  const selected=ref(''), effort=ref(''), defaultId=ref(''), error=ref('')
  const current=computed(()=>options.value.find(m=>m.id===selected.value))
  const label=computed(()=>current.value?.name || '系统默认')
  const params=computed(()=>({model:selected.value,reasoningEffort:effort.value}))
  const busy=ref(false)
  const prefKey=()=> 'baize:model:'+auth.currentUser?.userCode
  let generation=0

  function select(id:string,level?:string,remember=true){
    const option=options.value.find(m=>m.id===id)
    selected.value=option?.id||''
    effort.value=level && option?.efforts.includes(level)?level:option?.defaultEffort||''
    if(remember && option)sessionStorage.setItem(prefKey(),JSON.stringify(params.value))
  }
  async function load(reset=false){
    const seq=++generation
    error.value=''
    if(!auth.currentUser)return
    busy.value=true
    try{
      const {data}=await http.get<ApiResponse<{models:Option[];defaultId:string}>>('/agent/llm/catalog')
      if(seq!==generation)return
      options.value=data.data.models
      defaultId.value=data.data.defaultId
      if(reset)sessionStorage.removeItem(prefKey())
      let saved:{model?:string;reasoningEffort?:string}={}
      try{saved=JSON.parse(sessionStorage.getItem(prefKey())||'{}')}catch{sessionStorage.removeItem(prefKey())}
      if(saved?.model && options.value.some(m=>m.id===saved.model))select(saved.model,saved.reasoningEffort,false)
      else select(defaultId.value,undefined,false)
    }catch(e){
      if(seq===generation)error.value=extractErrorMessage(e,'目录加载失败')
    }finally{if(seq===generation)busy.value=false}
  }
  watch(()=>auth.currentUser?.userCode,()=>{
    generation++
    options.value=[]
    selected.value=effort.value=defaultId.value=''
    busy.value=false
    void load()
  },{immediate:true})
  return {options,current,selected,effort,defaultId,select,label,params,load,busy,error}
})

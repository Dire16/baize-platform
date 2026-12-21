import {ref, shallowRef,onUnmounted} from 'vue'
import http,{extractErrorMessage,type ApiResponse} from '@/api/http'

export interface Page<T>{items:T[];total:number;page:number;size:number}
export interface Site{depot:string;site:string}
export interface CaseItem extends Site{
  code:string;title:string;status:string;severity:string;started:string;updated:string;reference?:string
  domain:string;domainName?:string;kind:string;source:string
}
export function useRead<T>(path:string){
  const data=shallowRef<T>(),loading=ref(false),error=ref('')
  let seq=0
  onUnmounted(()=>{seq++})
  async function read(params:Record<string,unknown>){
    const id=++seq
    error.value=''
    loading.value=true
    try{
      const response=await http.get<ApiResponse<T>>('/audit/'+path,{params})
      if(id===seq)return data.value=response.data.data
    }catch(e){
      if(id===seq){error.value=extractErrorMessage(e,'加载失败，请重试');data.value=undefined}
    }finally{if(id===seq)loading.value=false}
  }
  return {data,loading,error,read}
}
export {name} from '../business'
const format=new Intl.DateTimeFormat('zh-CN',{timeZone:'Asia/Shanghai',month:'2-digit',day:'2-digit',hour:'2-digit',minute:'2-digit',second:'2-digit',hourCycle:'h23'})
export function stamp(s?:string){return s?format.format(new Date(s)):'—'}
export function duration(seconds?:number|null){
 if(seconds==null||seconds<0||!Number.isFinite(seconds))return '—'
 if(seconds<1)return '< 1 秒'
 if(seconds<60)return Math.floor(seconds)+' 秒'
 if(seconds<3600)return (seconds/60).toFixed(1)+' 分'
 if(seconds<86400)return (seconds/3600).toFixed(1)+' 小时'
 return (seconds/86400).toFixed(1)+' 天'
}
export function gap(start?:string,end?:string){return start&&end?(Date.parse(end)-Date.parse(start))/1000:null}

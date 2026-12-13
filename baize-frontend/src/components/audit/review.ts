import {ref, shallowRef,onUnmounted} from 'vue'
import http,{extractErrorMessage,type ApiResponse} from '@/api/http'

export interface Page<T>{items:T[];total:number;page:number;size:number}
export interface Site{depot:string;site:string}
export interface CaseItem extends Site{
  code:string;title:string;status:string;severity:string;started:string;updated:string;reference?:string
  domain:string;kind:string;source:string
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
const labels:Record<string,string>={
 OPEN:'待处置',DISPATCHING:'已派单',IN_PROGRESS:'处理中',CLOSED:'已关单',CREATED:'已创建',PENDING:'待处理',
 ACCEPTED:'已受理',APPROVED:'已通过',RESOLVED:'已补齐',COMPLETED:'已完成',REJECTED:'已拒绝',SUBMITTED:'已提交',
 PLAN_A:'方案 A',PLAN_B:'方案 B',URGENT:'特急',HIGH:'高优',low:'低',high:'高',max:'最大',medium:'中',xhigh:'超高',
 AUTH_LOGIN:'登录',AUTH_LOGOUT:'登出',AUTH_FAILURE:'登录异常',PERM_INTERCEPT:'越权拦截',ACTION_EXEC:'业务执行',
 QUERY_TRACE:'查询',RULE_CHECK:'规则核验',CONFIG_PUBLISH:'配置发布',GROUP_SUPERVISE:'集团督办',
 IAM_USER_CHANGE:'用户变更',IAM_DEPT_CHANGE:'组织变更',IAM_ROLE_CHANGE:'角色变更',
 PERM_MENU_DENIED:'菜单权限',PERM_DEPOT_DENIED:'场站权限',PERM_DATASOURCE_DENIED:'数据源权限',
 PERM_SOD_VIOLATION:'职责分离',PERM_ACTION_DENIED:'操作权限',KB_BUSINESS_AUTH_DENIED:'知识库权限',
 DEPOT_DISPATCHER:'调度员',FIELD_MECHANIC:'维修员',GROUP_SUPERVISOR:'集团运营监管',CONFIG_ADMIN:'数智配置管理员',
 ACCOUNT_LOCKED:'账号锁定',ACCOUNT_DISABLED:'账号停用',INVALID_CREDENTIALS:'凭据错误',NONE:'未认证',
 planId:'处置方案',priority:'优先级',assigneeCode:'维修员',resource:'备用资源',HOSTED_LEDGER:'白泽台账',
 MOCK_LEGACY:'模拟系统',HTTP_REST:'外部接口',ACTION_DISPATCH_WORKORDER:'派单确认',ACTION_REPAIR_FEEDBACK:'维修反馈'
}
export function name(s?:string){return s?labels[s]||s:'—'}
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

import type { Entry, GraphNode, Incident } from '@/stores/workspace'

export interface Info {
  title:string
  kind:string
  description:string
  code?:string
  source?:string
  version?:number
  currentOnly?:boolean
  alias?:string
}
export type Names = Record<string, Info>
const labels:Record<string,string>={
 EVENTS:'事件台账',TODOS:'我的待办',QUERY:'台账查询',INCIDENT:'事件分析',KNOWLEDGE:'知识查询',FORM:'业务表单',
 ACTION_GROUP_SUPERVISE:'集团督办',ACTION_OA_LEAVE:'请假申请',CANCELLED:'已撤销',NORMAL:'普通',MEDIUM:'中',LOW:'低',
 TRANSIT:'公交运营',WATER:'水务运营',GENERAL:'通用业务',RESERVED:'已占用',AVAILABLE:'可用',STANDBY:'待命',IN_USE:'使用中',INELIGIBLE:'不符合条件',
 DEMO_RESET:'演示已重置',OPEN:'待处置',DISPATCHING:'已派单',IN_PROGRESS:'处理中',CLOSED:'已关单',CREATED:'已创建',PENDING:'待处理',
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
export function name(s?:string){return s?(Object.prototype.hasOwnProperty.call(labels,s)?labels[s]:s):'—'}

const categories:Record<string,string> = {
  center:'事件档案', asset:'调配资源', order:'关联单据', site:'所属场站', rule:'业务规章', todo:'交接待办', experience:'处置经验'
}
export function nodeInfo(n:GraphNode):Info {
  const code=n.id.replace(/^(ORDER|SITE):/,'')
  const kind=categories[n.category] || '关联对象'
  let title=n.label, description=n.subtitle
  // Older graph responses put the rule name in the subtitle.
  if(n.label===code || n.label===n.id){
    title=n.category==='rule'?n.subtitle.split(/ v\d+| · /)[0]:kind
    if(n.category==='site') description='本次事件归属的场站。'
  }
  if(n.category==='order' && code.startsWith('WO-')) title='维修工单'
  if(['center','asset','order','todo'].includes(n.category) && name(n.status)!==n.status)
    description+=' · '+name(n.status)
  return {kind,title,code,description,source:n.docRefNo,version:n.version}
}
export function eventInfo(e:Incident):Info {
  return {title:e.title,code:e.instanceCode,kind:'事件档案',alias:e.properties?.assetCode,
    description:[name(e.status),e.properties?.faultSummary].filter(Boolean).join(' · ')}
}
export function orderInfo(code:string,description:string):Info {
  return {title:code.startsWith('WO-')?'维修工单':'关联单据',code,kind:'业务单据',description}
}
export function entryNames(entry?:Entry):Names {
  const names:Names=Object.create(null)
  if(!entry)return names
  for(const node of entry.graph.nodes){
    const info=nodeInfo(node)
    names[info.code!]=info
  }
  const center=entry.graph.center
  names[center.instanceCode]=eventInfo(center)
  for(const person of entry.assignees)
    names[person.userCode]={kind:'维修员',title:person.displayName,description:'本场站可承接维修工单的人员。',code:person.userCode}
  return names
}

const kinds:Record<string,[string,string]>={
  TRC:['办理记录','用于核对这一次查询、建议或办理的过程和结果。'],
  WO:['维修工单','记录维修任务的派发、进度和完成情况。'],
  INC:['关联事件','记录一次异常的上报及后续处置过程。'],
  AST:['调配资源','本次处置涉及的资产。'], EMP:['相关人员','本次记录关联的工作人员。'],
  RULE:['关联规章','本次引用的业务依据。当前记录未提供可查看的规章详情。'],
  TODO:['交接待办','需要接班人员跟进或补齐的信息。'],
  DEPOT:['所属场站','本次办理所属的场站和业务范围。'], STATION:['所属站点','当前业务所属的站点。'],
  ACTION:['业务操作','本次请求涉及的办理事项。'], PERM:['权限核验','本次操作涉及的权限检查。'],
  KB:['知识库','本次引用的知识来源。'], DS:['数据来源','办理时使用的业务数据来源。']
}
export function lookup(code:string,names:Names={}):Info {
  const found=names[code]
  if(found?.title)return {...found,code:found.code||code}
  if(/^RULE-.+@\d+$/.test(code))code=code.split('@')[0]
  const [kind,description]=kinds[code.split(/[-_]/)[0]]||['关联记录','本次业务涉及的记录。可使用编号核对原始信息。']
  return {title:name(code)!==code?name(code):kind,kind,description,code}
}
const tools:Record<string,string>={
  EVENTS:'在当前账号可查看的事件台账中查询事件和工单。',
  TODOS:'查询本人需要办理的工单、交接提醒、协同任务和表单。',
  INCIDENT:'查看本次事件的处置进度、资源和可办理事项。',
  QUERY:'在当前授权范围内查询业务台账。', KNOWLEDGE:'在当前可查阅的制度和手册中检索依据。'
}
const identifiers=/(?:DEPOT|STATION)_[A-Z0-9_]+(?:\/[A-Z0-9_]+)?|(?:TRC|INC|WO|AST|RULE|TODO|OA|SCADA-W|MSG|FORM|REQ|EXP)-[A-Za-z0-9_-]+|(?:EMP|ACTION|PERM|KB|DS)_[A-Z0-9_]+/
const terms=Object.keys(labels).filter(k=>/^[A-Z_]+$/.test(k)).join('|')
const escape=(s:string)=>s.replace(/[.*+?^$()|[\]{}\\]/g,'\\$&')
function makeMatcher(names:Names) {
  const aliases=new Map<string,Info>()
  // Prefer the scoped data returned with the answer. Ambiguous names never pick an arbitrary record.
  const ambiguous=new Set<string>()
  for(const [key,value] of Object.entries(names)){
    if(!key || !value.title || /^\d+$/.test(key))continue
    const info={...value,code:value.code||key}
    aliases.set(key,info)
    for(const label of [value.title,value.alias]){
      if(!label || label.length<2 || !/[\u4e00-\u9fff]/.test(label) || ['维修工单','关联单据'].includes(label))continue
      if(aliases.has(label) && aliases.get(label)?.code!==info.code)ambiguous.add(label)
      else aliases.set(label,label===value.title?info:{...info,title:label,description:value.title+' · '+value.description})
    }
  }
  for(const key of ambiguous)aliases.delete(key)
  const keys=[...aliases.keys()].sort((a,b)=>b.length-a.length)
  const codes=keys.filter(k=>/^[\w:./-]+$/.test(k)).map(escape)
  const words=keys.filter(k=>!/^[\w:./-]+$/.test(k)).map(escape)
  const expression=new RegExp(['(?<![A-Za-z0-9_])(?:'+[...codes,identifiers.source,terms].join('|')+')(?![A-Za-z0-9_-])',...words].join('|'),'g')
  return {aliases,expression}
}

// Each scope or response produces a fresh directory, shared by all of its text blocks.
const matchers=new WeakMap<Names,ReturnType<typeof makeMatcher>>()
const empty:Names={}
export function fragments(input:string,names:Names=empty):(string|Info)[] {
  let matcher=matchers.get(names)
  if(!matcher){matcher=makeMatcher(names);matchers.set(names,matcher)}
  const {aliases,expression}=matcher
  const text=input.replace(/(?:调度中|已派单)[（(]DISPATCHING[）)]/g,'已派单')
    .replace(/([\u4e00-\u9fff]+)[（(]([A-Z_]+)[）)]/g,(whole,label,key)=>label.endsWith(name(key))?label:whole)
  const result:(string|Info)[]=[]
  let pos=0
  for(const match of text.matchAll(expression)){
    const token=match[0], start=match.index!
    if(start>pos)result.push(text.slice(pos,start))
    if(tools[token])result.push({title:name(token),kind:'查询来源',description:tools[token],code:token})
    else result.push(aliases.get(token) || (name(token)!==token?name(token):lookup(token)))
    pos=start+token.length
  }
  if(pos<text.length)result.push(text.slice(pos))
  return result
}

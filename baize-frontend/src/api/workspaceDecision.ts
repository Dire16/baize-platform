import http, { type ApiResponse } from './http'
import type {InboxItem} from '@/stores/inbox'
import type { Entry, Incident } from '@/stores/workspace'

export interface Draft {
  [name:string]: string | undefined
  planId?: string
  resource?: string
  priority?: string
  assigneeCode?: string
}
export interface PendingForm {typeCode:string; actionCode:string; values:Record<string,string>}
export interface IntentChoice {
  label: string
  detail: string
  intent: {tool:'KNOWLEDGE'|'QUERY'|'FORM'|'TODOS'; typeCode:string; actionCode:string; query:string}
}
export interface BusinessForm {
  actionName:string
  dateRange:boolean
  fields:{name:string; label:string; type:string; required:boolean; options:{value:string;label:string}[]}[]
}
export interface RecordName {code:string;title:string;reference?:string}
interface Decision {
  inbox?:InboxItem[]
  relatedRepairs?:InboxItem[]
  recordNames?:RecordName[]
  recipient?:string
  content?:string
  batchId?:string
  choices?: IntentChoice[]
  objectType?: string
  pending?: PendingForm
  form?: BusinessForm
  entry?: Entry
  candidates?: Incident[]
  documents?: {title: string; excerpt: string}[]
  reply: string
  action: string
  draft: Draft
  meta: {modelId:string; reasoningEffort:string; tool: string; calls: {phase: 'route' | 'decision'; model: string; elapsedMs: number; tokens: number}[]}
  traceId: string
}
interface Request {
  intent?: IntentChoice['intent']
  model: string
  reasoningEffort: string
  scopeId: string
  question: string
  selected: boolean
  focusCode?: string
  history: {question: string; reply: string; pending?:PendingForm;batchId?:string}[]
  attachmentText?: string
}

// Each line is a completed server event. A stopped or partial stream cannot create a draft.
export async function consult(input: Request, signal: AbortSignal, progress: (step: string) => void) {
  let position = 0
  let result: ApiResponse<Decision> | undefined
  function consume(text: string) {
    let end = text.indexOf('\n', position)
    while (end !== -1) {
      const line = text.slice(position, end).trim()
      position = end + 1
      end = text.indexOf('\n', position)
      if (!line) continue
      const event = JSON.parse(line)
      if (event.step) progress(event.step)
      else result = event
    }
  }
  const response = await http.post<string>('/workspace/decision', input, {
    signal, timeout: 260000, responseType: 'text', adapter: 'xhr',
    onDownloadProgress: e => {
      const text = e.event?.target?.responseText
      if (!signal.aborted && typeof text === 'string') consume(text)
    }
  })
  consume(response.data + '\n')
  if (!result?.success) {
    throw new Error([result?.message || '模型响应中断，未生成建议', result?.auditMeta?.traceId].filter(Boolean).join(' · '))
  }
  return result.data
}

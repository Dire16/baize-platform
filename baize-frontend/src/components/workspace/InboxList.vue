<template>
  <div class="tasks" :class="{compact}">
    <details v-for="group in groups" :key="group.kind" open>
      <summary>
        {{kindLabels[group.kind]}} <span>{{group.rows.length}}</span>
      </summary>
      <article v-for="task in group.rows" :key="task.id">
        <button type="button" class="task" :disabled="disabled" @click="open(task)">
          <span class="title"><b v-if="task.priority==='URGENT'">特急</b> {{task.title}}</span>
          <span class="meta">
            <span v-if="task.site">{{task.site}}</span>
            <span>{{status(task)}}</span>
            <span v-if="task.handover" class="attention">待补恢复时间</span>
            <span v-if="task.supervised" class="attention">已督办</span>
          </span>
        </button>
        <div v-if="!compact && task.scopeId" class="actions">
          <button v-if="task.scopeId===scopeId" :disabled="disabled" @click="emit('inspect',task)">分析事件</button>
          <button v-if="task.kind==='dispatch' && auth.hasMenu('events')" :disabled="disabled" @click="open(task,true)">人工派单</button>
          <button v-if="task.kind==='repair' && auth.hasMenu('events')" :disabled="disabled" @click="open(task,true)">填写维修进度</button>
          <button v-if="auth.hasMenu('events')" :disabled="disabled" @click="open(task)">查看详情</button>
        </div>
      </article>
    </details>
    <RouterLink v-if="auth.hasMenu('events') && auth.currentUser?.sodReadonly" class="more mr-3" :to="{path:'/events',query:{view:'attention'}}">监管关注 →</RouterLink>
    <RouterLink v-if="auth.hasMenu('events')" class="more" :to="{path:'/events',query:{view:'mine'}}">查看我的全部待办 →</RouterLink>
  </div>
</template>
<script setup lang="ts">
import {computed} from 'vue'
import {useRouter} from 'vue-router'
import {useAuthStore} from '@/stores/auth'
import {kindLabels,type InboxItem,type TaskKind} from '@/stores/inbox'
import {name} from '../business'

const props=defineProps<{items:InboxItem[];compact?:boolean;scopeId:string;disabled?:boolean}>()
const emit=defineEmits<{inspect:[InboxItem]}>()
const router=useRouter(),auth=useAuthStore()
const groups=computed(()=>{
  const grouped=new Map<TaskKind,InboxItem[]>()
  for(const item of props.items){
    if(!grouped.has(item.kind))grouped.set(item.kind,[])
    grouped.get(item.kind)!.push(item)
  }
  return Array.from(grouped,([kind,rows])=>({kind,rows}))
})
function status(item:InboxItem){
  if(item.kind==='form')return '立即填写'
  if(item.kind==='message')return item.status==='PENDING'?'待接手':'办理中'
  return name(item.status)
}
function open(task:InboxItem,handle=false){
  if(!auth.hasMenu('events'))return emit('inspect',task)
  void router.push({path:'/events',query:{task:task.id,view:'mine',mode:handle?task.kind:undefined}})
}
</script>
<style scoped>
.tasks{font-size:13px;color:#334155}
details{margin-bottom:10px;border:1px solid var(--bz-border);border-radius:10px;overflow:hidden}
summary{cursor:pointer;padding:8px 12px;background:#f8fafc;font-weight:600}
summary span{float:right;color:#1d4ed8;font-variant-numeric:tabular-nums}
article+article{border-top:1px solid var(--bz-border)}
.task{width:100%;display:block;text-align:left;padding:10px 12px;overflow-wrap:anywhere}
.task:hover,.task:focus-visible{background:#eff6ff}
.title{font-weight:500;line-height:1.55}
.title b{color:#b42318;font-size:12px;margin-right:6px}
.meta,.actions{display:flex;flex-wrap:wrap;align-items:center;gap:3px 12px;color:#64748b;font-size:12px;margin-top:4px}
.attention{color:#92400e}
.actions{padding:0 12px 10px;margin:0}
.more,.actions button{color:var(--bz-accent)}
.more{display:inline-block;padding:6px 2px;font-size:12px}
button:disabled{opacity:.6;cursor:wait}
.compact details{border:none}
.compact .task,.compact summary{padding:9px}
.compact .meta{gap:2px 7px}
</style>

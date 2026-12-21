<template>
  <section class="graph" :class="{full}" @keydown.esc="toggle(false)">
    <header class="flex items-center justify-between px-4 h-12 border-b shrink-0">
      <div class="flex gap-4 h-full">
        <button v-for="name in tabs" :key="name" :class="{'active':tab===name}" @click="tab=name">{{name}}</button>
      </div>
      <button class="bz-btn-ghost p-1.5" :aria-label="full?'退出大图':'展开大图'" @click="toggle(!full)">
        <svg width="16" height="16" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.6">
          <path :d="full?'M3 3l14 14M3 17L17 3':'M3 8V3h5m4 0h5v5m0 4v5h-5m-4 0H3v-5'"/>
        </svg>
      </button>
    </header>
    <div v-show="tab==='白泽图'" ref="surface" class="surface" tabindex="0" aria-label="关系画布，方向键平移，加减键缩放，0 适配全图"
      @wheel.prevent="wheel" @keydown="keys" @pointerdown="down" @pointermove="move"
      @pointerup="up" @pointercancel="up" @lostpointercapture="up">
      <svg width="100%" height="100%" class="block" @click.self="selected=''">
        <g :transform="'translate('+ (width/2+dx)+' '+(height/2+dy)+') scale('+zoom+')'">
          <g v-for="link in lines" :key="link.key" :class="{lit:highlight(link.a,link.b)}">
            <path class="edge" :d="link.d" pathLength="1"/>
            <circle v-if="link.b.id===newOrder && !reduced" r="4" fill="var(--bz-accent)"
              class="order-pulse" :style="{offsetPath:'path(\''+link.d+'\')'}">
            </circle>
            <text v-if="zoom>1.1" class="relation" :x="(link.a.x+link.b.x)/2" :y="(link.a.y+link.b.y)/2-6">{{link.title}}</text>
          </g>
          <g v-for="n in nodes" :key="n.id" :transform="'translate('+n.x+' '+n.y+')'" class="node" role="button" tabindex="0"
             :aria-label="n.label" :class="{center:n.category==='center',chosen:n.id===focus || n.id===activeResource}"
             @mouseenter="hover=n.id" @mouseleave="hover=''" @focus="hover=n.id" @blur="hover=''"
             aria-haspopup="dialog" @click.stop="choose(n,$event)" @dblclick="locate(n)"
             @keydown.enter.stop.prevent="choose(n,$event)" @keydown.space.stop.prevent="choose(n,$event)">
            <title>{{n.label}} · {{n.subtitle}}</title>
            <g class="reveal">
              <circle v-if="n.category==='center'" r="30" class="halo"/>
              <circle class="badge" :r="n.category==='center'?23:18"/>
              <path :d="icons[n.category] || icons.asset" transform="translate(-10 -10)" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"/>
              <text v-if="zoom>=.55 || n.category==='center'||focus===n.id" :y="n.category==='center'?46:38" class="label">{{short(n.label)}}</text>
            </g>
          </g>
        </g>
      </svg>
      <div class="controls bz-btn-secondary" @pointerdown.stop @wheel.stop>
        <button aria-label="缩小" @click="scale(zoom/1.25)">−</button>
        <button class="text-xs tabular" title="适配全图" @click="fit">{{Math.round(zoom*100)}}%</button>
        <button aria-label="放大" @click="scale(zoom*1.25)">＋</button>
      </div>
    </div>
    <BusinessLink ref="card"/>
    <div v-if="tab==='关系'" class="p-3 text-xs overflow-y-auto">
      <p class="px-2 mb-2 text-slate-500">{{entry.graph.center.title}}</p>
      <button v-for="line in lines" :key="line.key" class="block w-full text-left p-2 rounded-lg hover:bg-slate-50"
        @click="goToNode(line.b)">
        <span class="block text-slate-500">{{line.title}}</span>
        <strong class="block my-1">{{line.b.label}}</strong>
        <span>{{line.b.subtitle}}</span>
      </button>
      <p v-if="!lines.length" class="p-2 text-slate-500">暂无关联记录</p>
    </div>
    <div v-if="tab==='记录'" class="p-4 overflow-auto text-xs">
      <p v-if="!entry.timeline.length" class="text-slate-500">暂无办理记录</p>
      <div v-for="l in entry.timeline" :key="l.traceId" class="pl-3 pb-5 border-l relative">
        <i class="absolute top-1 -left-1 rounded-full bg-blue-600 h-2 w-2"></i>
        <time class="text-slate-400 tabular">{{new Date(l.time).toLocaleString()}}</time>
        <p class="my-1 leading-5"><BusinessText :text="l.detail" :names="directory"/></p>
        <BusinessLink :info="{title:l.type?name(l.type)+'记录':'办理记录',kind:'办理凭证',code:l.traceId,
          description:[l.operator,new Date(l.time).toLocaleString(),entry.graph.center.title].filter(Boolean).join(' · ')}"/>
      </div>
    </div>
  </section>
</template>
<script setup lang="ts">
import {ref,computed,onMounted,onBeforeUnmount,nextTick,watch} from 'vue'
import type {Entry,GraphNode} from '@/stores/workspace'
import BusinessLink from '@/components/BusinessLink.vue'
import BusinessText from '@/components/BusinessText.vue'
import {nodeInfo,entryNames,name,fragments} from '../business'
const card=ref<InstanceType<typeof BusinessLink>>()
const directory=computed(()=>entryNames(props.entry))
const props=defineProps<{entry:Entry;activeResource?:string}>()
const tabs=['白泽图','关系','记录']
const tab=ref(tabs[0]), full=ref(false), surface=ref<HTMLElement>()
const zoom=ref(1), dx=ref(0),dy=ref(0),width=ref(0),height=ref(0)
const selected=ref(''), hover=ref(''),focus=computed(()=>hover.value||selected.value)
const newOrder=ref('')
watch(()=>props.entry.graph.center.externalRefNo,(code,previous)=>{
  newOrder.value=code && !previous && code.startsWith('WO-') ? 'ORDER:'+code : ''
})
const reduced=matchMedia('(prefers-reduced-motion: reduce)').matches
const icons:Record<string,string>={
  center:'M10 2L19 18H1ZM10 8v4m0 3v.1',
  site:'M3 18V3h10v15M13 8h4v10M1 18h18M6 7h1m2 0h1m-4 4h1m2 0h1m-3 7v-3h3v3',
  rule:'M10 2l7 3v5q0 5-7 8-7-3-7-8V5ZM7 10l2 2 4-4',
  asset:'M2 6l8-4 8 4v8l-8 4-8-4ZM2 6l8 4 8-4m-8 4v8',
  todo:'M10 2a8 8 0 1 1 0 16 8 8 0 1 1 0-16 M10 5v5l3 2',
  experience:'M2 4q4-2 8 1 4-3 8-1v12q-4-2-8 1-4-3-8-1ZM10 5v12',
  order:'M4 2h12v16H4zM7 6h6M7 10h6M7 14h3'
}
type Point=GraphNode & {x:number;y:number}
const nodes=computed<Point[]>(()=>{
  const list=props.entry.graph.nodes.map(node=>{
    const label=nodeInfo(node).title
    const subtitle=fragments(node.subtitle||'',directory.value).map(p=>typeof p==='string'?p:p.title).join('')
    return {...node,label,subtitle}
  })
  const count=Math.max(1,list.length-1), cols=Math.max(1,Math.ceil((count-2)/2))
  return list.map((node,i)=>{
    if(i===0)return {...node,x:0,y:0}
    if(i===1)return {...node,x:0,y:-Math.max(146,cols*58+54)}
    if(i===2)return {...node,x:0,y:Math.max(146,cols*58+54)}
    const row=Math.floor((i-3)/2)
    return {...node,x:(i%2?-1:1)*(Math.abs(row-(cols-1)/2)<.5?148:116),y:(row-(cols-1)/2)*116}
  })
})

const lines=computed(()=>props.entry.graph.edges.flatMap(e=>{
  const a=nodes.value.find(n=>n.id===e.source), b=nodes.value.find(n=>n.id===e.target)
  if(!a||!b)return []
  return [{key:a.id+'→'+b.id,a,b,title:e.relation,d:'M'+a.x+' '+a.y+' Q'+(a.x+b.x)/2+' '+(a.y+b.y*.25)+' '+b.x+' '+b.y}]
}))
function highlight(a:Point,b:Point){
  return [a.id,b.id].includes(focus.value)||b.id===props.activeResource||
    (!!props.activeResource && b.id==='RULE-SAFE-01')
}
const short=(s:string)=>s.length>13?s.slice(0,12)+'…':s
let manual=false
function fit(){
  const x=Math.max(...nodes.value.map(n=>Math.abs(n.x)),1)+70
  const y=Math.max(...nodes.value.map(n=>Math.abs(n.y)),1)+60
  zoom.value=Math.max(.35,Math.min(width.value/(2*x),(height.value-50)/(2*y),full.value?1.55:1.08))
  dx.value=0;dy.value=-16;manual=false
}
function scale(value:number,x=0,y=0){
  manual=true
  const z=Math.max(.35,Math.min(3,value))
  dx.value=x+(dx.value-x)*z/zoom.value
  dy.value=y+(dy.value-y)*z/zoom.value
  zoom.value=z
}
function wheel(e:WheelEvent){
  const rect=surface.value!.getBoundingClientRect()
  scale(zoom.value*Math.exp(-e.deltaY*.002),e.clientX-rect.left-width.value/2,e.clientY-rect.top-height.value/2)
}
function locate(n:Point){
  manual=true;zoom.value=Math.max(1.25,zoom.value)
  dx.value=-n.x*zoom.value;dy.value=-n.y*zoom.value
}
async function goToNode(n:Point){
  tab.value='白泽图'
  selected.value=n.id
  await nextTick()
  surface.value?.focus()
  locate(n)
  await nextTick()
  const target=surface.value?.querySelectorAll('.node')[nodes.value.findIndex(p=>p.id===n.id)]
  if(target)showNode(n,target)
}
function keys(e:KeyboardEvent){
  const actions:Record<string,()=>void>={'0':fit,'+':()=>scale(zoom.value*1.25),'=':()=>scale(zoom.value*1.25),'-':()=>scale(zoom.value/1.25),
    ArrowLeft:()=>dx.value-=32,ArrowRight:()=>dx.value+=32,ArrowUp:()=>dy.value-=32,ArrowDown:()=>dy.value+=32}
  if(Object.prototype.hasOwnProperty.call(actions,e.key)){e.preventDefault();manual=true;actions[e.key]()}
}
const touches=new Map<number,{x:number;y:number}>()
let dragged=false
function showNode(n:Point,target:Element){
  selected.value=n.id
  const info=nodeInfo(n)
  const relation=lines.value.find(l=>l.b.id===n.id)?.title
  if(relation)info.kind+=' · '+relation
  card.value?.open(target,info)
}
function choose(n:Point,e:Event){
  if(e instanceof KeyboardEvent || !dragged)showNode(n,e.currentTarget as Element)
}
function down(e:PointerEvent){
  if(e.button!==0)return
  if(!touches.size)dragged=false
  touches.set(e.pointerId,{x:e.clientX,y:e.clientY})
  ;(e.target as Element).setPointerCapture(e.pointerId)
}
function up(e:PointerEvent){touches.delete(e.pointerId)}
function move(e:PointerEvent){
  const last=touches.get(e.pointerId)
  if(!last)return
  const other=Array.from(touches.values()).find(t=>t!==last)
  const x=e.clientX,y=e.clientY
  if(!dragged&&!other&&Math.hypot(x-last.x,y-last.y)<4)return
  manual=dragged=true
  if(other){
    const rect=surface.value!.getBoundingClientRect()
    const ratio=Math.hypot(x-other.x,y-other.y)/Math.max(1,Math.hypot(last.x-other.x,last.y-other.y))
    scale(zoom.value*ratio,other.x-rect.left-width.value/2,other.y-rect.top-height.value/2)
  } else {dx.value+=x-last.x;dy.value+=y-last.y}
  touches.set(e.pointerId,{x,y})
}
let previous=[1,0,0], wasManual=false
async function toggle(open:boolean){
  if(full.value===open)return
  if(open){previous=[zoom.value,dx.value,dy.value];wasManual=manual}
  full.value=open
  await nextTick()
  if(open){manual=false;fit();if(tab.value==='白泽图')surface.value?.focus()}
  else{[zoom.value,dx.value,dy.value]=previous;manual=wasManual}
}
const observer=new ResizeObserver(([e])=>{
  if(!e.contentRect.width)return
  width.value=e.contentRect.width;height.value=e.contentRect.height
  if(!manual)fit()
})
watch(()=>props.entry.graph.nodes.length,()=>{if(!manual)fit()})
onMounted(()=>observer.observe(surface.value!))
onBeforeUnmount(()=>observer.disconnect())
</script>
<style scoped>
.graph{display:flex;flex-direction:column;min-height:0;flex:1;overflow:hidden;background:white;border-radius:12px}
.graph.full{position:fixed;inset:12px;z-index:65;box-shadow:0 0 0 100vmax rgb(15 23 42/.42)}
header button{color:var(--bz-text-muted);font-weight:500}
header button.active{color:var(--bz-accent);border-bottom:2px solid}
.surface{position:relative;flex:1;min-height:0;background:radial-gradient(#dce3ef .9px,transparent 1px) 0 0/16px 16px,#fafcff;touch-action:none;user-select:none;cursor:grab}
.surface:active{cursor:grabbing}
.node{cursor:pointer;color:#475569;outline:none}
.badge{fill:white;stroke:#adbdd6;stroke-width:1.4}
.halo{fill:#dbeafe;stroke:#bfdbfe}
.node.chosen .badge,.node:focus-visible .badge{stroke:var(--bz-accent);stroke-width:2.5;fill:#eff6ff}
.node.center .badge{stroke:var(--bz-accent);fill:var(--bz-accent)}
.node.center{color:white}
text{text-anchor:middle;font-size:14px;fill:#334155;font-weight:600;paint-order:stroke;stroke:#fafcff;stroke-width:5;stroke-linejoin:round}
.center text,.chosen text{fill:var(--bz-accent)}
.relation{font-size:10px;fill:#64748b;font-weight:400}
.edge{fill:none;stroke:#bbcae1;stroke-width:1.5;transition:stroke .18s}
.lit .edge{stroke:var(--bz-accent);stroke-width:2.5}
.controls{position:absolute;bottom:12px;right:12px;gap:0;box-shadow:var(--bz-shadow-xs)}
.controls button{height:32px;min-width:32px;padding:0 6px}
.controls button:hover{color:var(--bz-accent)}
@media(prefers-reduced-motion:no-preference){
 .order-pulse{animation:flow .45s ease-in-out both}
 @keyframes flow{0%{offset-distance:0%;opacity:0}25%,80%{opacity:1}100%{offset-distance:100%;opacity:0}}
 .edge{stroke-dasharray:1;animation:trace .32s ease-out both}
 .reveal{animation:appear .24s .16s ease-out both}
 .center .reveal{animation-delay:0s}
}
@keyframes trace{from{stroke-dashoffset:1}to{stroke-dashoffset:0}}
@keyframes appear{from{opacity:0;transform:scale(.82)}to{opacity:1;transform:scale(1)}}
</style>

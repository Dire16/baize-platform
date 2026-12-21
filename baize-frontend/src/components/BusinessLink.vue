<template>
  <button v-if="info" type="button" class="business-link" aria-haspopup="dialog"
    @click.stop="open($event.currentTarget as Element,info)">{{label || info.title}}</button>
  <span ref="panel" popover="auto" class="business-panel" role="dialog" :aria-label="current?.title"
    @click.stop @keydown.esc.stop @toggle="onToggle">
    <template v-if="current">
      <button type="button" class="close" aria-label="关闭说明" autofocus @click="panel?.hidePopover()">×</button>
      <span class="kind">{{current.kind}}<span v-if="current.version"> · 第 {{current.version}} 版</span></span>
      <strong>{{current.title}}</strong>
      <span v-if="current.currentOnly" class="warning">仅供参考，原记录未保存版本，以下为现行内容。</span>
      <span class="body">{{current.description}}</span>
      <span v-if="current.source" class="source">出处 · {{current.source}}</span>
      <span v-if="current.code" class="identifier">
        <span>编号</span><code ref="code">{{current.code}}</code>
        <button type="button" @click="copy" aria-live="polite">{{copyText}}</button>
      </span>
    </template>
  </span>
</template>
<script setup lang="ts">
import {nextTick,ref,onBeforeUnmount} from 'vue'
import type {Info} from './business'
defineProps<{info?:Info;label?:string}>()
const panel=ref<HTMLElement>(),current=ref<Info>(),code=ref<HTMLElement>(),copyText=ref('复制')
let anchor:Element|undefined
function place(){
  const el=panel.value
  if(!el || !anchor?.isConnected){el?.hidePopover();return}
  const r=anchor.getBoundingClientRect(), w=el.offsetWidth, h=el.offsetHeight
  const top=r.bottom+h+20<=innerHeight?r.bottom+7:r.top-h-7
  el.style.left=Math.max(12,Math.min(innerWidth-w-12,r.left+r.width/2-w/2))+'px'
  el.style.top=Math.max(12,Math.min(innerHeight-h-12,top))+'px'
}
async function open(target:Element,info:Info){
  anchor=target
  current.value=info
  copyText.value='复制'
  await nextTick()
  panel.value?.showPopover()
  place()
}
function scroll(e:Event){if(!panel.value?.contains(e.target as Node))panel.value?.hidePopover()}
function detach(){
  window.removeEventListener('resize',place)
  document.removeEventListener('scroll',scroll,true)
}
function onToggle(){
  if(panel.value?.matches(':popover-open')){
    window.addEventListener('resize',place)
    document.addEventListener('scroll',scroll,true)
  }else{detach();current.value=undefined}
}
onBeforeUnmount(detach)
async function copy(){
  try{await navigator.clipboard.writeText(current.value!.code!);copyText.value='已复制'}
  catch{if(code.value)window.getSelection()?.selectAllChildren(code.value);copyText.value='已选中'}
}
defineExpose({open})
</script>
<style scoped>
.business-link{display:inline;color:#1859ae;text-decoration:underline dotted #7499c9;text-underline-offset:4px;text-align:inherit;white-space:normal;overflow-wrap:anywhere;font:inherit;cursor:pointer}
.business-link:hover,.business-link:focus-visible{color:#0e428e;text-decoration-style:solid}
.business-panel{position:fixed;inset:auto;margin:0;padding:16px;width:min(328px,100vw - 24px);max-height:calc(100dvh - 24px);overflow:auto;overscroll-behavior:contain;background:white;border:1px solid #d6e1f0;border-radius:14px;box-shadow:0 8px 36px #122f5626;white-space:normal;text-align:left;color:#334155;font:400 13px/1.65 system-ui,sans-serif;overflow-wrap:anywhere}
.business-panel span,.business-panel strong{display:block}
.business-panel strong{color:#102b4b;font-size:15px;margin:5px 20px 6px 0}
.business-panel .close{float:right;width:28px;height:28px;margin:-6px;color:#47617f;font-size:19px;line-height:1;border-radius:6px}
.business-panel button:hover{background:#eff6ff}
.business-panel .body{white-space:pre-line}
.business-panel .kind,.business-panel .kind span{display:inline;color:#225fae;font-size:12px}
.business-panel .warning{color:#92400e;margin-bottom:6px}
.business-panel .source{color:#64748b;margin-top:7px;font-size:12px}
.business-panel .identifier{display:flex;gap:8px;align-items:center;border-top:1px solid #e1e8f2;margin-top:12px;padding-top:10px;font-size:12px;color:#64748b}
.identifier code{flex:1;min-width:0;user-select:all;white-space:normal;line-height:1.5}
.identifier button{color:#1859ae}
</style>

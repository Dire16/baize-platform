<template>
  <div class="reply">
    <template v-for="(block,i) in blocks" :key="i">
      <pre v-if="block.type==='code'"><code>{{block.text}}</code></pre>
      <div v-else-if="block.type==='table'" class="scroll" tabindex="0">
        <table>
          <thead><tr><th v-for="(head,k) in block.headers" :key="k" scope="col"><Inline :value="head"/></th></tr></thead>
          <tbody>
            <tr v-for="(row,j) in block.rows" :key="j">
              <td v-for="(cell,k) in row" :key="k"><Inline :value="cell"/></td>
            </tr>
          </tbody>
        </table>
      </div>
      <component v-else-if="block.type==='list'" :is="block.ordered?'ol':'ul'" :start="block.start">
        <li v-for="(item,j) in block.items" :key="j"><Inline :value="item"/></li>
      </component>
      <h4 v-else-if="block.type==='heading'"><Inline :value="block.text"/></h4>
      <p v-else><Inline :value="block.text"/></p>
    </template>
  </div>
</template>
<script setup lang="ts">
import {computed,h} from 'vue'
import BusinessText from '../BusinessText.vue'
import type {Names} from '../business'

const props=defineProps<{text:string; names?:Names}>()
type Block =
  | {type:'code'|'heading'|'paragraph';text:string}
  | {type:'list';ordered:boolean;start?:number;items:string[]}
  | {type:'table';headers:string[];rows:string[][]}

// Only create known Vue nodes. Unrecognized markup, including HTML, remains plain text.
function Inline({value}:{value:string}){
  const business=(text:string)=>h(BusinessText,{text,names:props.names})
  return value.split(/(`[^`\n]+`|\*\*[^*\n]+\*\*)/g).map((part,i)=>{
    if(i%2===0)return business(part)
    if(part.startsWith('**'))return h('strong',business(part.slice(2,-2)))
    const inner=part.slice(1,-1)
    return /^[A-Z][A-Z0-9_-]+$/.test(inner)?business(inner):h('code',inner)
  })
}
function cells(line:string){
  return line.trim().replace(/^\||\|$/g,'').split('|').map(s=>s.trim())
}
const listItem=/^\s*(?:[-*+]|\d{1,6}\.)\s+(.+)$/
const blocks=computed(()=>{
  const lines=props.text.replace(/\r\n?/g,'\n').split('\n')
  const result:Block[]=[]
  for(let i=0;i<lines.length;){
    const line=lines[i++]
    if(!line.trim())continue
    if(/^\s*```/.test(line)){
      const content=[]
      while(i<lines.length&&!/^\s*```\s*$/.test(lines[i]))content.push(lines[i++])
      i++
      result.push({type:'code',text:content.join('\n')})
      continue
    }
    if(line.includes('|') && lines[i]?.includes('|')){
      const headers=cells(line), divider=cells(lines[i])
      if(headers.length>=2 && headers.length===divider.length && divider.every(v=>/^:?-{3,}:?$/.test(v))){
        i++
        const rows=[]
        while(i<lines.length && lines[i].includes('|')){
          const row=cells(lines[i])
          if(row.length!==headers.length)break
          rows.push(row)
          i++
        }
        result.push({type:'table',headers,rows})
        continue
      }
    }
    const heading=line.match(/^#{1,6}\s+(.+)$/)
    if(heading){result.push({type:'heading',text:heading[1]});continue}
    const first=listItem.exec(line)
    if(first){
      const ordered=/^\s*\d/.test(line)
      const items=[first[1]]
      while(i<lines.length && /^\s*\d/.test(lines[i])===ordered){
        const item=listItem.exec(lines[i])
        if(!item)break
        items.push(item[1])
        i++
      }
      result.push({type:'list',ordered,items,start:ordered?parseInt(line,10):undefined})
      continue
    }
    result.push({type:'paragraph',text:line})
  }
  return result
})
</script>
<style scoped>
.reply{line-height:1.65;overflow-wrap:anywhere;min-width:0}
.reply>*+*{margin-top:.5rem}
p,li{white-space:pre-wrap}
h4{font-weight:650}
ul,ol{padding-left:1.45rem}
ul{list-style:disc}
ol{list-style:decimal}
.scroll,pre{max-width:100%;overflow-x:auto;border-radius:8px;border:1px solid var(--bz-border)}
pre{white-space:pre;background:#f6f8fa;padding:.7rem}
table{width:100%;font-size:13px;border-collapse:collapse}
th,td{text-align:left;padding:.45rem .7rem;min-width:6rem;vertical-align:top}
th{background:#f3f6fa}
td{border-top:1px solid var(--bz-border)}
</style>

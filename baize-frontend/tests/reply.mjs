import assert from 'node:assert/strict'
import {createServer} from 'vite'
import {createSSRApp,h} from 'vue'
import {renderToString} from 'vue/server-renderer'

const vite=await createServer({server:{middlewareMode:true,hmr:false},appType:'custom'})
try {
  const {default:Reply}=await vite.ssrLoadModule('/src/components/workspace/ReplyText.vue')
  const names={'EMP_LI':{title:'李师傅',kind:'维修员',code:'EMP_LI',description:'城西'}}
  const text=['### 当前进度','- **EMP_LI**','- 粤A·88210','| 责任人 | 时间 |','|---|---|',
    '| EMP_LI | 09:30 |','```js','const x = "EMP_LI";','```','<img src=x onerror=alert(1)>'].join('\n')
  const html=await renderToString(createSSRApp({render:()=>h(Reply,{text,names})}))
  for(const tag of ['h4','ul','strong','table','td','pre'])assert.match(html,new RegExp('<'+tag+'[ >]'))
  assert.equal((html.match(/李师傅/g)||[]).length,2)
  assert.match(html,/business-link/)
  assert.match(html,/EMP_LI/)
  assert.match(html,/粤A·88210/)
  assert.match(html,/09:30/)
  assert.doesNotMatch(html,/<img/)
  assert.match(html,/&lt;img/)
  console.log('PASS structured reply, cards, code and escaped HTML')
} finally {
  await vite.close()
}

<template>
  <div class="settings bz-surface">
    <div v-if="!data" class="p-6 text-slate-500">{{notice||'正在读取配置…'}}
      <button v-if="notice" class="bz-btn-secondary px-3 h-8" @click="load">重新加载</button>
    </div>
    <template v-else>
      <aside>
        <div class="flex items-center justify-between px-2 py-3">
          <h3 class="font-semibold">模型服务</h3>
          <button class="bz-btn-ghost px-2 h-7 text-xs" :disabled="busy" @click="addProvider">＋ 添加服务</button>
        </div>
        <button v-for="(p,i) in data.providers" :key="p.id" class="provider" :class="{chosen:i===index}"
          :disabled="busy" @click="index=i;notice=''">
          <span class="flex items-center gap-2">
            <b class="font-medium truncate">{{p.name||'未命名服务'}}</b>
            <small v-if="p.models.some(m=>m.id===data?.defaultId)" class="text-blue-700 ml-auto">默认</small>
          </span>
          <span class="block mt-1 text-xs text-slate-500">
            {{p.models.length}} 个模型 · {{p.apiKey?'待保存':p.configured?'已配置密钥':'待配置密钥'}}
          </span>
        </button>
      </aside>

      <section v-if="provider" class="editor">
        <div class="heading">
          <div>
            <h3 class="text-[15px] font-semibold">服务配置</h3>
            <p class="text-xs text-slate-500 mt-1">使用 OpenAI 兼容的 Chat Completions 接口</p>
          </div>
          <button v-if="data.providers.length>1" class="bz-btn-ghost text-xs px-2 h-7" :disabled="busy" @click="removeProvider">移除服务</button>
        </div>
        <fieldset :disabled="busy" class="min-w-0">
          <div class="row">
            <label>服务名称<input v-model.trim="provider.name" maxlength="42" placeholder="例如 Kimi Code"></label>
            <label>请求地址 · Base URL<input v-model.trim="provider.baseUrl" placeholder="https://api.example.com/v1" spellcheck="false"></label>
          </div>
          <label class="mt-3 block">API Key
            <input :key="provider.id" type="password" autocomplete="new-password" v-model.trim="provider.apiKey"
              :placeholder="provider.configured?'已保存 · 留空保留原密钥，更换地址需重新输入':'输入服务商签发的密钥'">
          </label>
          <p class="text-xs text-slate-500 mt-2">密钥保存在后端本地。启用后，有业务权限的账号可通过白泽使用此服务及其额度。</p>
          <div class="heading mt-6 border-t pt-4">
            <h3 class="font-semibold">可用模型</h3>
            <button class="bz-btn-secondary px-3 h-7 text-xs" @click="provider.models.push(newModel())">＋ 添加模型</button>
          </div>
          <article v-for="m in provider.models" :key="m.id">
            <div class="flex items-center flex-wrap gap-x-4 gap-y-2 mb-3">
              <label class="check"><input type="checkbox" v-model="m.enabled">启用</label>
              <label class="check"><input type="radio" name="default" v-model="data.defaultId" :value="m.id" :disabled="!m.enabled">系统默认</label>
              <button class="ml-auto text-blue-700 text-xs disabled:text-slate-400" :disabled="!m.enabled||dirty||!provider.configured"
                :title="dirty?'请先保存配置':'仅发送一条简短测试消息'" @click="ping(m)">{{testing===m.id?'连接中…':'测试连接'}}</button>
              <button v-if="provider.models.length>1" class="text-xs text-slate-500" @click="removeModel(m)">移除</button>
            </div>
            <div class="row">
              <label>显示名称<input v-model.trim="m.name" maxlength="42" placeholder="模型名称"></label>
              <label>模型 ID<input v-model.trim="m.modelId" @change="syncLevels(m)" maxlength="150" spellcheck="false" placeholder="服务商提供的模型 ID"></label>
            </div>
            <div class="mt-4 text-xs text-slate-600">支持的思考强度</div>
            <div class="flex gap-x-3 gap-y-2 items-center flex-wrap mt-2">
              <label v-for="e in allowed(m)" :key="e" class="check" :title="e">
                <input type="checkbox" :value="e" v-model="m.efforts" @change="validateLevel(m)">{{levels[e]}}
              </label>
              <label v-if="m.efforts.length" class="flex items-center gap-2 ml-auto">默认
                <select v-model="m.defaultEffort" aria-label="默认思考强度">
                  <option value="">服务默认</option>
                  <option v-for="e in m.efforts" :value="e" :key="e">{{levels[e]}}</option>
                </select>
              </label>
            </div>
            <p v-if="!m.efforts.length" class="text-xs mt-2 text-slate-500">未选档位时，使用模型默认设置，不发送思考强度参数。</p>
          </article>
        </fieldset>
        <footer>
          <span class="text-xs mr-auto" role="status" :class="failed?'text-red-700':'text-slate-600'">
            {{notice || (!data.enabled?'后端模型总开关已关闭':dirty?'有未保存的修改':'配置已同步')}}
          </span>
          <button class="bz-btn-secondary h-8 px-3" :disabled="busy" @click="load">重新加载</button>
          <button class="bz-btn-primary h-8 px-4" :disabled="busy||!dirty" @click="save">保存配置</button>
        </footer>
      </section>
    </template>
  </div>
</template>
<script setup lang="ts">
import {ref,computed,onMounted,watch} from 'vue'
import {onBeforeRouteLeave} from 'vue-router'
import {useModels,levels,type Settings,type ModelSpec} from '@/stores/models'
import http,{extractErrorMessage,type ApiResponse} from '@/api/http'
const models=useModels()
const data=ref<Settings>()
const baseline=ref('')
const index=ref(0)
const provider=computed(()=>data.value?.providers[index.value])
const notice=ref(''),testing=ref('')
const failed=ref(false),busy=ref(false)
const dirty=computed(()=>!!data.value && JSON.stringify(data.value)!==baseline.value)
watch(data,()=>{notice.value='';failed.value=false},{deep:true,flush:'sync'})
const id=()=>Array.from(crypto.getRandomValues(new Uint8Array(12)),v=>v.toString(16).padStart(2,'0')).join('')
function newModel():ModelSpec{return {id:id(),name:'',modelId:'',efforts:[],defaultEffort:'',enabled:true}}
function addProvider(){
  if(!data.value)return
  data.value.providers.push({id:id(),name:'',baseUrl:'',configured:false,models:[newModel()]})
  index.value=data.value.providers.length-1
}
function removeModel(m:ModelSpec){
  if(provider.value && confirm('移除此模型？保存后生效。'))provider.value.models=provider.value.models.filter(v=>v.id!==m.id)
}
function removeProvider(){
  if(!data.value||!confirm('移除此服务及所属模型？保存后生效。'))return
  data.value.providers.splice(index.value,1)
  index.value=0
}
function allowed(m:ModelSpec){
  if(provider.value?.baseUrl.startsWith('https://api.kimi.com/coding')){
    if(m.modelId==='kimi-for-coding')return ['low','high','max']
    if(m.modelId==='kimi-for-coding-highspeed')return []
  }
  return Object.keys(levels)
}
function syncLevels(m:ModelSpec){
  m.efforts=m.efforts.filter(e=>allowed(m).includes(e))
  validateLevel(m)
}
function validateLevel(m:ModelSpec){if(!m.efforts.includes(m.defaultEffort))m.defaultEffort=''}
function accept(settings:Settings){
  baseline.value=JSON.stringify(settings)
  data.value=settings
  index.value=Math.min(index.value,settings.providers.length-1)
}
function canLeave(){return !busy.value && (!dirty.value||confirm('放弃未保存的模型配置？'))}
defineExpose({canLeave})
onBeforeRouteLeave(canLeave)
async function load(){
  if(!canLeave())return
  busy.value=true
  try{accept((await http.get<ApiResponse<Settings>>('/agent/llm/settings')).data.data)}
  catch(e){notice.value=extractErrorMessage(e);failed.value=true}
  finally{busy.value=false}
}
async function save(){
  if(!data.value)return
  busy.value=true
  try{
    const response=await http.put<ApiResponse<Settings>>('/agent/llm/settings',data.value)
    accept(response.data.data)
    await models.load(true)
    notice.value='已保存，模型列表已更新'
  }catch(e){notice.value=extractErrorMessage(e);failed.value=true}
  finally{busy.value=false}
}
async function ping(m:ModelSpec){
  busy.value=true
  testing.value=m.id
  try{
    const response=await http.post<ApiResponse<{success:boolean;elapsedMs:number;error:string}>>('/agent/llm/ping',
      {model:m.id,reasoningEffort:m.defaultEffort},{timeout:130000})
    const result=response.data.data
    failed.value=!result.success
    notice.value=result.success?m.name+' 连接成功 · '+result.elapsedMs+' ms':'连接失败 · '+result.error
  }catch(e){notice.value=extractErrorMessage(e);failed.value=true}
  finally{busy.value=false;testing.value=''}
}
onMounted(load)
</script>
<style scoped>
.settings{display:flex;min-height:0;flex:1;overflow:hidden;font-size:13px}
aside{width:224px;flex:none;border-right:1px solid var(--bz-border);padding:8px;overflow:auto}
.provider{display:block;text-align:left;padding:12px;width:100%;border-radius:8px;margin-bottom:4px}
.provider:hover{background:#f7f8fa}
.provider.chosen{background:var(--bz-accent-soft);color:var(--bz-accent)}
.editor{flex:1;min-width:0;overflow:auto;padding:20px 24px 0}
.heading,footer{display:flex;align-items:center;justify-content:space-between;gap:8px;margin-bottom:14px}
.row{display:grid;grid-template-columns:minmax(140px,1fr) minmax(180px,2fr);gap:14px}
label{font-size:12px;color:var(--bz-text-secondary);min-width:0}
.check{display:inline-flex;gap:5px;align-items:center}
input,select{accent-color:var(--bz-accent)}
input:not([type=checkbox],[type=radio]),select{border:1px solid var(--bz-border-strong);border-radius:8px;display:block;width:100%;margin-top:6px;height:34px;padding:0 10px;color:var(--bz-text-primary);font-size:13px;background:white}
input:focus,select:focus{outline:2px solid #dbeafe;border-color:var(--bz-accent)}
select{width:auto;height:28px;margin:0;font-size:12px}
article{padding:14px 16px;border:1px solid var(--bz-border);border-radius:10px;margin-bottom:14px}
footer{position:sticky;bottom:0;padding:14px 0;margin:0;background:white;border-top:1px solid var(--bz-border)}
footer button{flex:none}
@media(max-width:920px){.settings{flex-direction:column}aside{display:flex;gap:5px;width:100%;max-height:92px;border:0;border-bottom:1px solid var(--bz-border)}aside>*{min-width:150px;flex:none}.provider{width:175px}.editor{padding:14px 14px 0}.row{grid-template-columns:1fr}}
</style>

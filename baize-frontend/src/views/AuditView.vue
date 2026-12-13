<template>
 <div class="audit flex-1 flex flex-col min-h-0 gap-3" :key="auth.currentUser?.userCode">
  <header class="bz-surface px-4 pt-3 shrink-0">
   <div class="flex items-center justify-between gap-2">
    <h2 class="font-semibold text-base">审计复盘与集团监管中心</h2>
    <button class="bz-btn-secondary px-3 h-8 text-xs" @click="revision++">
     <svg viewBox="0 0 24 24" width="14" height="14" fill="none" stroke="currentColor" stroke-width="2"><path d="M20 11a8 8 0 1 0-2 7M20 4v7h-7"/></svg>刷新
    </button>
   </div>
   <nav class="flex gap-6 overflow-x-auto" aria-label="监管视图">
    <button v-for="(title,id) in tabs" :key="id" class="bz-tab-btn" :class="{active:tab===id}" :aria-current="tab===id?'page':undefined"
     @click="router.push({path:'/audit',query:{tab:id}})">{{title}}</button>
   </nav>
  </header>
  <AuditReplay v-if="tab==='replay'" :revision="revision" :target="String(route.query.instanceCode||'')"/>
  <AuditLedger v-else-if="tab==='ledger'" :revision="revision"/>
  <AuditMetrics v-else :revision="revision" :compare="tab==='compare'"/>
 </div>
</template>
<script setup lang="ts">
import {computed,ref} from 'vue'
import {useRoute,useRouter} from 'vue-router'
import {useAuthStore} from '@/stores/auth'
import AuditReplay from '@/components/audit/AuditReplay.vue'
import AuditLedger from '@/components/audit/AuditLedger.vue'
import AuditMetrics from '@/components/audit/AuditMetrics.vue'
const auth=useAuthStore(),route=useRoute(),router=useRouter(),revision=ref(0)
const tabs={replay:'决策复盘',ledger:'越权拦截与账本',time:'流程耗时 X 光',compare:'试点成效对比'}
const tab=computed(()=>Object.keys(tabs).includes(String(route.query.tab))?String(route.query.tab):'replay')
</script>
<style>
.audit{font-size:13px;color:var(--bz-text-primary);font-variant-numeric:tabular-nums}
.audit .work{flex:1;min-height:0;overflow:auto}
.audit .tools{display:flex;align-items:center;gap:8px;flex-wrap:wrap}
.audit .tools :is(select,input,button),.audit .btn{height:32px;padding:0 10px;font-size:12px;max-width:100%}
.audit .quiet,.audit small{font-size:12px;color:var(--bz-text-muted);font-weight:400}
.audit .link{color:var(--bz-accent);font-weight:500;font-size:12px}
.audit .blank{text-align:center;padding:48px 12px;color:var(--bz-text-muted)}
.audit .failure{font-size:13px;color:#b91c1c;padding:16px}
.audit .divider{border-bottom:1px solid var(--bz-border)}
.audit h3{font-size:15px;font-weight:600}
.audit h4{font-weight:600}
.audit .mark{font-size:12px;color:var(--bz-accent);background:var(--bz-accent-soft);padding:3px 7px;border-radius:6px;white-space:nowrap}
.audit .pager{display:flex;justify-content:space-between;align-items:center;gap:10px;padding:10px 14px;border-top:1px solid var(--bz-border);font-size:12px}
.audit button:disabled{opacity:.45;cursor:default}
.audit :focus-visible{outline:2px solid var(--bz-accent);outline-offset:-2px}
.audit table{width:100%;font-size:12px;text-align:left}
.audit th,.audit td{padding:12px;border-bottom:1px solid var(--bz-border)}
.audit th{background:var(--bz-bg-hover);font-weight:500;color:var(--bz-text-secondary)}
.audit td{vertical-align:top;overflow-wrap:anywhere}
.audit tbody tr:hover{background:var(--bz-bg-hover)}
.audit code{font-size:11px;color:var(--bz-text-muted);overflow-wrap:anywhere}
@media(max-width:767px){.audit header h2{font-size:14px}.audit nav{gap:16px}}
</style>

import { createRouter, createWebHistory } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/', redirect: '/workspace' },
    {
      path: '/workspace',
      name: 'workspace',
      component: () => import('@/views/WorkspaceView.vue'),
      meta: { menuCode: 'workspace', title: '智能协同工作台' }
    },
    {
      path: '/events',
      name: 'events',
      component: () => import('@/views/EventsView.vue'),
      meta: { menuCode: 'events', title: '事件与工单中心' }
    },
    {
      path: '/knowledge',
      name: 'knowledge',
      component: () => import('@/views/KnowledgeView.vue'),
      meta: { menuCode: 'knowledge', title: '知识库与规章 Rules' }
    },
    {
      path: '/audit',
      name: 'audit',
      component: () => import('@/views/AuditView.vue'),
      meta: { menuCode: 'audit', title: '审计复盘与监管' }
    },
    {
      path: '/extraction',
      name: 'extraction',
      component: () => import('@/views/ExtractionView.vue'),
      meta: { menuCode: 'extraction', title: '萃取工作台' }
    },
    {
      path: '/ontology',
      name: 'ontology',
      component: () => import('@/views/OntologyView.vue'),
      meta: { menuCode: 'ontology', title: '白泽图编排台' }
    },
    {
      path: '/governance',
      name: 'governance',
      component: () => import('@/views/GovernanceView.vue'),
      meta: { menuCode: 'governance', title: '权限治理与优化' }
    }
  ]
})

router.beforeEach((to) => {
  const auth = useAuthStore()
  const menuCode = to.meta.menuCode as string | undefined
  if (menuCode && auth.currentUser && !auth.hasMenu(menuCode)) {
    return '/workspace'
  }
  return true
})

export default router

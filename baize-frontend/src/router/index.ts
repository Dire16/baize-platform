import { createRouter, createWebHistory } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { registerUnauthorizedHandler } from '@/api/http'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/', redirect: '/workspace' },
    {
      path: '/login',
      name: 'login',
      component: () => import('@/views/LoginView.vue'),
      meta: { public: true, title: '登录 · 白泽平台' }
    },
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
      meta: { menuCode: 'ontology', title: '本体与能力编排' }
    },
    {
      path: '/iam',
      name: 'iam',
      component: () => import('@/views/IamView.vue'),
      meta: { menuCode: 'iam', title: '用户与角色管理' }
    },
    {
      path: '/governance',
      name: 'governance',
      component: () => import('@/views/GovernanceView.vue'),
      meta: { menuCode: 'governance', title: '权限治理与优化' }
    }
  ]
})

registerUnauthorizedHandler(() => {
  const auth = useAuthStore()
  auth.clearSessionLocal()
  const current = router.currentRoute.value
  if (current.path !== '/login') {
    router.replace({ path: '/login', query: { redirect: current.fullPath } })
  }
})

router.beforeEach(async (to) => {
  const auth = useAuthStore()
  if (!auth.sessionInitialized) {
    await auth.initSession()
  }

  const isPublic = Boolean(to.meta.public)
  if (!isPublic && !auth.isAuthenticated) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  if (to.path === '/login' && auth.isAuthenticated) {
    return '/workspace'
  }

  const menuCode = to.meta.menuCode as string | undefined
  if (menuCode && auth.currentUser && !auth.hasMenu(menuCode)) {
    return '/workspace'
  }
  return true
})

export default router

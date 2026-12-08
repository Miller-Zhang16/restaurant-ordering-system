import { createRouter, createWebHistory } from 'vue-router'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    {
      path: '/',
      name: 'user',
      component: () => import('../pages/UserMenuPage.vue'),
      meta: { title: '欢迎来到好美味' }
    },
    {
      path: '/admin',
      name: 'admin',
      component: () => import('../pages/AdminPage.vue'),
      meta: { title: '好美味后台管理系统' }
    },
    {
      path: '/admin/orders',
      name: 'admin-orders',
      component: () => import('../pages/AdminOrdersPage.vue'),
      meta: { title: '好美味 · 订单历史' }
    },
    {
      path: '/receipt/:orderId',
      name: 'receipt',
      component: () => import('../pages/ReceiptPage.vue'),
      meta: { title: '好美味 · 订单小票' }
    }
  ]
})

router.afterEach((to) => {
  document.title = to.meta.title || '欢迎来到好美味'
})

export default router

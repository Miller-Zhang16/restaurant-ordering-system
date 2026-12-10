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
      path: '/admin/kds',
      name: 'admin-kds',
      component: () => import('../pages/KdsPage.vue'),
      meta: { title: '好美味 · 后厨看板' }
    },
    {
      path: '/admin/members',
      name: 'admin-members',
      component: () => import('../pages/AdminMembersPage.vue'),
      meta: { title: '好美味 · 会员档案' }
    },
    {
      path: '/admin/users',
      name: 'admin-users',
      component: () => import('../pages/AdminUsersPage.vue'),
      meta: { title: '好美味 · 账号管理' }
    },
    {
      path: '/admin/coupons',
      name: 'admin-coupons',
      component: () => import('../pages/AdminCouponsPage.vue'),
      meta: { title: '好美味 · 优惠券管理' }
    },
    {
      path: '/admin/system',
      name: 'admin-system',
      component: () => import('../pages/AdminSystemPage.vue'),
      meta: { title: '好美味 · 系统维护' }
    },
    {
      path: '/admin/queue',
      name: 'admin-queue',
      component: () => import('../pages/AdminQueuePage.vue'),
      meta: { title: '好美味 · 排队叫号' }
    },
    {
      path: '/queue',
      name: 'queue',
      component: () => import('../pages/QueuePage.vue'),
      meta: { title: '好美味 · 排队取号' }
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

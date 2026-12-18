import { createRouter, createWebHistory } from 'vue-router'
import MainLayout from '../layout/MainLayout.vue'
import Home from '../views/Home.vue'
import Login from '../views/Login.vue'
import NotFound from '../views/NotFound.vue'
import { restoreSession } from '../api/auth'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    {
      path: '/',
      component: MainLayout,
      children: [
        { path: '', component: Home, meta: { title: '系统首页' } },
        {
          path: 'buildings',
          component: () => import('../views/building/BuildingView.vue'),
          meta: { title: '楼栋管理', requiresAuth: true, staffOnly: true }
        },
        {
          path: 'rooms',
          component: () => import('../views/room/RoomView.vue'),
          meta: { title: '房间管理', requiresAuth: true, staffOnly: true }
        },
        {
          path: 'repairs',
          component: () => import('../views/repair/RepairView.vue'),
          meta: { title: '报修管理', requiresAuth: true }
        },

        {
          path: 'accommodations',
          component: () => import('../views/accommodation/AccommodationView.vue'),
          meta: { title: '住宿管理', requiresAuth: true }
        },
        {
          path: 'visitors',
          component: () => import('../views/visitor/VisitorView.vue'),
          meta: { title: '访客管理', requiresAuth: true }
        }
      ]
    },
    { path: '/login', component: Login },
    { path: '/:pathMatch(.*)*', component: NotFound }
  ]
})

router.beforeEach(async to => {
  const user = await restoreSession()
  if (to.meta.requiresAuth && !user) return '/login'
  if (to.meta.staffOnly && !['ADMIN', 'DORM_MANAGER'].includes(user?.role)) return '/'
  if (to.path === '/login' && user) return '/'
})

export default router

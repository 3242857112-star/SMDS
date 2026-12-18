<script setup>
import { OfficeBuilding, House, Grid, User, Tools, Tickets, Menu, Close } from '@element-plus/icons-vue'
import { computed, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { csrfHeaders, currentUser, logout } from '../api/auth'

const router = useRouter()
const canManage = computed(() => ['ADMIN', 'DORM_MANAGER'].includes(currentUser.value?.role))
const leaving = ref(false)
const mobileNav = ref(false)
watch(() => router.currentRoute.value.path, () => { mobileNav.value = false })
watch(currentUser, user => {
  if (!user && router.currentRoute.value.meta.requiresAuth) void router.replace("/login")
})
const roles = { ADMIN: '管理员', DORM_MANAGER: '宿管员', STUDENT: '学生' }

async function leave() {
  if (leaving.value) return
  leaving.value = true
  try {
    await logout()
    await router.replace('/login')
  } catch {
    // The shared request client displays the server error.
  } finally {
    leaving.value = false
  }
}
</script>

<template>
  <div class="shell" @keydown.esc="mobileNav = false">
    <button v-if="mobileNav" class="mobile-scrim" type="button" aria-label="关闭导航" @click="mobileNav = false"></button>
    <aside id="smds-sidebar" class="sidebar" :class="{ 'sidebar-open': mobileNav }">
      <el-button class="mobile-close" :icon="Close" aria-label="关闭导航" @click="mobileNav = false" />
      <div class="brand">
        <span class="brand-mark" aria-hidden="true"><el-icon><OfficeBuilding /></el-icon></span>
        <strong>SMDS</strong>
      </div>
      <nav class="side-nav" aria-label="主导航">
        <router-link class="nav" to="/"><el-icon aria-hidden="true"><House /></el-icon>系统首页</router-link>
        <template v-if="currentUser">
          <span class="nav-group">宿舍资源</span>
          <router-link v-if="canManage" class="nav" to="/buildings"><el-icon aria-hidden="true"><OfficeBuilding /></el-icon>楼栋管理</router-link>
          <router-link v-if="canManage" class="nav" to="/rooms"><el-icon aria-hidden="true"><Grid /></el-icon>房间管理</router-link>
          <router-link class="nav" to="/accommodations"><el-icon aria-hidden="true"><User /></el-icon>住宿管理</router-link>
          <span class="nav-group">日常服务</span>
          <router-link class="nav" to="/repairs"><el-icon aria-hidden="true"><Tools /></el-icon>报修管理</router-link>
          <router-link class="nav" to="/visitors"><el-icon aria-hidden="true"><Tickets /></el-icon>访客管理</router-link>
        </template>
      </nav>
      <div v-if="currentUser" class="sidebar-user">
        <span class="sidebar-avatar" aria-hidden="true"><el-icon><User /></el-icon></span>
        <div><strong>{{ currentUser.name || roles[currentUser.role] }}</strong><span>{{ roles[currentUser.role] }}</span></div>
      </div>
    </aside>
    <div class="workspace">
      <header class="topbar">
        <div class="topbar-brand">
          <el-button class="mobile-toggle" :icon="Menu" aria-label="打开导航" :aria-expanded="mobileNav" aria-controls="smds-sidebar" @click="mobileNav = !mobileNav" />
          <span>宿舍管理工作台</span>
        </div>
        <span v-if="currentUser" class="user">
          <span class="user-role">{{ roles[currentUser.role] }}</span>
          <el-button link :loading="leaving" @click="leave">退出登录</el-button>
        </span>
        <router-link v-else to="/login">登录</router-link>
      </header>
      <main class="content">
        <router-view v-slot="{ Component, route }">
          <component v-if="route.path === '/visitors'" :is="Component"
                     :enabled="Boolean(currentUser)" :may-manage="canManage" :csrf-headers="csrfHeaders" />
          <component v-else-if="route.path === '/accommodations'" :is="Component" :can-manage="canManage" />
          <component v-else :is="Component" />
        </router-view>
      </main>
    </div>
  </div>
</template>

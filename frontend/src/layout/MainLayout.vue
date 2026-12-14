<script setup>
import { computed, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { csrfHeaders, currentUser, logout } from '../api/auth'

const router = useRouter()
const canManage = computed(() => ['ADMIN', 'DORM_MANAGER'].includes(currentUser.value?.role))
const leaving = ref(false)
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
  <div class="shell">
    <aside>
      <div class="brand">SMDS<span>高校宿舍综合管理系统</span></div>
      <router-link class="nav" to="/">系统首页</router-link>
      <template v-if="currentUser">
        <router-link class="nav" to="/buildings">楼栋管理</router-link>
        <router-link class="nav" to="/rooms">房间管理</router-link>
        <router-link class="nav" to="/repairs">报修管理</router-link>
        <router-link class="nav" to="/accommodations">住宿管理</router-link>
        <router-link class="nav" to="/visitors">访客管理</router-link>
      </template>
    </aside>
    <div class="workspace">
      <header>
        <span>宿舍管理工作台</span>
        <span v-if="currentUser" class="user">
          {{ roles[currentUser.role] }}
          <el-button link :loading="leaving" @click="leave">退出登录</el-button>
        </span>
        <router-link v-else to="/login">登录</router-link>
      </header>
      <main>
        <router-view v-slot="{ Component, route }">
          <el-breadcrumb>
            <el-breadcrumb-item>工作台</el-breadcrumb-item>
            <el-breadcrumb-item>{{ route.meta.title }}</el-breadcrumb-item>
          </el-breadcrumb>
          <component v-if="route.path === '/visitors'" :is="Component"
                     :enabled="Boolean(currentUser)" :may-manage="canManage" :csrf-headers="csrfHeaders" />
          <component v-else-if="route.path === '/accommodations'" :is="Component" :can-manage="canManage" />
          <component v-else :is="Component" />
        </router-view>
      </main>
    </div>
  </div>
</template>

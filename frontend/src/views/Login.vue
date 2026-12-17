<script setup>
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { login } from '../api/auth'

const router = useRouter()
const form = reactive({ username: '', password: '' })
const busy = ref(false)

async function submit() {
  if (busy.value || !form.username.trim() || !form.password) return
  busy.value = true
  try {
    await login({ username: form.username.trim(), password: form.password })
    await router.replace('/')
  } catch {
    // The shared request client displays the server error.
  } finally {
    form.password = ''
    busy.value = false
  }
}
</script>

<template>
  <div class="login">
    <section class="page">
      <span class="brand-mark" aria-hidden="true">S</span>
      <h1>登录 SMDS</h1>
      <p>高校宿舍综合管理系统</p>
      <el-form label-position="top" @submit.prevent="submit">
        <el-form-item label="账号">
          <el-input v-model="form.username" autocomplete="username" maxlength="64" />
        </el-form-item>
        <el-form-item label="密码">
          <el-input v-model="form.password" type="password" show-password autocomplete="current-password" />
        </el-form-item>
        <el-button type="primary" native-type="submit" :loading="busy">登录</el-button>
      </el-form>
    </section>
  </div>
</template>

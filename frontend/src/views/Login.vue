<script setup>
import {reactive} from 'vue'
const form=reactive({username:'',password:''})
</script>
<template><div class="login"><section class="page"><div class="eyebrow">DORMITORY</div><h1>欢迎登录</h1><p>高校宿舍综合管理系统</p><el-form label-position="top" @submit.prevent><el-form-item label="账号"><el-input v-model="form.username" autocomplete="username" /></el-form-item><el-form-item label="密码"><el-input v-model="form.password" type="password" show-password autocomplete="current-password" /></el-form-item><el-button type="primary" disabled>登录功能待开发</el-button></el-form><p class="muted">此页面为界面框架，尚未接入认证服务。</p><router-link to="/">返回首页</router-link></section></div></template>
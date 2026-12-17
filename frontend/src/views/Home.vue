<script setup>
import {ref,onMounted} from 'vue'
import {getHealth} from '../api/health'
import PageContainer from '../components/PageContainer.vue'
const status=ref('尚未检查'),loading=ref(false)
async function check(){loading.value=true;try{const r=await getHealth();status.value=r.code===200 && r.data?.status==='UP'?'UP · 基础服务运行正常':'响应异常'}catch{status.value='无法连接后端'}finally{loading.value=false}}
onMounted(check)
</script>
<template>
  <PageContainer class="home-panel">
    <h1>高校宿舍综合管理系统</h1>
    <div class="home-health">
      <h2>基础服务状态</h2>
      <div class="status">
        <span>{{status}}</span>
        <el-button :loading="loading" @click="check">检查服务</el-button>
      </div>
      <p class="muted">此检查仅确认后端基础服务可用，不代表数据库已连接。</p>
    </div>
  </PageContainer>
</template>
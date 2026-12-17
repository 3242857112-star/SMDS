<script setup>
import { Search } from '@element-plus/icons-vue'
</script>

<template>
  <div class="filter-empty" role="status">
    <span class="filter-empty-icon" aria-hidden="true"><el-icon><Search /></el-icon></span>
    <strong>暂无匹配记录</strong>
    <span>可以调整筛选条件后重新查询。</span>
  </div>
</template>

<style scoped>
.filter-empty { display: grid; justify-items: center; gap: 6px; padding: 26px 12px; color: var(--muted); line-height: 1.5; font-size: 13px; text-align: center; }
.filter-empty strong { color: var(--ink); font-size: 14px; }
.filter-empty-icon { display: grid; place-items: center; width: 34px; height: 34px; border-radius: 8px; background: var(--mint); color: var(--ink); font-size: 17px; }
</style>

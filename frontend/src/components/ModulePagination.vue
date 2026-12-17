<script setup>
import zhCn from 'element-plus/es/locale/lang/zh-cn'

defineProps({
  currentPage: { type: Number, required: true },
  pageSize: { type: Number, required: true },
  total: { type: Number, required: true },
  disabled: Boolean
})

defineEmits(['update:currentPage', 'current-change'])
</script>

<template>
  <nav class="module-pagination" aria-label="列表分页">
    <p class="pagination-summary">共 <strong>{{ total }}</strong> 条</p>
    <el-config-provider :locale="zhCn">
      <el-pagination
        :current-page="currentPage"
        :page-size="pageSize"
        :total="total"
        :disabled="disabled"
        :pager-count="5"
        layout="prev, pager, next, jumper"
        background
        @update:current-page="$emit('update:currentPage', $event)"
        @current-change="$emit('current-change', $event)"
      />
    </el-config-provider>
  </nav>
</template>

<style scoped>
.module-pagination {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  align-items: center;
  gap: 10px 16px;
  min-height: 62px;
  margin-top: 12px;
  padding: 11px 16px;
  border: 1px solid var(--line);
  border-radius: var(--panel-radius);
  background: var(--mint);
}
.pagination-summary {
  margin: 0;
  color: var(--ink);
  white-space: nowrap;
}
.pagination-summary strong { font-size: 17px; font-variant-numeric: tabular-nums; }
.module-pagination :deep(.el-pagination) {
  display: flex;
  flex-wrap: wrap;
  gap: 7px;
  --el-pagination-button-width: 36px;
  --el-pagination-button-height: 36px;
  --el-pagination-hover-color: var(--ink);
}
.module-pagination :deep(.el-pager) { gap: 5px; }
.module-pagination :deep(:is(.btn-prev, .btn-next, .el-pager li)) {
  margin: 0;
  border: 1px solid var(--line);
  border-radius: var(--radius);
  background: var(--surface);
}
.module-pagination :deep(.el-pager li.is-active) {
  color: var(--ink);
  border-color: var(--pink);
  background: var(--pink);
  font-weight: 750;
}
.module-pagination :deep(:is(.btn-prev, .btn-next):disabled) { color: var(--muted); opacity: .65; }
.module-pagination :deep(.el-pagination__jump) { margin-inline-start: 6px; }
.module-pagination :deep(.el-pagination__editor) { width: 48px; }
@media (max-width: 520px) {
  .module-pagination { padding-inline: 10px; }
  .module-pagination :deep(.el-pagination__jump) { margin-inline-start: 0; }
}
</style>

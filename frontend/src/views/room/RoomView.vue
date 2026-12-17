<script setup>
import FilterEmpty from '../../components/FilterEmpty.vue'
import ModulePagination from '../../components/ModulePagination.vue'
import { Plus, Search, EditPen, View, Delete, MoreFilled } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { readOne, removeOne } from '../../api/room'
const showDetail = ref(false)
const info = ref(null)
async function inspectRow(row) {
  try {
    const { data } = await readOne(row.id)
    info.value = { ...row, ...Object.fromEntries(Object.entries(data).filter(([, v]) => v != null)) }
    showDetail.value = true
  } catch { /* 请求层提示 */ }
}

import { onMounted, reactive, ref } from 'vue'
import { currentUser } from '../../api/auth'
import { list, save, status } from '../../api/room'

const rows = ref([])
const page = ref(1)
const total = ref(0)
const busy = ref(false)
const editing = ref(false)
const building = ref('')
const empty = () => ({ id: null, buildingId: '', roomNo: '', floorNo: 1, roomType: 'STANDARD', capacity: 4 })
const form = reactive(empty())
const states = { AVAILABLE: '可用', MAINTENANCE: '维护中', DISABLED: '停用' }

async function refresh() {
  busy.value = true
  try {
    const { data } = await list({ pageNum: page.value, buildingId: building.value || undefined })
    rows.value = data.records
    total.value = data.total
  } catch {
    rows.value = []
    total.value = 0
  } finally {
    busy.value = false
  }
}

function edit(row) {
  Object.assign(form, row ?? empty())
  editing.value = true
}

async function submit() {
  busy.value = true
  try {
    const { id, buildingId, roomNo, floorNo, roomType, capacity } = form
    await save(id, { buildingId, room: { roomNo, floorNo, roomType, capacity } })
    ElMessage.success('保存成功')
    editing.value = false
    await refresh()
  } catch {
    // The request client reports the error.
  } finally {
    busy.value = false
  }
}

async function change(id, next) {
  try {
    await ElMessageBox.confirm('确认将房间改为“' + states[next] + '”？' + (next === 'DISABLED' ? '待访预约将同步取消。' : ''), '状态变更')
    await status(id, next)
    ElMessage.success('房间状态已更新')
    await refresh()
  } catch {
    // The request client reports the error.
  }
}

async function removeRow(row) {
  try {
    await ElMessageBox.confirm('确认逻辑删除“' + (row.roomNo || row.code) + '”？记录将保留并标记为停用，待访预约将同步取消。', '删除确认', { type: 'warning' })
    await removeOne(row.id)
    ElMessage.success('已逻辑删除，历史记录已保留')
    await refresh()
  } catch { /* 取消或请求层提示 */ }
}

function search() { page.value = 1; return refresh() }

onMounted(refresh)
</script>

<template>
  <section class="module-page room-page">
    <div class="module-title">
      <h1>房间管理</h1>
      <el-button v-if="['ADMIN','DORM_MANAGER'].includes(currentUser?.role)" type="primary" :icon="Plus" @click="edit()">新增房间</el-button>
    </div>
    <el-form inline @submit.prevent="search">
      <el-form-item label="楼栋 ID"><el-input v-model.trim="building" clearable inputmode="numeric" placeholder="输入楼栋 ID" /></el-form-item>
      <el-button native-type="submit" :icon="Search">查询</el-button>
    </el-form>
    <div class="room-directory">
      <el-table empty-text="暂无匹配记录" v-loading="busy" :data="rows">
        <template #empty><FilterEmpty /></template>
        <el-table-column prop="buildingName" label="楼栋" min-width="145" show-overflow-tooltip />
        <el-table-column prop="roomNo" label="房间号" width="108" show-overflow-tooltip />
        <el-table-column prop="floorNo" label="楼层" min-width="76" align="center" />
        <el-table-column prop="capacity" label="容量" min-width="76" align="center" />
        <el-table-column prop="occupiedCount" label="在住人数" min-width="96" align="center" />
        <el-table-column label="状态" min-width="112" align="center"><template #default="{ row }"><span class="state-tag" :data-state="row.status">{{ states[row.status] }}</span></template></el-table-column>
        <el-table-column label="操作" width="238" align="center">
          <template #default="{ row }">
            <div class="table-actions">
              <el-button :icon="View" @click="inspectRow(row)">详情</el-button>
              <template v-if="['ADMIN','DORM_MANAGER'].includes(currentUser?.role)">
                <el-button :icon="EditPen" @click="edit(row)">编辑</el-button>
                <el-dropdown trigger="click" @command="next => next === 'remove' ? removeRow(row) : change(row.id, next)">
                  <el-button :icon="MoreFilled" aria-label="更多操作">更多</el-button>
                  <template #dropdown>
                    <el-dropdown-menu>
                      <el-dropdown-item disabled>变更状态</el-dropdown-item>
                      <el-dropdown-item v-for="(label, next) in states" :key="next" :command="next"
                                        :disabled="next === row.status">{{ label }}</el-dropdown-item>
                      <el-dropdown-item v-if="row.status !== 'DISABLED'" divided command="remove" :icon="Delete" class="action-caution">逻辑删除</el-dropdown-item>
                    </el-dropdown-menu>
                  </template>
                </el-dropdown>
              </template>
            </div>
          </template>
        </el-table-column>
      </el-table>
    </div>
    <ModulePagination v-model:current-page="page" :total="total" :page-size="10" @current-change="refresh" />
    <el-dialog v-model="showDetail" title="房间详情" width="min(560px, 94vw)">
      <div v-if="info" class="room-detail">
        <div class="room-detail-hero">
          <div><p>{{ info.buildingName ?? '—' }}</p><h2>{{ info.roomNo ?? '—' }}<span> 室</span></h2></div>
          <span class="state-tag" :data-state="info.status">{{ states[info.status] ?? '—' }}</span>
        </div>
        <dl class="room-detail-metrics">
          <div><dt>容量</dt><dd>{{ info.capacity ?? '—' }} <small>人</small></dd></div>
          <div><dt>在住人数</dt><dd>{{ info.occupiedCount ?? '—' }} <small>人</small></dd></div>
        </dl>
        <h3>基本信息</h3>
        <dl class="room-detail-fields">
          <div><dt>楼层</dt><dd>{{ info.floorNo ?? '—' }}</dd></div>
          <div><dt>房间类型</dt><dd>{{ { STANDARD: '标准', ACCESSIBLE: '无障碍' }[info.roomType] ?? '—' }}</dd></div>
          <div><dt>房间 ID</dt><dd>{{ info.id ?? '—' }}</dd></div>
          <div><dt>楼栋 ID</dt><dd>{{ info.buildingId ?? '—' }}</dd></div>
          <div><dt>更新时间</dt><dd>{{ info.updatedAt ? String(info.updatedAt).replace('T', ' ').slice(0, 19) : '—' }}</dd></div>
        </dl>
      </div>
    </el-dialog>
    <el-dialog v-model="editing" :title="form.id ? '编辑房间' : '新增房间'" width="min(480px, 94vw)">
      <el-form class="room-editor" label-position="top" @submit.prevent="submit">
        <h3>位置与编号</h3>
        <el-form-item v-if="!form.id" label="楼栋 ID"><el-input v-model.trim="form.buildingId" inputmode="numeric" /></el-form-item>
        <el-form-item label="房间号"><el-input v-model.trim="form.roomNo" maxlength="20" /></el-form-item>
        <el-form-item label="楼层"><el-input-number v-model="form.floorNo" :min="-5" :max="100" :precision="0" /></el-form-item>
        <h3>类型与容量</h3>
        <el-form-item label="房间类型">
          <el-select v-model="form.roomType">
            <el-option value="STANDARD" label="标准" />
            <el-option value="ACCESSIBLE" label="无障碍" />
          </el-select>
        </el-form-item>
        <el-form-item label="容量"><el-input-number v-model="form.capacity" :min="1" :max="16" :precision="0" /></el-form-item>
        <div class="room-editor-actions"><el-button native-type="button" :disabled="busy" @click="editing = false">取消</el-button><el-button native-type="submit" type="primary" :loading="busy">保存</el-button></div>
      </el-form>
    </el-dialog>
  </section>
</template>


<style scoped>
.room-directory {
  border: 1px solid var(--line);
  border-radius: var(--panel-radius);
  overflow: hidden;
  background: var(--surface);
}
.room-directory :deep(.el-table__cell) { padding-block: 8px; }
.room-directory :deep(.el-table__row td:nth-child(2)) { font-weight: 650; }
@media (max-width: 530px) {
  .room-toolbar > .el-button--primary { margin-inline-start: 0; }
}


.room-detail-hero { display: flex; justify-content: space-between; align-items: flex-start; gap: 14px; padding: 16px 18px; border-radius: var(--radius); background: var(--mint); }
.room-detail-hero p { margin: 0; overflow-wrap: anywhere; }
.room-detail-hero h2 { font-size: 30px; overflow-wrap: anywhere; }
.room-detail-hero h2 span, .room-detail-metrics small { font-size: 13px; color: var(--muted); }
.room-detail-metrics, .room-detail-fields { display: grid; grid-template-columns: repeat(2,minmax(0,1fr)); margin: 0; }
.room-detail-metrics > div { padding: 14px 12px; }
.room-detail-metrics > div + div { border-left: 1px solid var(--line); }
.room-detail-metrics dd { font-size: 24px; font-weight: 700; }
.room-detail dt { margin-bottom: 4px; color: var(--muted); font-size: 12px; }
.room-detail dd { margin: 0; overflow-wrap: anywhere; }
.room-detail-fields { gap: 12px; border-top: 1px solid var(--line); padding-top: 12px; }
.room-detail h3, .room-editor h3 { margin: 12px 0 6px; font-size: 14px; }
.room-editor h3 { grid-column: 1/-1; }
.room-editor :deep(.el-input-number) { width: 100%; }
.room-editor :deep(.el-select__wrapper) { min-height: var(--control-height); }

.room-directory :deep(.el-table__row td:nth-child(n+3):nth-child(-n+5)) {
  font-variant-numeric: tabular-nums;
}
</style>

<script setup>
import FilterEmpty from '../../components/FilterEmpty.vue'
import { Plus, Tickets, View, Switch, CircleClose } from '@element-plus/icons-vue'
import ModulePagination from '../../components/ModulePagination.vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { readOne } from '../../api/accommodation'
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
import {
  checkIn, checkOut, listAccommodations, listAccommodationLogs, transfer
} from '../../api/accommodation'

defineProps({ canManage: Boolean })

const rows = ref([])
const total = ref(0)
const page = ref(1)
const filters = reactive({ studentId: '', buildingId: '', status: '' })
const pageSize = 20
const loading = ref(false)
const error = ref('')
const dialog = ref(false)
const saving = ref(false)
const mode = ref('')
const selected = ref(null)
const logs = ref([])
const logsOpen = ref(false)
const logsLoading = ref(false)
const form = reactive({ studentId: null, roomId: null, bedNo: 1, reason: '' })
const statuses = { ACTIVE: '在住', CHECKED_OUT: '已退宿', TRANSFERRED: '已迁出' }
const actions = { CHECK_IN: '入住', CHECK_OUT: '退宿', TRANSFER: '调宿或换床' }
const titles = { in: '办理入住', out: '办理退宿', transfer: '调宿或换床' }

async function refresh() {
  loading.value = true
  error.value = ''
  try {
    const { data } = await listAccommodations({ pageNum: page.value, pageSize,
      studentId: filters.studentId || undefined, buildingId: filters.buildingId || undefined,
      status: filters.status || undefined })
    rows.value = data.records
    total.value = data.total
  } catch {
    rows.value = []
    total.value = 0
    error.value = '住宿记录加载失败'
  } finally {
    loading.value = false
  }
}

function openDialog(action, row = null) {
  mode.value = action
  selected.value = row
  Object.assign(form, {
    studentId: row?.studentId ?? null, roomId: row?.roomId ?? null, bedNo: row?.bedNo ?? 1, reason: ''
  })
  dialog.value = true
}

async function submit() {
  if (saving.value || !form.reason.trim()) return
  saving.value = true
  const reason = form.reason.trim()
  const destination = { roomId: form.roomId, bedNo: form.bedNo, reason }
  try {
    await ElMessageBox.confirm('确认' + titles[mode.value] + '？', '住宿变更')
    if (mode.value === 'in') await checkIn({ ...destination, studentId: form.studentId })
    else if (mode.value === 'out') await checkOut(selected.value.id, { reason })
    else await transfer(selected.value.id, destination)
    dialog.value = false
    ElMessage.success('住宿办理成功')
    await refresh()
  } catch {
    // The shared request client presents the API error.
  } finally {
    saving.value = false
  }
}

async function showLogs(row) {
  logs.value = []
  logsOpen.value = true
  logsLoading.value = true
  try {
    const { data } = await listAccommodationLogs(row.id)
    logs.value = data
  } catch {
    // The shared request client presents the API error.
  } finally {
    logsLoading.value = false
  }
}

function search() {
  page.value = 1
  return refresh()
}

onMounted(refresh)
</script>

<template>
  <section class="module-page">
    <div class="module-title">
      <h1>住宿管理</h1>
      <el-button v-if="canManage" type="primary" @click="openDialog('in')" :icon="Plus">办理入住</el-button>
    </div>
    <el-form inline @submit.prevent="search">
      <el-form-item label="学生 ID"><el-input v-model.trim="filters.studentId" inputmode="numeric" maxlength="19" clearable /></el-form-item>
      <el-form-item label="楼栋 ID"><el-input v-model.trim="filters.buildingId" inputmode="numeric" maxlength="19" clearable /></el-form-item>
      <el-form-item label="住宿状态">
        <el-select v-model="filters.status" clearable placeholder="全部状态">
          <el-option v-for="(label, value) in statuses" :key="value" :label="label" :value="value" />
        </el-select>
      </el-form-item>
      <el-button native-type="submit">查询</el-button>
    </el-form>
    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <el-table empty-text="暂无匹配记录" v-loading="loading" :data="rows" row-key="id">
      <template #empty><FilterEmpty /></template>
      <el-table-column label="学生 / 学号" min-width="185">
        <template #default="{ row }">
          <strong class="record-primary" :title="row.studentName">{{ row.studentName ?? '—' }}</strong>
          <span class="record-secondary" :title="row.studentNumber">{{ row.studentNumber ?? '—' }}</span>
        </template>
      </el-table-column>
      <el-table-column label="楼栋 / 房号" min-width="185">
        <template #default="{ row }">
          <strong class="record-primary" :title="row.buildingName">{{ row.buildingName ?? '—' }}</strong>
          <span class="record-secondary" :title="row.roomNo">{{ row.roomNo ?? '—' }}</span>
        </template>
      </el-table-column>
      <el-table-column prop="bedNo" label="床号" width="68" align="center" />
      <el-table-column label="状态">
        <template #default="{ row }"><span class="state-tag" :data-state="row.status">{{ statuses[row.status] }}</span></template>
      </el-table-column>
      <el-table-column prop="checkInAt" label="入住时间" min-width="185" show-overflow-tooltip />
      <el-table-column prop="checkOutAt" label="迁出时间" min-width="185" show-overflow-tooltip />
      <el-table-column label="操作" width="340" align="center">
        <template #default="{ row }">
          <div class="table-actions">
          <el-button :icon="Tickets" @click="showLogs(row)">日志</el-button>
          <el-button :icon="View" @click="inspectRow(row)">详情</el-button>
          <template v-if="canManage && row.status === 'ACTIVE'">
            <el-button :icon="Switch" @click="openDialog('transfer', row)">调宿或换床</el-button>
            <el-button :icon="CircleClose" class="action-caution" @click="openDialog('out', row)">退宿</el-button>
          </template>
          </div>
        </template>
      </el-table-column>
    </el-table>
    <el-dialog v-model="showDetail" title="住宿详情" width="min(560px, 94vw)">
      <el-descriptions v-if="info" border :column="1">
        <el-descriptions-item label="记录ID">{{ info.id ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="学生ID">{{ info.studentId ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="学生">{{ info.studentName ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="房间ID">{{ info.roomId ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="楼栋">{{ info.buildingName ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="房号">{{ info.roomNo ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="床位">{{ info.bedNo ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="入住">{{ info.checkInAt ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="迁出">{{ info.checkOutAt ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="状态">{{ info.status ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="经办人ID">{{ info.operatorId ?? '—' }}</el-descriptions-item>
      </el-descriptions>
    </el-dialog>
    <ModulePagination v-model:current-page="page" :page-size="pageSize" :total="total" @current-change="refresh" />

    <el-dialog v-model="dialog" :title="titles[mode]" :close-on-click-modal="!saving">
      <el-form label-position="top" @submit.prevent="submit">
        <el-form-item v-if="mode === 'in'" label="学生 ID">
          <el-input v-model.trim="form.studentId" inputmode="numeric" maxlength="19" />
        </el-form-item>
        <template v-if="mode !== 'out'">
          <el-form-item label="目标房间 ID">
            <el-input v-model.trim="form.roomId" inputmode="numeric" maxlength="19" />
          </el-form-item>
          <el-form-item label="目标床号">
            <el-input-number v-model="form.bedNo" :min="1" :max="16" :precision="0" />
          </el-form-item>
        </template>
        <el-form-item label="办理原因">
          <el-input v-model="form.reason" type="textarea" maxlength="255" show-word-limit />
        </el-form-item>
        <el-button native-type="submit" type="primary" :loading="saving"
                   :disabled="!form.reason.trim() || (mode === 'in' && !form.studentId) ||
                     (mode !== 'out' && (!form.roomId || !form.bedNo))">确认办理</el-button>
      </el-form>
    </el-dialog>

    <el-dialog v-model="logsOpen" title="住宿日志" width="min(760px, 95vw)">
      <el-table empty-text="暂无匹配记录" v-loading="logsLoading" :data="logs">
        <el-table-column label="动作">
          <template #default="{ row }">{{ actions[row.action] }}</template>
        </el-table-column>
        <el-table-column prop="operatedAt" label="操作时间" min-width="165" />
        <el-table-column prop="operatorId" label="操作人 ID" />
        <el-table-column prop="reason" label="原因" />
      </el-table>
    </el-dialog>
  </section>
</template>


<style scoped>
.module-title {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 16px;
}
.record-primary, .record-secondary {
  display: block;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
.record-primary { color: var(--ink); font-weight: 600; }
.record-secondary {
  margin-top: 1px;
  color: var(--muted);
  font-size: 12px;
  font-variant-numeric: tabular-nums;
}
</style>

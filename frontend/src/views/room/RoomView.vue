<script setup>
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
  <section class="module-page">
    <h1>房间管理</h1>
    <el-form inline @submit.prevent="search">
      <el-form-item label="楼栋 ID"><el-input v-model.trim="building" clearable inputmode="numeric" /></el-form-item>
      <el-button native-type="submit">查询</el-button>
      <el-button v-if="['ADMIN','DORM_MANAGER'].includes(currentUser?.role)" type="primary" @click="edit()">新增房间</el-button>
    </el-form>
    <el-table empty-text="暂无匹配记录" v-loading="busy" :data="rows">
      <el-table-column prop="buildingName" label="楼栋" />
      <el-table-column prop="roomNo" label="房间号" />
      <el-table-column prop="floorNo" label="楼层" />
      <el-table-column prop="capacity" label="容量" />
      <el-table-column prop="occupiedCount" label="在住人数" />
      <el-table-column label="状态"><template #default="{ row }"><span class="state-tag" :data-state="row.status">{{ states[row.status] }}</span></template></el-table-column>
      <el-table-column label="查看" width="75">
        <template #default="{ row }"><el-button link type="primary" @click="inspectRow(row)">详情</el-button></template>
      </el-table-column>
      <el-table-column v-if="['ADMIN','DORM_MANAGER'].includes(currentUser?.role)" label="操作" min-width="230">
        <template #default="{ row }">
          <el-button link @click="edit(row)">编辑</el-button>
            <el-button v-if="row.status !== 'DISABLED'" link type="danger" @click="removeRow(row)">逻辑删除</el-button>
          <el-dropdown @command="next => change(row.id, next)">
            <el-button link>变更状态</el-button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item v-for="(label, next) in states" :key="next" :command="next"
                                  :disabled="next === row.status">{{ label }}</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </template>
      </el-table-column>
    </el-table>
    <el-dialog v-model="showDetail" title="房间详情" width="min(560px, 94vw)">
      <el-descriptions v-if="info" border :column="1">
        <el-descriptions-item label="房间ID">{{ info.id ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="楼栋">{{ info.buildingName ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="楼栋ID">{{ info.buildingId ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="房号">{{ info.roomNo ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="楼层">{{ info.floorNo ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="类型">{{ info.roomType ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="容量">{{ info.capacity ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="在住人数">{{ info.occupiedCount ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="状态">{{ info.status ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="更新时间">{{ info.updatedAt ?? '—' }}</el-descriptions-item>
      </el-descriptions>
    </el-dialog>
    <el-pagination v-model:current-page="page" :total="total" :page-size="10" @current-change="refresh" />
    <el-dialog v-model="editing" :title="form.id ? '编辑房间' : '新增房间'">
      <el-form label-position="top" @submit.prevent="submit">
        <el-form-item v-if="!form.id" label="楼栋 ID"><el-input v-model.trim="form.buildingId" inputmode="numeric" /></el-form-item>
        <el-form-item label="房间号"><el-input v-model.trim="form.roomNo" maxlength="20" /></el-form-item>
        <el-form-item label="楼层"><el-input-number v-model="form.floorNo" :min="-5" :max="100" :precision="0" /></el-form-item>
        <el-form-item label="房间类型">
          <el-select v-model="form.roomType">
            <el-option value="STANDARD" label="标准" />
            <el-option value="ACCESSIBLE" label="无障碍" />
          </el-select>
        </el-form-item>
        <el-form-item label="容量"><el-input-number v-model="form.capacity" :min="1" :max="16" :precision="0" /></el-form-item>
        <el-button native-type="submit" type="primary" :loading="busy">保存</el-button>
      </el-form>
    </el-dialog>
  </section>
</template>

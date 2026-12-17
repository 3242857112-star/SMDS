<script setup>
import FilterEmpty from '../../components/FilterEmpty.vue'
import { Plus, View, EditPen, Delete, CircleClose } from '@element-plus/icons-vue'
import ModulePagination from '../../components/ModulePagination.vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { readOne, removeOne } from '../../api/building'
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
import { list, save, disable } from '../../api/building'

const rows = ref([])
const page = ref(1)
const code = ref('')
const total = ref(0)
const busy = ref(false)
const editing = ref(false)
const form = reactive({ id: null, code: '', name: '', address: '', managerId: '' })
const formRef = ref()
const rules = {
  code: [{ required: true, message: '请输入楼栋编号', trigger: 'blur' }],
  name: [{ required: true, message: '请输入名称', trigger: 'blur' }],
  address: [{ required: true, message: '请输入地址', trigger: 'blur' }],
  managerId: [
    { required: true, message: '请输入宿管 ID', trigger: 'blur' },
    { pattern: /^[1-9][0-9]{0,18}$/, message: '宿管 ID 需为有效编号', trigger: 'blur' }
  ]
}

async function refresh() {
  busy.value = true
  try {
    const { data } = await list({ pageNum: page.value, code: code.value || undefined })
    rows.value = data.records
    total.value = data.total
  } catch {
    rows.value = []
    total.value = 0
  } finally {
    busy.value = false
  }
}

const rooms = ref([])
function addRoom() {
  rooms.value.push({ roomNo: '', floorNo: 1, roomType: 'STANDARD', capacity: 4 })
}
function edit(row) {
  rooms.value = []
  Object.assign(form, row ?? { id: null, code: '', name: '', address: '', managerId: '' })
  editing.value = true
}

async function submit() {
  if (!(await formRef.value.validate().catch(() => false))) return
  const { id, code, name, address, managerId } = form
  busy.value = true
  try {
    if (!id && rooms.value.some(room => !room.roomNo || room.capacity == null || room.floorNo == null)) {
      return ElMessage.warning('请填全初始房间的房号、楼层和容量')
    }
    await save(id, { code, name, address, managerId }, rooms.value)
    ElMessage.success('保存成功')
    editing.value = false
    await refresh()
  } catch {
    // The request client reports the error.
  } finally {
    busy.value = false
  }
}

async function retire(id) {
  try {
    await disable(id)
    ElMessage.success('楼栋已停用')
    await refresh()
  } catch {
    // The request client reports the error.
  }
}

async function removeRow(row) {
  try {
    await ElMessageBox.confirm('确认逻辑删除“' + (row.roomNo || row.code) + '”？记录将保留并标记为停用。', '删除确认', { type: 'warning' })
    await removeOne(row.id)
    ElMessage.success('已逻辑删除，历史记录已保留')
    await refresh()
  } catch { /* 取消或请求层提示 */ }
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
      <h1>楼栋管理</h1>
      <el-button v-if="currentUser?.role === 'ADMIN'" type="primary" @click="edit()" :icon="Plus">新增楼栋</el-button>
    </div>
    <el-form inline @submit.prevent="search">
      <el-form-item label="楼栋编号"><el-input v-model.trim="code" maxlength="32" clearable /></el-form-item>
      <el-button native-type="submit">查询</el-button>
    </el-form>

    <el-table empty-text="暂无匹配记录" v-loading="busy" :data="rows">
      <template #empty><FilterEmpty /></template>
      <el-table-column prop="code" label="楼栋编号" />
      <el-table-column prop="name" label="名称" />
      <el-table-column prop="address" label="地址" />
      <el-table-column prop="managerName" label="宿管姓名" />
      <el-table-column prop="status" label="状态">
        <template #default="{ row }"><span class="state-tag" :data-state="row.status">{{ row.status }}</span></template>
      </el-table-column>
      <el-table-column label="操作" :width="currentUser?.role === 'ADMIN' ? 336 : 100" align="center">
        <template #default="{ row }">
          <div class="table-actions">
            <el-button :icon="View" @click="inspectRow(row)">详情</el-button>
            <template v-if="currentUser?.role === 'ADMIN' && row.status === 'ACTIVE'">
              <el-button :icon="EditPen" @click="edit(row)">编辑</el-button>
              <el-button v-if="row.status !== 'DISABLED'" :icon="Delete" class="action-caution" @click="removeRow(row)">逻辑删除</el-button>
              <el-popconfirm title="确认停用此楼栋？" @confirm="retire(row.id)">
                <template #reference><el-button :icon="CircleClose" class="action-caution">停用</el-button></template>
              </el-popconfirm>
            </template>
          </div>
        </template>
      </el-table-column>
    </el-table>
    <el-dialog v-model="showDetail" title="楼栋详情" width="min(560px, 94vw)">
      <el-descriptions v-if="info" border :column="1">
        <el-descriptions-item label="编号">{{ info.id ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="楼栋编号">{{ info.code ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="楼名">{{ info.name ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="地址">{{ info.address ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="宿管">{{ info.managerName ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="宿管ID">{{ info.managerId ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="状态">{{ info.status ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="创建时间">{{ info.createdAt ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="更新时间">{{ info.updatedAt ?? '—' }}</el-descriptions-item>
      </el-descriptions>
    </el-dialog>
    <ModulePagination v-model:current-page="page" :total="total" :page-size="10" @current-change="refresh" />
    <el-dialog v-model="editing" :title="form.id ? '编辑楼栋' : '新增楼栋'">
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top" @submit.prevent="submit">
        <el-form-item label="楼栋编号" prop="code"><el-input v-model.trim="form.code" maxlength="32"/></el-form-item>
        <el-form-item label="名称" prop="name"><el-input v-model.trim="form.name" maxlength="80"/></el-form-item>
        <el-form-item label="地址" prop="address"><el-input v-model.trim="form.address" maxlength="255"/></el-form-item>
        <el-form-item label="宿管 ID" prop="managerId"><el-input v-model.trim="form.managerId" inputmode="numeric" maxlength="19"/></el-form-item>
        <fieldset v-if="!form.id">
          <legend>初始房间（选填，最多 100 间，与楼栋一起保存）</legend>
          <div v-for="(room, i) in rooms" :key="i" style="display:flex;gap:8px;flex-wrap:wrap;margin-bottom:10px">
            <el-input v-model.trim="room.roomNo" maxlength="20" placeholder="房间号" style="width:115px" />
            <label>楼层 <el-input-number v-model="room.floorNo" :min="-5" :max="100" :precision="0" /></label>
            <label>容量 <el-input-number v-model="room.capacity" :min="1" :max="16" :precision="0" /></label>
            <el-select v-model="room.roomType" aria-label="房间类型" style="width:130px">
              <el-option label="标准" value="STANDARD"/><el-option label="无障碍" value="ACCESSIBLE"/>
            </el-select>
            <el-button @click="rooms.splice(i,1)">移除</el-button>
          </div>
          <el-button :disabled="rooms.length >= 100" @click="addRoom">添加初始房间</el-button>
        </fieldset>
        <el-button native-type="submit" type="primary" :loading="busy">保存</el-button>
      </el-form>
    </el-dialog>
  </section>
</template>

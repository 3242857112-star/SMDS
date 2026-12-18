<script setup>
import FilterEmpty from '../../components/FilterEmpty.vue'
import { Plus, View } from '@element-plus/icons-vue'
import ModulePagination from '../../components/ModulePagination.vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { onMounted, reactive, ref } from 'vue'
import { currentUser } from '../../api/auth'
import { act, cancelRepair, detail, list, submit, updateRepair } from '../../api/repair'

const categories = { WATER: '供排水', ELECTRICITY: '用电', FURNITURE: '家具', OTHER: '其他' }
const states = { SUBMITTED: '已提交', PROCESSING: '处理中', PENDING_CONFIRM: '待确认', REOPENED: '待重新开工', COMPLETED: '已完成', CANCELLED: '已取消' }
const actions = { start: '接单', resolve: '提交处理结果', confirm: '确认完成', reject: '要求重新处理', cancel: '取消报修' }
const rows = ref([])
const page = ref(1)
const total = ref(0)
const filter = ref('')
const busy = ref(false)
const creating = ref(false)
const editing = ref(null)
const selected = ref(null)
const dialog = ref(false)
const next = ref('')
const note = ref('')
const draft = reactive({ category: 'OTHER', title: '', description: '', images: '' })

function allowed(row) {
  const user = currentUser.value
  if (!user) return []
  const own = row.studentId === user.id
  const manager = user.role !== 'STUDENT'
  if (row.status === 'SUBMITTED') return manager ? ['start', 'cancel'] : own ? ['cancel'] : []
  if (row.status === 'REOPENED' && user.role !== 'STUDENT') return ['start']
  if (row.status === 'PROCESSING' && (user.role === 'ADMIN' || row.handlerId === user.id)) return ['resolve']
  if (row.status === 'PENDING_CONFIRM' && own) return ['confirm', 'reject']
  return []
}

function formatTime(value) {
  return value ? String(value).replace('T', ' ').slice(0, 16) : '—'
}

const statusTags = { SUBMITTED: 'info', PROCESSING: 'warning', PENDING_CONFIRM: 'warning', REOPENED: 'warning', COMPLETED: 'success', CANCELLED: 'info' }

function logLabel(log) {
  return actions[log.action?.toLowerCase()] ?? '提交报修'
}

function transitionOf(log) {
  return log.beforeStatus ? states[log.beforeStatus] + ' → ' + states[log.afterStatus] : states[log.afterStatus]
}

async function refresh() {
  busy.value = true
  try {
    const { data } = await list({ pageNum: page.value, status: filter.value || undefined })
    rows.value = data.records
    total.value = data.total
  } catch {
    rows.value = []
    total.value = 0
  } finally {
    busy.value = false
  }
}

async function inspect(id) {
  try {
    const { data } = await detail(id)
    selected.value = data
    next.value = ''
    note.value = ''
    dialog.value = true
  } catch {
    dialog.value = false
  }
}

function canEdit(row) {
  return currentUser.value?.role === 'STUDENT' && row.studentId === currentUser.value.id
    && row.status === 'SUBMITTED'
}

function openDraft(row = null) {
  if (row && !canEdit(row)) return
  editing.value = row ? { id: row.id, version: row.version } : null
  Object.assign(draft, {
    category: row?.category ?? 'OTHER', title: row?.title ?? '',
    description: row?.description ?? '', images: row?.imageUrls?.join('\n') ?? ''
  })
  dialog.value = false
  creating.value = true
}

function validateDraft() {
  const title = draft.title.trim()
  const description = draft.description.trim()
  const images = draft.images.split('\n').map(x => x.trim()).filter(Boolean)
  if (!title) { ElMessage.warning('请填写报修标题'); return null }
  if (!description) { ElMessage.warning('请填写问题描述'); return null }
  if (images.length > 5) { ElMessage.warning('图片引用最多填写 5 条'); return null }
  return { category: draft.category, title, description, imageUrls: images.length ? images : null }
}

async function create() {
  if (busy.value) return
  const body = validateDraft()
  if (!body) return
  busy.value = true
  try {
    if (editing.value) {
      await updateRepair(editing.value.id, { version: editing.value.version, details: body })
    } else {
      await submit(body)
    }
    creating.value = false
    Object.assign(draft, { category: 'OTHER', title: '', description: '', images: '' })
    page.value = 1
    ElMessage.success('报修操作成功')
    await refresh()
  } catch (error) {
    if (error.response?.status === 409 && editing.value) {
      const { id } = editing.value
      creating.value = false
      await inspect(id)
      await refresh()
    }
  } finally {
    busy.value = false
  }
}

async function transition() {
  if (!selected.value || !next.value || !note.value.trim() || busy.value) return
  busy.value = true
  try {
    const { id, version } = selected.value.repair
    try {
      await ElMessageBox.confirm('确认' + actions[next.value] + '？', '报修操作', { type: 'warning' })
    } catch {
      return
    }
    const body = { version, note: note.value }
    if (next.value === 'cancel') await cancelRepair(id, body)
    else await act(id, next.value, body)
    await inspect(id)
    ElMessage.success('报修操作成功')
    await refresh()
  } catch (error) {
    if (error.response?.status === 409 && selected.value) {
      await inspect(selected.value.repair.id)
      await refresh()
    }
  } finally {
    busy.value = false
  }
}

function search() { page.value = 1; return refresh() }

onMounted(refresh)
</script>

<template>
  <section class="module-page">
    <div class="module-title">
      <h1>报修管理</h1>
      <el-button v-if="currentUser?.role === 'STUDENT'" type="primary" @click="openDraft()" :icon="Plus">提交报修</el-button>
    </div>
    <el-form inline @submit.prevent="search">
      <el-form-item label="状态">
        <el-select v-model="filter" placeholder="全部状态" clearable>
          <el-option v-for="(label, value) in states" :key="value" :label="label" :value="value" />
        </el-select>
      </el-form-item>
      <el-button native-type="submit">查询</el-button>

    </el-form>
    <el-table v-loading="busy" :data="rows">
      <template #empty><FilterEmpty /></template>
      <el-table-column prop="title" label="标题" />
      <el-table-column prop="studentName" label="学生" />
      <el-table-column prop="buildingName" label="楼栋" />
      <el-table-column prop="roomNo" label="房间" />
      <el-table-column prop="handlerName" label="处理人" />
      <el-table-column label="类别"><template #default="{ row }">{{ categories[row.category] }}</template></el-table-column>
      <el-table-column label="状态">
        <template #default="{ row }">
          <el-tag :type="statusTags[row.status]" disable-transitions>{{ states[row.status] }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="提交时间" min-width="150">
        <template #default="{ row }">{{ formatTime(row.submittedAt) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="96" align="center">
        <template #default="{ row }"><div class="table-actions"><el-button :icon="View" @click="inspect(row.id)">详情</el-button></div></template>
      </el-table-column>
    </el-table>
    <ModulePagination v-model:current-page="page" :total="total" :page-size="10" @current-change="refresh" />
    <el-dialog v-model="creating" :title="editing ? '编辑报修' : '提交报修'">
      <el-form label-position="top" @submit.prevent="create">
        <el-form-item label="类别">
          <el-select v-model="draft.category">
            <el-option v-for="(label, value) in categories" :key="value" :label="label" :value="value" />
          </el-select>
        </el-form-item>
        <el-form-item label="标题"><el-input v-model.trim="draft.title" maxlength="100" /></el-form-item>
        <el-form-item label="问题描述"><el-input v-model.trim="draft.description" type="textarea" maxlength="2000" /></el-form-item>
        <el-form-item label="图片引用（每行一项，最多五项）"><el-input v-model="draft.images" type="textarea" /></el-form-item>
        <el-button native-type="submit" type="primary" :loading="busy">{{ editing ? '保存' : '提交' }}</el-button>
      </el-form>
    </el-dialog>
    <el-dialog v-model="dialog" :title="selected?.repair.title ?? '报修详情'">
      <template v-if="selected">
        <el-descriptions :column="2" border>
          <el-descriptions-item label="类别">{{ categories[selected.repair.category] }}</el-descriptions-item>
          <el-descriptions-item label="状态">
            <el-tag :type="statusTags[selected.repair.status]" disable-transitions>
              {{ states[selected.repair.status] }}
            </el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="学生">{{ selected.repair.studentName }}</el-descriptions-item>
          <el-descriptions-item label="房间">{{ selected.repair.buildingName }} {{ selected.repair.roomNo }}</el-descriptions-item>
          <el-descriptions-item label="处理人">{{ selected.repair.handlerName ?? '未接单' }}</el-descriptions-item>
          <el-descriptions-item label="版本">{{ selected.repair.version }}</el-descriptions-item>
          <el-descriptions-item label="提交时间">{{ formatTime(selected.repair.submittedAt) }}</el-descriptions-item>
          <el-descriptions-item label="处理时间">{{ formatTime(selected.repair.processedAt) }}</el-descriptions-item>
          <el-descriptions-item label="完成时间">{{ formatTime(selected.repair.completedAt) }}</el-descriptions-item>
        </el-descriptions>
        <h2>问题描述</h2>
        <p>{{ selected.repair.description }}</p>
        <ul v-if="selected.repair.imageUrls?.length">
          <li v-for="image in selected.repair.imageUrls" :key="image">{{ image }}</li>
        </ul>
        <h2>处理记录</h2>
        <el-timeline>
          <el-timeline-item v-for="log in selected.logs" :key="log.id" :timestamp="formatTime(log.operatedAt)">
            {{ logLabel(log) }} · {{ transitionOf(log) }}
            <div>{{ log.note }}</div>
          </el-timeline-item>
        </el-timeline>
        <el-button v-if="canEdit(selected.repair)" :disabled="busy" @click="openDraft(selected.repair)">编辑报修</el-button>
        <el-form v-if="allowed(selected.repair).length" label-position="top" @submit.prevent="transition">
          <el-form-item label="操作">
            <el-select v-model="next">
              <el-option v-for="value in allowed(selected.repair)" :key="value" :label="actions[value]" :value="value" />
            </el-select>
          </el-form-item>
          <el-form-item label="说明"><el-input v-model.trim="note" maxlength="1000" /></el-form-item>
          <el-button type="primary" native-type="submit" :loading="busy">确认</el-button>
        </el-form>
      </template>
    </el-dialog>
  </section>
</template>

<script setup>
import { reactive, ref, watch } from 'vue'
import { listAccommodations } from '../../api/accommodation'
import {
  listVisitors, getVisitor, registerVisitor, enterVisitor, leaveVisitor, cancelVisitor
} from '../../api/visitor'

const props = defineProps({
  enabled: Boolean,
  mayManage: Boolean,
  csrfHeaders: Function
})
const filters = reactive({ pageNum: 1, pageSize: 10, visitorName: '', status: '' })
const criteria = reactive({ visitorName: '', status: '' })
const draft = reactive({ visitorName: '', phone: '', purpose: '', expectedAt: '', studentId: '' })
const activeStay = ref(null)
const rows = ref([])
const total = ref(0)
const detail = ref(null)
const note = ref('')
const busy = ref(false)
const failure = ref('')
const notice = ref('')
const states = { REGISTERED: '待到访', INSIDE: '在内', LEFT: '已离场', CANCELLED: '已取消' }

async function run(work) {
  if (!props.enabled || busy.value) return
  busy.value = true
  failure.value = ''
  notice.value = ''
  try {
    await work()
  } catch (error) {
    failure.value = error.response?.data?.message || error.message || '访客操作失败'
  } finally {
    busy.value = false
  }
}

async function refresh(query = { ...filters }) {
  const params = Object.fromEntries(Object.entries(query).filter(([, value]) => value !== ''))
  const { data } = await listVisitors(params)
  Object.assign(filters, query)
  rows.value = data.records
  total.value = data.total
}

function search() {
  return run(async () => {
    await refresh({ ...filters, ...criteria, pageNum: 1 })
    detail.value = null
    note.value = ''
  })
}

async function refreshAfterWrite(pageNum = filters.pageNum) {
  try {
    await refresh({ ...filters, pageNum })
    const lastPage = Math.max(1, Math.ceil(total.value / filters.pageSize))
    if (filters.pageNum > lastPage) await refresh({ ...filters, pageNum: lastPage })
  } catch {
    failure.value = '操作已完成，但列表刷新失败。请点击查询重新加载。'
  }
}

function open(row) {
  return run(async () => {
    const response = await getVisitor(row.id)
    detail.value = response.data
    note.value = ''
  })
}

function showPage(page) {
  if (page < 1) return
  return run(() => refresh({ ...filters, pageNum: page }))
}

async function lookupStay() {
  activeStay.value = null
  const studentId = props.mayManage ? draft.studentId : undefined
  if (props.mayManage && !studentId) return null
  const { data } = await listAccommodations({ status: 'ACTIVE', studentId, pageSize: 2 })
  if (data.total === 1 && data.records.length === 1) activeStay.value = data.records[0]
  return activeStay.value
}

function create() {
  return run(async () => {
    const headers = await props.csrfHeaders?.()
    const stay = await lookupStay()
    if (!stay) {
      failure.value = '未找到唯一有效住宿，请核对学生和住宿状态。'
      return
    }
    const payload = { ...draft, phone: draft.phone || null, studentId: draft.studentId || null,
      accommodationId: stay.id }
    const response = await registerVisitor(payload, headers)
    if (response.code !== 201) throw new Error('登记响应格式异常')
    notice.value = '登记成功'
    Object.assign(draft, { visitorName: '', phone: '', purpose: '', expectedAt: '', studentId: '' })
    await refreshAfterWrite(1)
  })
}

function action(kind) {
  const label = { enter: '登记进场', leave: '登记离场', cancel: '取消预约' }[kind]
  if (!label || !window.confirm('确认' + label + '？')) return
  return run(async () => {
    const row = detail.value
    if (!row) return
    const headers = await props.csrfHeaders?.()
    if (kind === 'cancel') await cancelVisitor(row.id, { version: row.version, cancelReason: note.value }, headers)
    if (kind === 'enter') await enterVisitor(row.id, { version: row.version, remark: note.value || null }, headers)
    if (kind === 'leave') await leaveVisitor(row.id, { version: row.version, remark: note.value || null }, headers)
    detail.value = null
    note.value = ''
    notice.value = '状态已更新'
    await refreshAfterWrite()
    try {
      detail.value = (await getVisitor(row.id)).data
    } catch {
      failure.value = failure.value || '状态已更新，但详情刷新失败。请从列表重新打开。'
    }
  })
}

watch(() => props.enabled, value => {
  if (value) run(async () => { await refresh(); if (!props.mayManage) await lookupStay() })
  else { rows.value = []; detail.value = null; total.value = 0 }
}, { immediate: true })
</script>

<template>
  <section class="module-page visitor-page">
    <h1>访客管理</h1>
    <p v-if="!enabled">等待公共认证和权限接入后启用。</p>
    <template v-else>
      <p v-if="failure" role="alert">{{ failure }}</p>
      <p v-if="notice" role="status">{{ notice }}</p>
      <form class="visitor-card" @submit.prevent="create">
        <h2>访客登记</h2>
        <fieldset :disabled="busy || !csrfHeaders">
          <label v-if="mayManage">被访学生 ID <input v-model.trim="draft.studentId" required inputmode="numeric" @input="activeStay = null"></label>
          <button v-if="mayManage" type="button" @click="run(lookupStay)">查询有效住宿</button>
          <p v-if="activeStay">关联住宿 {{ activeStay.id }} · 房间 {{ activeStay.roomNo }}</p>
          <p v-else-if="!mayManage">当前未查到有效住宿。</p>
          <label>访客姓名 <input v-model="draft.visitorName" required maxlength="50"></label>
          <label>联系电话 <input v-model="draft.phone" maxlength="20"></label>
          <label>来访目的 <input v-model="draft.purpose" required maxlength="255"></label>
          <label>预计到访 <input v-model.trim="draft.expectedAt" required placeholder="yyyy-MM-dd HH:mm:ss.SSS"></label>
          <button class="primary">登记</button>
        </fieldset>
      </form>
      <div class="visitor-records">
        <form class="visitor-filter" @submit.prevent="search">
          <h2>访问记录</h2>
          <label>姓名 <input v-model.trim="criteria.visitorName" maxlength="50"></label>
          <label>状态 <select v-model="criteria.status">
            <option value="">全部</option>
            <option v-for="(label, key) in states" :key="key" :value="key">{{ label }}</option>
          </select></label>
          <button :disabled="busy">查询</button>
        </form>
        <div class="visitor-scroll" tabindex="0" role="region" aria-label="访问记录表格">
        <table>
          <thead><tr><th>访客</th><th>被访学生</th><th>房间</th><th>预计到访</th><th>状态</th><th scope="col">详情</th></tr></thead>
          <tbody>
            <tr v-for="row in rows" :key="row.id">
              <td>{{ row.visitorName }}</td><td>{{ row.studentName }}</td>
              <td>{{ row.buildingName }} {{ row.roomNo }}</td><td>{{ row.expectedAt }}</td>
              <td><span class="state-tag" :data-state="row.status">{{ states[row.status] }}</span></td><td><button :disabled="busy" @click="open(row)">查看</button></td>
            </tr>
            <tr v-if="!rows.length"><td colspan="6">没有匹配的访问记录</td></tr>
          </tbody>
        </table>
        </div>
        <nav aria-label="访问记录分页">
          <button :disabled="busy || filters.pageNum <= 1" @click="showPage(filters.pageNum - 1)">上一页</button>
          <span>第 {{ filters.pageNum }} 页，共 {{ total }} 条</span>
          <button :disabled="busy || filters.pageNum * filters.pageSize >= total" @click="showPage(filters.pageNum + 1)">下一页</button>
        </nav>
      </div>
      <article v-if="detail" class="visitor-card">
        <h2>{{ detail.visitorName }} · {{ states[detail.status] }}</h2>
        <p>关联住宿 {{ detail.accommodationId ?? '历史预约未关联' }}</p>
        <p>{{ detail.purpose }} · {{ detail.phoneMasked || '未提供电话' }}</p>
        <p>进场 {{ detail.enteredAt || '—' }} · 离场 {{ detail.leftAt || '—' }}</p>
        <p v-if="detail.cancelReason">取消原因：{{ detail.cancelReason }}</p>
        <ul><li v-for="entry in detail.logs" :key="entry.id">{{ entry.operatedAt }} · {{ entry.operatorName }} · {{ entry.action }} {{ entry.remark || '' }}</li></ul>
        <fieldset :disabled="busy || !csrfHeaders">
          <label>备注或取消原因 <input v-model="note" maxlength="255"></label>
          <button v-if="mayManage && detail.status === 'REGISTERED'" @click="action('enter')">登记进场</button>
          <button v-if="mayManage && detail.status === 'INSIDE'" @click="action('leave')">登记离场</button>
          <button v-if="detail.status === 'REGISTERED'" :disabled="!note.trim()" @click="action('cancel')">取消预约</button>
        </fieldset>
      </article>
    </template>
  </section>
</template>

<style scoped>
.visitor-card { margin-bottom: 16px; padding: 16px; }
.visitor-filter { padding: 16px; }
fieldset, .visitor-filter, nav {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: 12px;
}
fieldset { margin: 12px 0 0; padding: 0; border: 0; min-width: 0; }
fieldset p, .visitor-filter h2 { flex-basis: 100%; margin: 0; }
label { display: grid; gap: 6px; color: #4b5563; max-width: 100%; }
:where(input, select, button) {
  min-height: var(--control-height);
  max-width: 100%;
  padding: 6px 11px;
  border: 1px solid var(--el-border-color);
  border-radius: var(--radius);
  background: var(--surface);
  color: var(--ink);
  font: inherit;
}
input { width: min(210px, 100%); }
button:not(:disabled) { cursor: pointer; }
button:hover:not(:disabled) { background: var(--accent-soft); }
button.primary { border-color: var(--accent); background: var(--accent); color: white; }
button.primary:hover:not(:disabled) { background: #374d62; }
button:disabled, fieldset:disabled :is(input, select) { background: var(--subtle); color: var(--muted); }
.visitor-scroll { overflow-x: auto; }
table { width: 100%; min-width: 630px; border-collapse: collapse; }
th, td { border-block-start: 1px solid var(--line); padding: 11px 14px; text-align: left; overflow-wrap: anywhere; }
th { background: #f4f6f8; color: #4b5563; font-size: 13px; }
tbody tr:hover { background: var(--canvas); }
nav { align-items: center; padding: 12px 16px; border-top: 1px solid var(--line); color: var(--muted); }
article { margin-top: 16px; }
article ul { padding-left: 20px; color: var(--muted); overflow-wrap: anywhere; }
article li { padding-block: 5px; }
[role="alert"], [role="status"] { padding: 10px 14px; border-radius: var(--radius); }
[role="alert"] { background: #fef0ef; color: #9b2929; }
[role="status"] { background: #e8f4ed; color: #22543b; }
</style>

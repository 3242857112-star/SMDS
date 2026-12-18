<script setup>
import FilterEmpty from '../../components/FilterEmpty.vue'
import { Plus, View } from '@element-plus/icons-vue'
import ModulePagination from '../../components/ModulePagination.vue'
import { reactive, ref, watch } from 'vue'
import { listAccommodations } from '../../api/accommodation'
import {
  listVisitors, getVisitor, registerVisitor, enterVisitor, leaveVisitor, cancelVisitor, updateVisitor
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
const registering = ref(false)
const editing = ref(null)
const phoneChanged = ref(false)
const formatTime = value => value ? String(value).replace('T', ' ').slice(0, 19) : '—'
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

function openRegistration(row = null) {
  editing.value = row
  phoneChanged.value = false
  failure.value = ''
  Object.assign(draft, {
    visitorName: row?.visitorName ?? '', phone: '', purpose: row?.purpose ?? '',
    expectedAt: row?.expectedAt ?? '', studentId: ''
  })
  if (row) detail.value = null
  registering.value = true
}

function create() {
  return run(async () => {
    const headers = await props.csrfHeaders?.()
    if (editing.value) {
      const { id, version } = editing.value
      const { visitorName, phone, purpose, expectedAt } = draft
      try {
        await updateVisitor(id, { version, visitorName, phone: phone || null, keepPhone: !phoneChanged.value, purpose, expectedAt }, headers)
      } catch (error) {
        if (error.response?.status === 409) {
          registering.value = false
          await refreshAfterWrite()
          detail.value = (await getVisitor(id)).data
        }
        throw error
      }
      registering.value = false
      notice.value = '预约已更新'
      await refreshAfterWrite()
      return
    }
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
    registering.value = false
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
    <div class="module-title">
      <h1>访客管理</h1>
      <el-button v-if="enabled" type="primary" :icon="Plus" @click="openRegistration()"
              :disabled="busy || !csrfHeaders">登记访客</el-button>
    </div>
    <p v-if="!enabled">等待公共认证和权限接入后启用。</p>
    <template v-else>
      <p v-if="failure && !registering && !detail" role="alert">{{ failure }}</p>
      <p v-if="notice" role="status">{{ notice }}</p>
      <el-dialog v-model="registering" :title="editing ? '编辑预约' : '登记访客'" width="min(620px, 94vw)" :close-on-click-modal="!busy">
        <form class="visitor-registration" @submit.prevent="create">
          <p v-if="failure" role="alert">{{ failure }}</p>
          <fieldset :disabled="busy || !csrfHeaders">
            <div v-if="!editing" class="stay-section">
              <div v-if="mayManage" class="stay-lookup">
                <label>被访学生 ID
                  <input v-model.trim="draft.studentId" required inputmode="numeric" @input="activeStay = null">
                </label>
                <button type="button" @click="run(lookupStay)">查询有效住宿</button>
              </div>
              <p v-if="activeStay">关联住宿 {{ activeStay.id }} · 房间 {{ activeStay.roomNo }}</p>
              <p v-else-if="!mayManage">当前未查到有效住宿。</p>
            </div>
            <label>访客姓名 <input v-model="draft.visitorName" required maxlength="50"></label>
            <label>联系电话{{ editing?.phoneMasked && !phoneChanged ? `（保留 ${editing.phoneMasked}）` : '' }} <input v-model="draft.phone" maxlength="20" @input="phoneChanged = true"></label>
            <button v-if="editing?.phoneMasked" type="button"
                    @click="draft.phone = ''; phoneChanged = true">清除联系电话</button>
            <label class="wide-field">来访目的 <input v-model="draft.purpose" required maxlength="255"></label>
            <label class="wide-field">预计到访
              <input v-model.trim="draft.expectedAt" required placeholder="yyyy-MM-dd HH:mm:ss.SSS">
            </label>
          </fieldset>
          <div class="visitor-actions">
            <button type="button" :disabled="busy" @click="registering = false">取消</button>
            <button class="primary" type="submit" :disabled="busy || !csrfHeaders">{{ editing ? '保存预约' : '登记访客' }}</button>
          </div>
        </form>
      </el-dialog>
      <el-form inline @submit.prevent="search">
        <el-form-item label="姓名">
          <el-input v-model.trim="criteria.visitorName" maxlength="50" clearable />
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="criteria.status" placeholder="全部状态" clearable :value-on-clear="''">
            <el-option v-for="(label, key) in states" :key="key" :label="label" :value="key" />
          </el-select>
        </el-form-item>
        <el-button native-type="submit" :disabled="busy">查询</el-button>
      </el-form>
      <div class="visitor-records">
        <div class="visitor-scroll" tabindex="0" role="region" aria-label="访问记录表格">
        <table>
          <thead><tr><th scope="col">访客</th><th scope="col">被访学生</th><th scope="col">楼栋 / 房号</th><th scope="col">预计到访</th><th scope="col">状态</th><th scope="col">操作</th></tr></thead>
          <tbody>
            <tr v-for="row in rows" :key="row.id">
              <td><strong>{{ row.visitorName }}</strong></td>
              <td>{{ row.studentName }}</td>
              <td><strong>{{ row.buildingName }}</strong><span class="visitor-room">{{ row.roomNo }}</span></td>
              <td class="visitor-time">{{ formatTime(row.expectedAt) }}</td>
              <td><span class="state-tag" :data-state="row.status">{{ states[row.status] }}</span></td>
              <td><div class="table-actions"><el-button :icon="View" :disabled="busy" @click="open(row)">详情</el-button></div></td>
            </tr>
            <tr v-if="!rows.length"><td colspan="6"><FilterEmpty /></td></tr>
          </tbody>
        </table>
        </div>
      </div>
      <ModulePagination :current-page="filters.pageNum" :page-size="filters.pageSize" :total="total"
                        :disabled="busy" @current-change="showPage" />
      <el-dialog :model-value="Boolean(detail)" title="预约详情" width="min(620px, 94vw)"
                 @update:model-value="visible => { if (!visible) detail = null }">
        <article v-if="detail" class="visitor-detail">
          <p v-if="failure" role="alert">{{ failure }}</p>
          <div class="visitor-detail-summary">
            <h2>{{ detail.visitorName }}</h2>
            <span class="state-tag" :data-state="detail.status">{{ states[detail.status] }}</span>
          </div>
          <dl class="visitor-detail-fields">
            <div><dt>关联住宿</dt><dd>{{ detail.accommodationId ?? '历史预约未关联' }}</dd></div>
            <div><dt>联系电话</dt><dd>{{ detail.phoneMasked || '未提供电话' }}</dd></div>
            <div><dt>进场时间</dt><dd>{{ formatTime(detail.enteredAt) }}</dd></div>
            <div><dt>离场时间</dt><dd>{{ formatTime(detail.leftAt) }}</dd></div>
            <div class="wide-field"><dt>来访目的</dt><dd>{{ detail.purpose }}</dd></div>
            <div v-if="detail.cancelReason" class="wide-field"><dt>取消原因</dt><dd>{{ detail.cancelReason }}</dd></div>
          </dl>
          <section v-if="detail.logs?.length" class="visitor-history">
            <h3>操作记录</h3>
            <ul><li v-for="entry in detail.logs" :key="entry.id">{{ formatTime(entry.operatedAt) }} · {{ entry.operatorName }} · {{ entry.action }} {{ entry.remark || '' }}</li></ul>
          </section>
          <fieldset class="visitor-actions" :disabled="busy || !csrfHeaders">
            <label>备注或取消原因 <input v-model="note" maxlength="255"></label>
            <button v-if="detail.status === 'REGISTERED' && detail.accommodationId"
                    @click="openRegistration(detail)">编辑预约</button>
            <button v-if="mayManage && detail.status === 'REGISTERED'" @click="action('enter')">登记进场</button>
            <button v-if="mayManage && detail.status === 'INSIDE'" @click="action('leave')">登记离场</button>
            <button v-if="detail.status === 'REGISTERED'" :disabled="!note.trim()" @click="action('cancel')">取消预约</button>
          </fieldset>
        </article>
      </el-dialog>
    </template>
  </section>
</template>

<style scoped>
fieldset {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: 12px;
}
fieldset { margin: 12px 0 0; padding: 0; border: 0; min-width: 0; }
fieldset p { flex-basis: 100%; margin: 0; }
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
input, select { width: var(--filter-width); }
button:not(:disabled) { cursor: pointer; }
button:hover:not(:disabled) { background: var(--accent-soft); }
button.primary { border-color: var(--pink); background: var(--pink); color: var(--ink); }
button.primary:hover:not(:disabled) { background: var(--accent-hover); }
button:disabled, fieldset:disabled :is(input, select) { background: var(--subtle); color: var(--muted); }
.visitor-records { overflow: hidden; }
.visitor-scroll { overflow-x: auto; }
table { width: 100%; min-width: 630px; border-collapse: collapse; }
th, td { border-block-end: 1px solid var(--line); padding: 11px 14px; text-align: left; overflow-wrap: anywhere; }
th { background: var(--mint); color: #4b5563; font-size: 13px; }
tbody tr:hover { background: var(--mint); }
tbody tr:last-child td { border-bottom: 0; }
article ul { padding-left: 20px; color: var(--muted); overflow-wrap: anywhere; }
article li { padding-block: 5px; }
[role="alert"], [role="status"] { padding: 10px 14px; border-radius: var(--radius); }
[role="alert"] { background: #fef0ef; color: #9b2929; }
[role="status"] { background: #e8f4ed; color: #22543b; }

.visitor-room { display: block; margin-top: 2px; color: var(--muted); font-size: 12px; }
.visitor-time { font-variant-numeric: tabular-nums; white-space: nowrap; }
.visitor-registration fieldset, .visitor-detail-fields { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 13px 16px; }
.visitor-registration input { width: 100%; }
.stay-section, .wide-field { grid-column: 1 / -1; }
.stay-section:empty { display: none; }
.stay-lookup { display: flex; align-items: flex-end; flex-wrap: wrap; gap: 10px; }
.stay-lookup label { flex: 1 1 155px; }
.stay-section p { margin-top: 10px; padding: 8px 10px; border-radius: var(--radius); background: var(--mint); }
.visitor-actions { display: flex; justify-content: flex-end; align-items: flex-end; flex-wrap: wrap; gap: 8px; border-top: 1px solid var(--line); margin-top: 18px; padding-top: 14px; }
.visitor-detail-summary { display: flex; align-items: center; justify-content: space-between; gap: 10px; background: var(--mint); border-radius: var(--radius); padding: 13px; }
.visitor-detail-fields dt { color: var(--muted); font-size: 12px; }
.visitor-detail-fields dd { margin: 4px 0 0; overflow-wrap: anywhere; }
.visitor-history h3 { font-size: 14px; }
@media (max-width: 480px) {
  .visitor-registration fieldset { grid-template-columns: minmax(0, 1fr); }
}
</style>

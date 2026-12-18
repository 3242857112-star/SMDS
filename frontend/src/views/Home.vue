<script setup>
import { computed, reactive, watch } from 'vue'
import { currentUser } from '../api/auth'
import { list as buildings } from '../api/building'
import { list as rooms } from '../api/room'
import { listAccommodations } from '../api/accommodation'
import { list as repairs } from '../api/repair'
import { listVisitors } from '../api/visitor'
import { ArrowRight, OfficeBuilding, Tools, Tickets } from '@element-plus/icons-vue'
const canManage = computed(() => ['ADMIN', 'DORM_MANAGER'].includes(currentUser.value?.role))
const metrics = reactive({ buildings: null, rooms: null, stays: null, repairs: null, visitors: null })
const previews = [
  ['buildings', buildings, {}], ['rooms', rooms, {}],
  ['stays', listAccommodations, { status: 'ACTIVE' }],
  ['repairs', repairs, { status: 'SUBMITTED' }],
  ['visitors', listVisitors, { status: 'REGISTERED' }]
]
watch(currentUser, (user, _, onCleanup) => {
  let active = true
  onCleanup(() => { active = false })
  for (const [key, list, filters] of previews) {
    metrics[key] = null
    if (!user || (!canManage.value && ['buildings', 'rooms'].includes(key))) continue
    list({ pageNum: 1, pageSize: 1, ...filters })
      .then(({ data }) => { if (active) metrics[key] = data?.total ?? null })
      .catch(() => {})
  }
}, { immediate: true })
</script>
<template>
  <div class="dashboard" aria-label="系统首页">
    <div class="dashboard-heading">
      <span class="dashboard-signature"><el-icon aria-hidden="true"><OfficeBuilding /></el-icon> SMDS</span>
      <h1>宿舍管理系统</h1>
    </div>
    <div v-if="currentUser" class="dashboard-grid">
      <section class="campus-summary">
        <div class="summary-heading"><el-icon><OfficeBuilding /></el-icon><h2>宿舍资源</h2></div>
        <div class="summary-metrics">
          <router-link v-if="canManage" to="/buildings"><strong>{{ metrics.buildings ?? '—' }}</strong><span>可见楼栋 <el-icon><ArrowRight /></el-icon></span></router-link>
          <router-link v-if="canManage" to="/rooms"><strong>{{ metrics.rooms ?? '—' }}</strong><span>可见房间 <el-icon><ArrowRight /></el-icon></span></router-link>
          <router-link to="/accommodations"><strong>{{ metrics.stays ?? '—' }}</strong><span>在住记录 <el-icon><ArrowRight /></el-icon></span></router-link>
        </div>
      </section>
      <section class="pending-panel">
        <div class="pending-heading"><h2>待办事项</h2></div>
        <div class="pending-grid">
          <router-link class="pending-tile" to="/repairs">
            <el-icon class="pending-icon repair-icon" aria-hidden="true"><Tools /></el-icon>
            <div class="pending-tile-body">
              <span>待处理报修</span>
              <strong>{{ metrics.repairs ?? '—' }}</strong>
            </div>
            <el-icon class="pending-arrow" aria-hidden="true"><ArrowRight /></el-icon>
          </router-link>
          <router-link class="pending-tile" to="/visitors">
            <el-icon class="pending-icon" aria-hidden="true"><Tickets /></el-icon>
            <div class="pending-tile-body">
              <span>待到访预约</span>
              <strong>{{ metrics.visitors ?? '—' }}</strong>
            </div>
            <el-icon class="pending-arrow" aria-hidden="true"><ArrowRight /></el-icon>
          </router-link>
        </div>
      </section>
    </div>
  </div>
</template>

<style scoped>
:global(.content:has(> .dashboard)) { margin-inline: 0 auto; }
.dashboard { min-width: 0; padding-top: clamp(12px, 3vh, 32px); padding-bottom: clamp(18px, 4vh, 44px); }
.dashboard-grid { display: grid; grid-template-columns: minmax(0, 1fr); gap: clamp(20px, 3.8vh, 38px); }
.campus-summary, .pending-panel { border: 1px solid var(--line); border-radius: var(--panel-radius); padding: 22px; }
.campus-summary { background: var(--mint); }
.summary-heading { display: flex; align-items: center; gap: 10px; }
.summary-heading .el-icon { font-size: 19px; }
.summary-metrics { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); margin-top: 24px; }
.summary-metrics a { padding: 0 12px; color: var(--ink); }
.summary-metrics a:first-child { padding-inline-start: 0; }
.summary-metrics a + a { border-left: 1px solid var(--line); }
.summary-metrics strong { display: block; margin-bottom: 5px; font-size: clamp(22px, 4vw, 36px); }
.summary-metrics span { display: inline-flex; align-items: center; gap: 4px; color: var(--muted); }

.campus-summary { padding: clamp(22px, 4.5vh, 48px) clamp(18px, 3.5vw, 40px); }
.summary-metrics strong { font-size: clamp(27px, 5vw, 49px); line-height: 1.1; }
.pending-panel { padding: clamp(16px, 2.5vw, 32px); background: var(--surface); }

.pending-heading { margin-bottom: 16px; }
.pending-grid { display: grid; grid-template-columns: repeat(2,minmax(0,1fr)); gap: 14px; }
.pending-tile {
  display: grid;
  grid-template-columns: auto minmax(0,1fr) auto;
  align-items: center;
  gap: 14px;
  padding: clamp(14px, 3.2vh, 30px) clamp(12px, 2.2vw, 22px);
  border: 1px solid var(--line);
  border-radius: var(--panel-radius);
  background: var(--surface);
  color: var(--ink);
}
.pending-tile:hover { border-color: var(--pink); background: var(--mint); }
.pending-icon {
  display: grid;
  place-items: center;
  width: 43px;
  height: 43px;
  border-radius: 10px;
  background: var(--mint);
  font-size: 19px;
}
.pending-icon.repair-icon { background: var(--pink); }
.pending-tile-body { display: grid; gap: 4px; }
.pending-tile-body span { font-weight: 600; }
.pending-tile-body strong { font-size: 29px; line-height: 1; font-variant-numeric: tabular-nums; }
.pending-arrow { color: var(--muted); }
@media (max-width: 520px) { .pending-grid { grid-template-columns: minmax(0,1fr); } }

.dashboard-heading { display: flex; flex-wrap: wrap; align-items: center; gap: 12px 16px; margin-bottom: 16px; }
.dashboard-signature { display: inline-flex; align-items: center; gap: 7px; border-radius: 6px; padding: 5px 9px; background: var(--pink); font-size: 11px; font-weight: 750; letter-spacing: .12em; }
@media (min-width: 900px) and (min-height: 720px) {
  .dashboard-heading {
    min-height: clamp(64px, 8vh, 96px);
    padding-bottom: clamp(16px, 2vh, 26px);
    box-sizing: border-box;
  }
  .campus-summary {
    display: grid;
    align-content: center;
    min-height: clamp(205px, 25vh, 280px);
  }
  .pending-panel {
    display: grid;
    align-content: center;
    min-height: clamp(208px, 27vh, 290px);
  }
  .pending-tile {
    min-height: clamp(100px, 13vh, 140px);
  }
}
</style>

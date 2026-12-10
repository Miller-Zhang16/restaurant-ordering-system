<template>
  <div class="page">
    <header class="head">
      <div>
        <h1>排队叫号</h1>
        <p class="sub">等待中 {{ waitingCount }} 桌 · 已叫号 {{ calledCount }} 桌</p>
      </div>
      <div class="actions">
        <RouterLink to="/admin" class="link-btn">返回后台</RouterLink>
        <RouterLink to="/admin/orders" class="link-btn">订单历史</RouterLink>
        <button class="small-btn" @click="load">刷新</button>
      </div>
    </header>

    <div class="filters">
      <button v-for="f in filters" :key="f.key" :class="{ active: filter === f.key }" @click="selectFilter(f.key)">
        {{ f.label }}
      </button>
    </div>

    <div v-if="error" class="error">{{ error }}</div>
    <div v-if="loading && !tickets.length" class="muted">加载中...</div>
    <div v-else-if="!tickets.length" class="muted">暂无排队号码</div>

    <div class="list">
      <article v-for="t in tickets" :key="t.id" class="ticket" :class="`s-${t.status.toLowerCase()}`">
        <div class="no">{{ t.ticketNo }}</div>
        <div class="info">
          <div class="line">
            <b>{{ t.name || '顾客' }}</b>
            <span class="muted">{{ t.diners }} 人</span>
            <span class="badge">{{ statusLabel(t.status) }}</span>
          </div>
          <div class="muted">
            <span v-if="t.phone">电话 {{ t.phone }} · </span>
            取号 {{ formatTime(t.createdAt) }}
            <span v-if="t.calledAt"> · 叫号 {{ formatTime(t.calledAt) }}</span>
          </div>
        </div>
        <div class="ops">
          <button v-if="t.status === 'WAITING'" class="small-btn primary-btn" @click="act(t, 'call')">叫号</button>
          <button v-if="t.status === 'WAITING' || t.status === 'CALLED'" class="small-btn" @click="act(t, 'seat')">入座</button>
          <button v-if="t.status === 'WAITING' || t.status === 'CALLED'" class="small-btn danger" @click="act(t, 'cancel')">取消</button>
        </div>
      </article>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { api } from '../services/api'

const filters = [
  { key: '', label: '进行中' },
  { key: 'WAITING', label: '等待中' },
  { key: 'CALLED', label: '已叫号' },
  { key: 'SEATED', label: '已入座' },
  { key: 'CANCELLED', label: '已取消' }
]
const filter = ref('')
const tickets = ref([])
const loading = ref(false)
const error = ref('')
let timer = null

const waitingCount = computed(() => tickets.value.filter(t => t.status === 'WAITING').length)
const calledCount = computed(() => tickets.value.filter(t => t.status === 'CALLED').length)

function statusLabel(status) {
  return { WAITING: '等待中', CALLED: '已叫号', SEATED: '已入座', CANCELLED: '已取消' }[status] || status
}

function formatTime(value) {
  if (!value) return '--'
  return new Date(value).toLocaleTimeString('zh-CN', { hour12: false })
}

async function load() {
  error.value = ''
  loading.value = true
  try {
    const { data } = await api.get('/api/admin/queue', { params: filter.value ? { status: filter.value } : {} })
    tickets.value = data || []
  } catch (e) {
    error.value = e?.response?.data?.message || '加载排队列表失败'
  } finally {
    loading.value = false
  }
}

function selectFilter(key) {
  filter.value = key
  load()
}

async function act(ticket, action) {
  error.value = ''
  try {
    await api.post(`/api/admin/queue/${ticket.id}/${action}`)
    await load()
  } catch (e) {
    error.value = e?.response?.data?.message || '操作失败'
  }
}

onMounted(() => {
  load()
  timer = setInterval(load, 5000)
})

onUnmounted(() => {
  if (timer) clearInterval(timer)
})
</script>

<style scoped>
.page { max-width: 1080px; margin: 0 auto; padding: 24px 18px 48px; }
.head { display: flex; justify-content: space-between; align-items: flex-start; gap: 12px; margin-bottom: 16px; }
h1 { margin: 0 0 6px; font-size: 22px; }
.sub { margin: 0; color: #6b7280; font-size: 13px; }
.actions { display: flex; gap: 8px; align-items: center; }
.link-btn { color: #b45309; text-decoration: none; font-size: 13px; }
.filters { display: flex; gap: 8px; margin-bottom: 14px; flex-wrap: wrap; }
.filters button { padding: 7px 14px; border: 1px solid #e5e7eb; background: #fff; border-radius: 999px; cursor: pointer; font-size: 13px; }
.filters button.active { background: #9a3412; color: #fff; border-color: #9a3412; }
.list { display: grid; grid-template-columns: repeat(auto-fill, minmax(320px, 1fr)); gap: 12px; }
.ticket { display: flex; align-items: center; gap: 14px; padding: 14px 16px; background: #fff; border: 1px solid #eee7dc; border-radius: 14px; }
.ticket.s-called { border-color: #fbbf24; background: #fffbeb; }
.ticket.s-seated { border-color: #86efac; background: #f0fdf4; }
.no { font-size: 26px; font-weight: 800; color: #9a3412; min-width: 76px; }
.info { flex: 1; min-width: 0; }
.line { display: flex; align-items: center; gap: 8px; margin-bottom: 4px; }
.muted { color: #6b7280; font-size: 12px; }
.badge { font-size: 11px; padding: 2px 8px; border-radius: 999px; background: #f3f4f6; color: #4b5563; }
.ops { display: flex; gap: 6px; flex-wrap: wrap; justify-content: flex-end; }
.small-btn { padding: 6px 11px; border: 1px solid #e5e7eb; background: #fff; border-radius: 8px; cursor: pointer; font-size: 12px; }
.primary-btn { background: #c2410c; color: #fff; border-color: #c2410c; }
.danger { color: #b91c1c; }
.error { color: #b91c1c; font-size: 13px; margin-bottom: 10px; }
</style>

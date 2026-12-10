<template>
  <div class="queue-page">
    <header class="head">
      <div>
        <h1>好美味 · 排队取号</h1>
        <p class="sub">取号后在店内等待叫号</p>
      </div>
      <RouterLink v-if="tableToken" :to="`/?t=${tableToken}`" class="link-btn">返回点餐</RouterLink>
    </header>

    <section v-if="!ticket" class="card">
      <div class="row">
        <label>姓名</label>
        <input v-model.trim="form.name" maxlength="50" placeholder="选填" />
      </div>
      <div class="row">
        <label>手机号</label>
        <input v-model.trim="form.phone" maxlength="32" placeholder="选填，便于叫号联系" />
      </div>
      <div class="row">
        <label>用餐人数</label>
        <input v-model.number="form.diners" type="number" min="1" max="50" />
      </div>
      <button class="primary" :disabled="submitting || !form.diners" @click="takeNumber">
        {{ submitting ? '取号中...' : '取号' }}
      </button>
      <div v-if="error" class="error">{{ error }}</div>
    </section>

    <section v-else class="card ticket">
      <div class="label">您的号码</div>
      <div class="no">{{ ticket.ticketNo }}</div>
      <div class="status" :class="`s-${ticket.status.toLowerCase()}`">{{ statusLabel(ticket.status) }}</div>
      <div class="muted">{{ ticket.diners }} 人 · 取号时间 {{ formatTime(ticket.createdAt) }}</div>
      <div class="tip">{{ tip }}</div>
      <button @click="reset">重新取号</button>
      <div v-if="error" class="error">{{ error }}</div>
    </section>
  </div>
</template>

<script setup>
import { computed, onMounted, onUnmounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { api } from '../services/api'

const STORAGE_KEY = 'haomei_queue_ticket'
const route = useRoute()
const tableToken = computed(() => route.query.t || route.query.tableToken || '')

const form = reactive({ name: '', phone: '', diners: 2 })
const ticket = ref(null)
const submitting = ref(false)
const error = ref('')
let timer = null

function statusLabel(status) {
  return { WAITING: '等待叫号', CALLED: '请就位', SEATED: '已入座', CANCELLED: '已取消' }[status] || status
}

const tip = computed(() => {
  if (!ticket.value) return ''
  return {
    WAITING: '请留意叫号，前方号码办理后会叫到您',
    CALLED: '已叫到您的号码，请尽快到前台就座',
    SEATED: '已为您安排座位，祝用餐愉快',
    CANCELLED: '排队已取消，如需用餐可重新取号'
  }[ticket.value.status] || ''
})

function formatTime(value) {
  if (!value) return '--'
  return new Date(value).toLocaleString('zh-CN', { hour12: false })
}

async function takeNumber() {
  error.value = ''
  if (!form.diners || form.diners < 1) {
    error.value = '请填写用餐人数'
    return
  }
  submitting.value = true
  try {
    const { data } = await api.post('/api/queue', {
      name: form.name,
      phone: form.phone,
      diners: form.diners
    })
    ticket.value = data
    localStorage.setItem(STORAGE_KEY, String(data.id))
    startPolling()
  } catch (e) {
    error.value = e?.response?.data?.message || '取号失败，请稍后重试'
  } finally {
    submitting.value = false
  }
}

async function refresh() {
  if (!ticket.value) return
  try {
    const { data } = await api.get(`/api/queue/${ticket.value.id}`)
    ticket.value = data
  } catch (e) {
    // 轮询失败不打断页面
  }
}

function reset() {
  localStorage.removeItem(STORAGE_KEY)
  ticket.value = null
  error.value = ''
  stopPolling()
}

function startPolling() {
  stopPolling()
  timer = setInterval(refresh, 5000)
}

function stopPolling() {
  if (timer) {
    clearInterval(timer)
    timer = null
  }
}

onMounted(async () => {
  const saved = localStorage.getItem(STORAGE_KEY)
  if (saved) {
    try {
      const { data } = await api.get(`/api/queue/${saved}`)
      ticket.value = data
      if (data.status === 'WAITING' || data.status === 'CALLED') startPolling()
    } catch (e) {
      localStorage.removeItem(STORAGE_KEY)
    }
  }
})

onUnmounted(stopPolling)
</script>

<style scoped>
.queue-page { max-width: 520px; margin: 0 auto; padding: 28px 18px 48px; }
.head { display: flex; justify-content: space-between; align-items: flex-start; margin-bottom: 18px; }
h1 { margin: 0 0 6px; font-size: 22px; }
.sub { margin: 0; color: #6b7280; font-size: 13px; }
.link-btn { color: #b45309; text-decoration: none; font-size: 13px; }
.card { background: #fff; border: 1px solid #eee7dc; border-radius: 16px; padding: 20px; box-shadow: 0 10px 30px rgba(120, 90, 50, 0.08); }
.row { display: flex; align-items: center; gap: 10px; margin-bottom: 12px; }
.row label { min-width: 72px; color: #6b7280; font-size: 13px; }
.row input { flex: 1; padding: 9px 11px; border: 1px solid #e5e7eb; border-radius: 9px; font-size: 14px; }
.primary { width: 100%; padding: 11px; border: none; border-radius: 10px; background: #c2410c; color: #fff; font-size: 15px; cursor: pointer; }
.primary:disabled { opacity: .6; cursor: not-allowed; }
.ticket { text-align: center; }
.label { color: #6b7280; font-size: 13px; }
.no { font-size: 64px; font-weight: 800; letter-spacing: 3px; color: #9a3412; margin: 8px 0; }
.status { display: inline-block; padding: 4px 12px; border-radius: 999px; background: #f3f4f6; font-size: 13px; }
.s-called { background: #fef3c7; color: #92400e; }
.s-seated { background: #dcfce7; color: #166534; }
.s-cancelled { background: #f3f4f6; color: #6b7280; }
.muted { color: #6b7280; font-size: 12px; margin-top: 10px; }
.tip { margin: 14px 0; color: #92400e; font-size: 13px; }
button { padding: 9px 16px; margin: 0 4px; border: 1px solid #e5e7eb; background: #fff; border-radius: 9px; cursor: pointer; }
.error { margin-top: 10px; color: #b91c1c; font-size: 13px; }
</style>

<template>
  <div class="page">
    <header class="head">
      <div>
        <h1>后厨看板</h1>
        <p class="sub">待制作 {{ pending.length }} · 制作中 {{ cooking.length }} · 每 15 秒自动刷新</p>
      </div>
      <div class="actions">
        <button @click="fetchKds" :disabled="loading">刷新</button>
        <RouterLink to="/admin/orders" class="link-btn">订单历史</RouterLink>
        <RouterLink to="/admin" class="link-btn">返回后台</RouterLink>
      </div>
    </header>

    <div v-if="error" class="error">{{ error }}</div>
    <div v-if="notice" class="notice">{{ notice }}</div>

    <section class="transfer">
      <span class="transfer-title">并桌 / 转台</span>
      <input v-model.number="transferFrom" type="number" min="1" placeholder="源桌号" />
      <span>→</span>
      <input v-model.number="transferTo" type="number" min="1" placeholder="目标桌号" />
      <button :disabled="transferring || !transferFrom || !transferTo" @click="doTransfer">
        {{ transferring ? '处理中...' : '确认并桌' }}
      </button>
      <span class="muted">把源桌台进行中的订单并入目标桌台（转台）</span>
    </section>

    <div class="board">
      <section class="column">
        <h2>待制作 <span class="count">{{ pending.length }}</span></h2>
        <div v-if="!pending.length" class="empty">暂无待制作订单</div>
        <article v-for="o in pending" :key="o.id" class="ticket" :class="{ urgent: o.urgent }">
          <div class="ticket-head">
            <strong>#{{ o.id }}</strong>
            <span>桌 {{ o.tableNo }}</span>
            <span>{{ o.diners }} 人</span>
            <span v-if="o.urgent" class="badge">加急</span>
          </div>
          <div class="ticket-meta">
            <span>{{ formatTime(o.createdAt) }}</span>
            <span :class="{ overdue: elapsed(o) >= 20 }">已等待 {{ elapsed(o) }} 分钟</span>
          </div>
          <div class="ticket-items">
            <div v-for="(item, idx) in o.items" :key="idx" class="item-line">
              <span>{{ item.dishName }}（{{ item.portion === 'LARGE' ? '大份' : '小份' }}）</span>
              <span>× {{ item.quantity }}</span>
            </div>
          </div>
          <div v-if="o.remark" class="ticket-remark">备注：{{ o.remark }}</div>
          <div v-if="o.customerName" class="ticket-remark">顾客：{{ o.customerName }}</div>
          <div class="ticket-actions">
            <button class="primary" :disabled="actingId === o.id" @click="setStatus(o, 'COOKING')">开始制作</button>
            <button v-if="!o.urgent" :disabled="actingId === o.id" @click="setUrgent(o, true)">催菜</button>
            <button v-else :disabled="actingId === o.id" @click="setUrgent(o, false)">取消催菜</button>
          </div>
        </article>
      </section>

      <section class="column">
        <h2>制作中 <span class="count">{{ cooking.length }}</span></h2>
        <div v-if="!cooking.length" class="empty">暂无制作中订单</div>
        <article v-for="o in cooking" :key="o.id" class="ticket cooking" :class="{ urgent: o.urgent }">
          <div class="ticket-head">
            <strong>#{{ o.id }}</strong>
            <span>桌 {{ o.tableNo }}</span>
            <span>{{ o.diners }} 人</span>
            <span v-if="o.urgent" class="badge">加急</span>
          </div>
          <div class="ticket-meta">
            <span>{{ formatTime(o.createdAt) }}</span>
            <span>已等待 {{ elapsed(o) }} 分钟</span>
          </div>
          <div class="ticket-items">
            <div v-for="(item, idx) in o.items" :key="idx" class="item-line">
              <span>{{ item.dishName }}（{{ item.portion === 'LARGE' ? '大份' : '小份' }}）</span>
              <span>× {{ item.quantity }}</span>
            </div>
          </div>
          <div v-if="o.remark" class="ticket-remark">备注：{{ o.remark }}</div>
          <div class="ticket-actions">
            <button class="primary" :disabled="actingId === o.id" @click="setStatus(o, 'COMPLETED')">出餐完成</button>
            <button v-if="!o.urgent" :disabled="actingId === o.id" @click="setUrgent(o, true)">催菜</button>
            <button v-else :disabled="actingId === o.id" @click="setUrgent(o, false)">取消催菜</button>
          </div>
        </article>
      </section>
    </div>

    <section class="soldout">
      <div class="section-head">
        <h2>菜品沽清</h2>
        <button class="small-btn" @click="fetchDishes" :disabled="dishLoading">刷新菜品</button>
      </div>
      <div class="dish-grid">
        <div v-for="dish in dishes" :key="dish.id" class="dish-row">
          <span class="dish-name">{{ dish.name }}</span>
          <span :class="dish.available ? 'ok' : 'off'">{{ dish.available ? '在售' : '已沽清' }}</span>
          <button class="small-btn" :disabled="dishActingId === dish.id" @click="toggleDish(dish)">
            {{ dish.available ? '沽清' : '恢复' }}
          </button>
        </div>
      </div>
    </section>
  </div>
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { api } from '../services/api.js'

const router = useRouter()
const orders = ref([])
const dishes = ref([])
const loading = ref(false)
const dishLoading = ref(false)
const dishActingId = ref(null)
const actingId = ref(null)
const error = ref('')
const notice = ref('')
const transferFrom = ref(null)
const transferTo = ref(null)
const transferring = ref(false)
const nowTick = ref(Date.now())
let refreshTimer = null
let tickTimer = null

const pending = computed(() => orders.value.filter((o) => o.status === 'PENDING'))
const cooking = computed(() => orders.value.filter((o) => o.status === 'COOKING'))

function formatTime(value) {
  return value ? new Date(value).toLocaleTimeString() : '--'
}

function elapsed(order) {
  if (!order?.createdAt) return 0
  const diff = nowTick.value - new Date(order.createdAt).getTime()
  return Math.max(0, Math.floor(diff / 60000))
}

function handleUnauthorized(e) {
  if (e?.response?.status === 401) {
    router.replace('/admin')
    return true
  }
  return false
}

async function fetchKds() {
  loading.value = true
  error.value = ''
  try {
    const { data } = await api.get('/api/admin/orders/kds')
    orders.value = Array.isArray(data) ? data : []
  } catch (e) {
    if (handleUnauthorized(e)) return
    error.value = e?.response?.data?.message || '加载后厨订单失败'
  } finally {
    loading.value = false
  }
}

async function fetchDishes() {
  dishLoading.value = true
  try {
    const { data } = await api.get('/api/admin/dishes')
    dishes.value = Array.isArray(data) ? data : []
  } catch (e) {
    if (handleUnauthorized(e)) return
    error.value = e?.response?.data?.message || '加载菜品失败'
  } finally {
    dishLoading.value = false
  }
}

async function setStatus(order, status) {
  actingId.value = order.id
  error.value = ''
  notice.value = ''
  try {
    await api.patch(`/api/admin/orders/${order.id}/status`, { status })
    notice.value = status === 'COOKING' ? `订单 #${order.id} 开始制作` : `订单 #${order.id} 已出餐`
    await fetchKds()
  } catch (e) {
    if (handleUnauthorized(e)) return
    error.value = e?.response?.data?.message || '更新订单状态失败'
  } finally {
    actingId.value = null
  }
}

async function setUrgent(order, urgent) {
  actingId.value = order.id
  error.value = ''
  notice.value = ''
  try {
    await api.patch(`/api/admin/orders/${order.id}/tags`, { tags: order.tags || [], urgent })
    notice.value = urgent ? `订单 #${order.id} 已标记加急` : `订单 #${order.id} 已取消加急`
    await fetchKds()
  } catch (e) {
    if (handleUnauthorized(e)) return
    error.value = e?.response?.data?.message || '更新加急状态失败'
  } finally {
    actingId.value = null
  }
}

async function toggleDish(dish) {
  dishActingId.value = dish.id
  error.value = ''
  notice.value = ''
  try {
    const { data } = await api.patch(`/api/admin/dishes/${dish.id}/availability`, {
      available: !dish.available
    })
    notice.value = `菜品「${dish.name}」${data.available ? '已恢复在售' : '已沽清'}`
    await fetchDishes()
  } catch (e) {
    if (handleUnauthorized(e)) return
    error.value = e?.response?.data?.message || '更新菜品状态失败'
  } finally {
    dishActingId.value = null
  }
}

async function doTransfer() {
  if (!transferFrom.value || !transferTo.value) return
  if (!window.confirm(`确认把桌 ${transferFrom.value} 的进行中订单转到桌 ${transferTo.value}？`)) return
  transferring.value = true
  error.value = ''
  notice.value = ''
  try {
    const { data } = await api.post('/api/admin/orders/table-transfer', {
      fromTableNo: transferFrom.value,
      toTableNo: transferTo.value
    })
    notice.value = `已并桌 ${data?.updated ?? 0} 笔订单`
    transferFrom.value = null
    transferTo.value = null
    await fetchKds()
  } catch (e) {
    if (handleUnauthorized(e)) return
    error.value = e?.response?.data?.message || '并桌失败'
  } finally {
    transferring.value = false
  }
}

onMounted(() => {
  if (!localStorage.getItem('haomei_admin_token')) {
    router.replace('/admin')
    return
  }
  fetchKds()
  fetchDishes()
  refreshTimer = setInterval(fetchKds, 15000)
  tickTimer = setInterval(() => {
    nowTick.value = Date.now()
  }, 30000)
})

onUnmounted(() => {
  if (refreshTimer) clearInterval(refreshTimer)
  if (tickTimer) clearInterval(tickTimer)
})
</script>

<style scoped>
.page {
  min-height: 100vh;
  padding: 24px;
  background: #f6f7f9;
  color: #111827;
  font-family: system-ui, -apple-system, 'Segoe UI', sans-serif;
}

.head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 16px;
  flex-wrap: wrap;
}

h1 {
  margin: 0;
  font-size: 24px;
}

h2 {
  margin: 0 0 12px;
  font-size: 16px;
}

.sub {
  margin: 6px 0 0;
  color: #6b7280;
  font-size: 13px;
}

.actions {
  display: flex;
  gap: 8px;
  align-items: center;
}

button,
input {
  border: 1px solid #d1d5db;
  border-radius: 8px;
  background: #fff;
  padding: 7px 12px;
  font-size: 13px;
  cursor: pointer;
}

input {
  width: 90px;
  cursor: text;
}

button:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.link-btn {
  border: 1px solid #d1d5db;
  border-radius: 8px;
  padding: 7px 12px;
  color: #111827;
  text-decoration: none;
  font-size: 13px;
  background: #fff;
}

.error,
.notice {
  margin-bottom: 12px;
  padding: 10px 12px;
  border-radius: 8px;
  font-size: 13px;
}

.error {
  background: #fef2f2;
  color: #b91c1c;
}

.notice {
  background: #ecfdf5;
  color: #047857;
}

.transfer {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  background: #fff;
  border: 1px solid #e5e7eb;
  border-radius: 10px;
  padding: 12px 14px;
  margin-bottom: 16px;
  font-size: 13px;
}

.transfer-title {
  font-weight: 600;
}

.board {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
  align-items: start;
}

.column {
  background: #fff;
  border: 1px solid #e5e7eb;
  border-radius: 12px;
  padding: 14px;
  min-height: 200px;
}

.count {
  color: #2563eb;
  font-size: 14px;
}

.ticket {
  border: 1px solid #e5e7eb;
  border-left: 4px solid #f59e0b;
  border-radius: 10px;
  padding: 10px 12px;
  margin-bottom: 10px;
  background: #fffdf7;
}

.ticket.cooking {
  border-left-color: #3b82f6;
  background: #f8fbff;
}

.ticket.urgent {
  border-left-color: #dc2626;
  box-shadow: 0 0 0 2px #fee2e2 inset;
}

.ticket-head {
  display: flex;
  gap: 10px;
  align-items: center;
  font-size: 14px;
  flex-wrap: wrap;
}

.badge {
  background: #dc2626;
  color: #fff;
  border-radius: 999px;
  padding: 1px 8px;
  font-size: 12px;
}

.ticket-meta {
  display: flex;
  gap: 14px;
  color: #6b7280;
  font-size: 12px;
  margin: 6px 0;
}

.overdue {
  color: #dc2626;
  font-weight: 600;
}

.ticket-items {
  border-top: 1px dashed #e5e7eb;
  border-bottom: 1px dashed #e5e7eb;
  padding: 6px 0;
  margin-bottom: 6px;
}

.item-line {
  display: flex;
  justify-content: space-between;
  font-size: 13px;
  padding: 2px 0;
}

.ticket-remark {
  font-size: 12px;
  color: #475569;
  margin-bottom: 4px;
}

.ticket-actions {
  display: flex;
  gap: 8px;
  margin-top: 8px;
}

.ticket-actions .primary {
  background: #2563eb;
  color: #fff;
  border-color: #2563eb;
}

.empty {
  color: #9ca3af;
  font-size: 13px;
  padding: 12px 0;
}

.soldout {
  margin-top: 16px;
  background: #fff;
  border: 1px solid #e5e7eb;
  border-radius: 12px;
  padding: 14px;
}

.section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
}

.dish-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
  gap: 8px;
}

.dish-row {
  display: flex;
  align-items: center;
  gap: 10px;
  border: 1px solid #f1f5f9;
  border-radius: 8px;
  padding: 8px 10px;
  font-size: 13px;
}

.dish-name {
  flex: 1;
}

.ok {
  color: #047857;
}

.off {
  color: #b91c1c;
}

.small-btn {
  padding: 5px 10px;
  font-size: 12px;
}

.muted {
  color: #6b7280;
  font-size: 12px;
}

@media (max-width: 900px) {
  .board {
    grid-template-columns: 1fr;
  }
}
</style>

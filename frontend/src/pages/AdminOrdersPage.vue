<template>
  <div class="page">
    <header class="head">
      <div>
        <h1>订单历史</h1>
        <p class="sub">共 {{ total }} 笔订单</p>
        <p v-if="summary" class="range-line">
          筛选汇总：营业额 <b>¥ {{ summary.revenue }}</b> · 已支付 {{ summary.paidOrders }} 单 · 总订单 {{ summary.totalOrders }} 单 · 客单价 <b>¥ {{ summary.averageOrderValue }}</b>
        </p>
      </div>
      <div class="actions">
        <select v-model="status" class="status-select" @change="applyFilters">
          <option value="">全部状态</option>
          <option value="WAIT_PAY">待支付</option>
          <option value="PENDING">待制作</option>
          <option value="COOKING">制作中</option>
          <option value="COMPLETED">已完成</option>
          <option value="CANCELLED">已取消</option>
        </select>
        <select v-model="paymentStatus" class="payment-select" @change="applyFilters">
          <option value="">全部支付状态</option>
          <option value="UNPAID">未支付</option>
          <option value="PAYING">支付中</option>
          <option value="PAID">已支付</option>
          <option value="FAILED">支付失败</option>
          <option value="EXPIRED">已超时</option>
        </select>
        <input
          v-model.trim="keyword"
          class="filter-input keyword-input"
          type="text"
          placeholder="订单号 / 桌号"
          @keyup.enter="applyFilters"
        />
        <input v-model="from" class="filter-input" type="date" @change="applyFilters" />
        <span class="date-sep">至</span>
        <input v-model="to" class="filter-input" type="date" @change="applyFilters" />
        <select v-model="sort" class="sort-select" @change="applyFilters">
          <option value="createdAt,desc">时间（新→旧）</option>
          <option value="createdAt,asc">时间（旧→新）</option>
          <option value="amount,desc">金额（高→低）</option>
          <option value="amount,asc">金额（低→高）</option>
        </select>
        <select v-model.number="size" class="size-select" @change="applyFilters">
          <option :value="10">每页 10 条</option>
          <option :value="20">每页 20 条</option>
          <option :value="50">每页 50 条</option>
        </select>
        <button @click="applyFilters" :disabled="loading">查询</button>
        <button @click="resetFilters" :disabled="loading">重置</button>
        <button @click="fetchOrders" :disabled="loading">刷新</button>
        <button class="export-btn" @click="exportCsv" :disabled="exporting || loading">
          {{ exporting ? '导出中...' : '导出 CSV' }}
        </button>
        <RouterLink to="/admin" class="link-btn">返回后台</RouterLink>
      </div>
    </header>

    <div v-if="error" class="error">{{ error }}</div>

    <section class="panel">
      <table v-if="orders.length">
        <thead>
          <tr>
            <th>订单号</th>
            <th>桌号</th>
            <th>下单时间</th>
            <th>人数</th>
            <th>金额</th>
            <th>支付状态</th>
            <th>订单状态</th>
            <th>操作</th>
            <th></th>
          </tr>
        </thead>
        <tbody>
          <template v-for="o in orders" :key="o.id">
            <tr>
              <td data-label="订单号">#{{ o.id }}</td>
              <td data-label="桌号">{{ o.tableNo }}</td>
              <td data-label="下单时间">{{ formatTime(o.createdAt) }}</td>
              <td data-label="人数">{{ o.diners }}</td>
              <td data-label="金额">¥ {{ o.amount }}</td>
              <td data-label="支付状态">{{ paymentLabel(o.paymentStatus) }}</td>
              <td data-label="订单状态"><span class="tag" :class="o.status">{{ statusLabel(o.status) }}</span></td>
              <td class="row-actions" data-label="操作">
                <template v-if="!isFinalStatus(o.status)">
                  <button class="small-btn primary-btn" :disabled="actingId === o.id" @click="updateStatus(o, 'COMPLETED')">完成</button>
                  <button class="small-btn danger-btn" :disabled="actingId === o.id" @click="updateStatus(o, 'CANCELLED')">取消</button>
                </template>
                <span v-else class="muted">--</span>
              </td>
              <td data-label="详情">
                <button class="detail-btn" @click="toggle(o.id)">
                  {{ expanded[o.id] ? '收起' : '详情' }}
                </button>
              </td>
            </tr>
            <tr v-if="expanded[o.id]" class="detail-row">
              <td colspan="9">
                <div class="detail">
                  <div v-for="(item, idx) in o.items" :key="idx" class="item">
                    {{ item.dishName }}（{{ item.portion === 'LARGE' ? '大份' : '小份' }}）
                    × {{ item.quantity }}　¥ {{ item.totalPrice }}
                  </div>
                  <div v-if="o.customerName" class="muted">顾客：{{ o.customerName }}</div>
                  <div v-if="o.remark" class="muted">备注：{{ o.remark }}</div>
                  <div class="pay-meta">
                    <span>支付方式：{{ payMethodLabel(o.paymentMethod) }}</span>
                    <span>支付状态：{{ paymentLabel(o.paymentStatus) }}</span>
                    <span>已支付：{{ o.paid ? '是' : '否' }}</span>
                    <span v-if="o.paymentStartedAt">支付发起：{{ formatTime(o.paymentStartedAt) }}</span>
                    <span v-if="o.paymentAttemptId">支付单号：{{ o.paymentAttemptId }}</span>
                  </div>
                </div>
              </td>
            </tr>
          </template>
        </tbody>
      </table>
      <div v-else-if="!loading" class="empty">暂无订单</div>
      <div v-if="loading" class="empty">加载中...</div>
    </section>

    <div class="pager">
      <button :disabled="page <= 0 || loading" @click="goPrev">上一页</button>
      <span>第 {{ page + 1 }} / {{ Math.max(totalPages, 1) }} 页</span>
      <button :disabled="page >= totalPages - 1 || loading" @click="goNext">下一页</button>
    </div>
  </div>
</template>

<script setup>
import { onMounted, onUnmounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { api } from '../services/api.js'
import { useHaomeiStore } from '../store/haomei.js'

const router = useRouter()
const store = useHaomeiStore()
const orders = ref([])
const total = ref(0)
const totalPages = ref(0)
const page = ref(0)
const size = ref(20)
const sort = ref('createdAt,desc')
const status = ref('')
const paymentStatus = ref('')
const keyword = ref('')
const from = ref('')
const to = ref('')
const loading = ref(false)
const exporting = ref(false)
const actingId = ref(null)
const error = ref('')
const expanded = ref({})
const summary = ref(null)

const statusLabels = {
  WAIT_PAY: '待支付',
  PENDING: '待制作',
  COOKING: '制作中',
  COMPLETED: '已完成',
  CANCELLED: '已取消'
}

const paymentLabels = {
  UNPAID: '未支付',
  PAYING: '支付中',
  PAID: '已支付',
  FAILED: '支付失败',
  EXPIRED: '已超时'
}

function statusLabel(value) {
  return statusLabels[value] || value || '--'
}

function paymentLabel(value) {
  return paymentLabels[value] || value || '--'
}

const payMethodLabels = {
  WECHAT: '微信支付',
  ALIPAY: '支付宝',
  CASH: '现金',
  UNPAID: '未支付'
}

function payMethodLabel(value) {
  return payMethodLabels[value] || value || '--'
}

function isFinalStatus(value) {
  return value === 'COMPLETED' || value === 'CANCELLED'
}

function formatTime(value) {
  if (!value) return '--'
  return new Date(value).toLocaleString()
}

function filterParams() {
  const params = {}
  if (status.value) params.status = status.value
  if (paymentStatus.value) params.paymentStatus = paymentStatus.value
  if (keyword.value) params.keyword = keyword.value
  if (from.value) params.from = from.value
  if (to.value) params.to = to.value
  return params
}

async function fetchOrders() {
  loading.value = true
  error.value = ''
  try {
    const params = { page: page.value, size: size.value, sort: sort.value, ...filterParams() }
    const { data } = await api.get('/api/admin/orders', { params })
    orders.value = data?.items || []
    total.value = data?.total || 0
    totalPages.value = data?.totalPages || 0
    fetchOrderSummary()
  } catch (e) {
    if (e?.response?.status === 401) {
      router.replace('/admin')
      return
    }
    error.value = e?.response?.data?.message || e?.message || '加载订单失败'
  } finally {
    loading.value = false
  }
}

async function fetchOrderSummary() {
  try {
    const { data } = await api.get('/api/admin/orders/summary', { params: filterParams() })
    summary.value = data
  } catch (e) {
    summary.value = null
  }
}

async function updateStatus(order, nextStatus) {
  const action = nextStatus === 'COMPLETED' ? '完成' : '取消'
  if (!window.confirm(`确认${action}订单 #${order.id}？`)) return
  actingId.value = order.id
  error.value = ''
  try {
    await api.patch(`/api/admin/orders/${order.id}/status`, { status: nextStatus })
    await fetchOrders()
  } catch (e) {
    if (e?.response?.status === 401) {
      router.replace('/admin')
      return
    }
    error.value = e?.response?.data?.message || `订单${action}失败`
  } finally {
    actingId.value = null
  }
}

async function exportCsv() {
  exporting.value = true
  error.value = ''
  try {
    const { data } = await api.get('/api/admin/orders/export', {
      params: { sort: sort.value, ...filterParams() },
      responseType: 'blob'
    })
    const url = URL.createObjectURL(data)
    const link = document.createElement('a')
    link.href = url
    link.download = `orders-${new Date().toISOString().slice(0, 10)}.csv`
    link.click()
    URL.revokeObjectURL(url)
  } catch (e) {
    if (e?.response?.status === 401) {
      router.replace('/admin')
      return
    }
    error.value = '导出失败，请稍后重试'
  } finally {
    exporting.value = false
  }
}

function applyFilters() {
  page.value = 0
  expanded.value = {}
  fetchOrders()
}

function resetFilters() {
  status.value = ''
  paymentStatus.value = ''
  keyword.value = ''
  from.value = ''
  to.value = ''
  applyFilters()
}

function goPrev() {
  if (page.value <= 0) return
  page.value -= 1
  fetchOrders()
}

function goNext() {
  if (page.value >= totalPages.value - 1) return
  page.value += 1
  fetchOrders()
}

function toggle(id) {
  expanded.value[id] = !expanded.value[id]
}

function onUnauthorized() {
  router.replace('/admin')
}

// 订单实时变化（WebSocket 推送到 store）时自动刷新，400ms 去抖
let orderRefreshTimer = null
const stopOrderWatch = watch(
  () => store.adminOrders,
  () => {
    if (orderRefreshTimer) clearTimeout(orderRefreshTimer)
    orderRefreshTimer = setTimeout(() => {
      fetchOrders()
    }, 400)
  },
  { deep: true }
)

onMounted(() => {
  if (!localStorage.getItem('haomei_admin_token')) {
    router.replace('/admin')
    return
  }
  window.addEventListener('haomei:unauthorized', onUnauthorized)
  store.connectRealtime('admin')
  fetchOrders()
})

onUnmounted(() => {
  window.removeEventListener('haomei:unauthorized', onUnauthorized)
  stopOrderWatch()
  if (orderRefreshTimer) clearTimeout(orderRefreshTimer)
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
}

h1 {
  margin: 0;
  font-size: 24px;
}

.sub {
  margin: 6px 0 0;
  color: #6b7280;
  font-size: 13px;
}

.range-line {
  margin: 6px 0 0;
  color: #475569;
  font-size: 13px;
}

.range-line b {
  color: #0f172a;
}

.actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  flex-wrap: wrap;
  gap: 8px;
}

select,
button,
.filter-input {
  border: 1px solid #d1d5db;
  border-radius: 8px;
  background: #fff;
  padding: 7px 12px;
  font-size: 13px;
  cursor: pointer;
}

.filter-input {
  color: #111827;
}

.keyword-input {
  width: 140px;
  cursor: text;
}

.date-sep {
  font-size: 12px;
  color: #6b7280;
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

.error {
  margin-bottom: 12px;
  padding: 10px 12px;
  border-radius: 8px;
  background: #fef2f2;
  color: #b91c1c;
  font-size: 13px;
}

.panel {
  background: #fff;
  border: 1px solid #e5e7eb;
  border-radius: 12px;
  overflow: hidden;
}

table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}

th,
td {
  padding: 10px 12px;
  border-bottom: 1px solid #f1f5f9;
  text-align: left;
  white-space: nowrap;
}

th {
  background: #f9fafb;
  color: #6b7280;
  font-weight: 500;
}

tbody tr:hover {
  background: #fafafa;
}

.tag {
  display: inline-block;
  padding: 2px 8px;
  border-radius: 999px;
  background: #eef2ff;
  color: #4338ca;
  font-size: 12px;
}

.tag.COMPLETED {
  background: #ecfdf5;
  color: #047857;
}

.tag.CANCELLED {
  background: #f3f4f6;
  color: #6b7280;
}

.tag.COOKING {
  background: #fff7ed;
  color: #c2410c;
}

.tag.WAIT_PAY {
  background: #fef2f2;
  color: #b91c1c;
}

.detail-btn {
  padding: 3px 10px;
  font-size: 12px;
}

.row-actions {
  display: flex;
  gap: 6px;
}

.small-btn {
  padding: 3px 10px;
  font-size: 12px;
}

.primary-btn {
  border-color: #a5b4fc;
  color: #4338ca;
}

.danger-btn {
  border-color: #fca5a5;
  color: #b91c1c;
}

.pay-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin-top: 4px;
  color: #6b7280;
}

.detail-row td {
  background: #fafafa;
  white-space: normal;
}

.detail {
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: 13px;
}

.item {
  color: #374151;
}

.muted {
  color: #6b7280;
}

.empty {
  padding: 40px;
  text-align: center;
  color: #9ca3af;
  font-size: 13px;
}

.pager {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12px;
  margin-top: 16px;
  font-size: 13px;
  color: #6b7280;
}

@media (max-width: 720px) {
  .page {
    padding: 16px 12px;
  }

  .head {
    flex-direction: column;
    align-items: flex-start;
  }

  .actions {
    justify-content: flex-start;
  }

  table,
  thead,
  tbody,
  tr,
  td {
    display: block;
    width: 100%;
  }

  thead {
    display: none;
  }

  tbody tr {
    padding: 10px 12px;
    border-bottom: 1px solid #e5e7eb;
  }

  td {
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 3px 0;
    border: none;
    white-space: normal;
  }

  td::before {
    content: attr(data-label);
    min-width: 76px;
    flex-shrink: 0;
    color: #6b7280;
  }

  .detail-row {
    padding: 0 12px 10px;
  }

  .detail-row td {
    display: block;
    background: #fafafa;
    border-radius: 8px;
    padding: 8px 10px;
  }

  .detail-row td::before {
    content: none;
  }
}
</style>

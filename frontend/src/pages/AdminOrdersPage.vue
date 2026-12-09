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
          placeholder="订单号 / 桌号 / 顾客"
          @keyup.enter="applyFilters"
        />
        <input v-model="from" class="filter-input" type="date" @change="applyFilters" />
        <span class="date-sep">至</span>
        <input v-model="to" class="filter-input" type="date" @change="applyFilters" />
        <div class="quick-group">
          <button class="quick-btn" :class="{ active: activeRange === 'today' }" @click="applyQuickRange(1)">今天</button>
          <button class="quick-btn" :class="{ active: activeRange === '7d' }" @click="applyQuickRange(7)">近 7 天</button>
          <button class="quick-btn" :class="{ active: activeRange === '30d' }" @click="applyQuickRange(30)">近 30 天</button>
          <button class="quick-btn" :disabled="!from && !to" @click="clearRange">清除日期</button>
        </div>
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
        <button class="export-btn" @click="exportCsv()" :disabled="exporting || loading">
          {{ exporting ? '导出中...' : '导出 CSV' }}
        </button>
        <RouterLink to="/admin" class="link-btn">返回后台</RouterLink>
      </div>
    </header>

    <div v-if="error" class="error">{{ error }}</div>
    <div v-if="notice" class="notice">{{ notice }}</div>

    <div class="status-tabs">
      <button
        v-for="tab in statusTabs"
        :key="tab.value || 'ALL'"
        class="status-tab"
        :class="{ active: status === tab.value }"
        @click="selectStatus(tab.value)"
      >
        {{ tab.label }}<span class="tab-count">{{ tab.count }}</span>
      </button>
    </div>

    <div class="batch-bar" :class="{ empty: !selectedIds.length }">
      <span>已选 <b>{{ selectedIds.length }}</b> 笔未完成订单</span>
      <button class="small-btn" :disabled="batchLoading || loading" @click="selectAllFiltered">全选筛选结果</button>
      <template v-if="selectedIds.length">
        <button class="small-btn" :disabled="batchLoading" @click="batchUpdate('COOKING')">批量开始制作</button>
        <button class="small-btn primary-btn" :disabled="batchLoading" @click="batchUpdate('COMPLETED')">批量完成</button>
        <button class="small-btn danger-btn" :disabled="batchLoading" @click="batchUpdate('CANCELLED')">批量取消</button>
        <button class="small-btn" :disabled="batchLoading || printLoading" @click="printSelectedReceipts">
          {{ printLoading ? '生成中...' : '批量打印小票' }}
        </button>
        <button class="small-btn" :disabled="batchLoading || exporting" @click="exportCsv(selectedIds)">
          {{ exporting ? '导出中...' : '导出选中' }}
        </button>
        <button class="small-btn" :disabled="batchLoading" @click="clearSelection">清空选择</button>
      </template>
    </div>

    <section class="panel">
      <table v-if="orders.length">
        <thead>
          <tr>
            <th class="check-col">
              <input
                type="checkbox"
                :checked="allSelected"
                :disabled="!selectableOrders.length || batchLoading"
                @change="toggleAll"
              />
            </th>
            <th>订单号</th>
            <th>桌号</th>
            <th class="sortable" @click="toggleSort('createdAt')">
              下单时间<span class="sort-indicator">{{ sortIndicator('createdAt') }}</span>
            </th>
            <th>人数</th>
            <th class="sortable" @click="toggleSort('amount')">
              金额<span class="sort-indicator">{{ sortIndicator('amount') }}</span>
            </th>
            <th>支付状态</th>
            <th>订单状态</th>
            <th>操作</th>
            <th></th>
          </tr>
        </thead>
        <tbody>
          <template v-for="o in orders" :key="o.id">
            <tr>
              <td class="check-col" data-label="选择">
                <input
                  type="checkbox"
                  :checked="isSelected(o.id)"
                  :disabled="isFinalStatus(o.status) || batchLoading"
                  @change="toggleSelect(o.id)"
                />
              </td>
              <td data-label="订单号">#{{ o.id }}</td>
              <td data-label="桌号">{{ o.tableNo }}</td>
              <td data-label="下单时间">{{ formatTime(o.createdAt) }}</td>
              <td data-label="人数">{{ o.diners }}</td>
              <td data-label="金额">¥ {{ o.amount }}</td>
              <td data-label="支付状态">{{ paymentLabel(o.paymentStatus) }}</td>
              <td data-label="订单状态"><span class="tag" :class="o.status">{{ statusLabel(o.status) }}</span></td>
              <td class="row-actions" data-label="操作">
                <template v-if="!isFinalStatus(o.status)">
                  <button
                    v-if="o.status === 'PENDING'"
                    class="small-btn"
                    :disabled="actingId === o.id"
                    @click="updateStatus(o, 'COOKING')"
                  >开始制作</button>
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
              <td colspan="10">
                <div class="detail">
                  <div class="detail-summary">
                    <span>下单：{{ formatTime(o.createdAt) }}</span>
                    <span v-if="o.paymentStartedAt">支付发起：{{ formatTime(o.paymentStartedAt) }}</span>
                    <span v-if="o.paidAt">支付完成：{{ formatTime(o.paidAt) }}（{{ payMethodLabel(o.paymentMethod) }}）</span>
                    <span v-if="o.completedAt">完成时间：{{ formatTime(o.completedAt) }}</span>
                    <span>当前状态：{{ statusLabel(o.status) }}</span>
                  </div>
                  <div v-for="(item, idx) in o.items" :key="idx" class="item item-line">
                    <span class="item-name">{{ item.dishName }}（{{ item.portion === 'LARGE' ? '大份' : '小份' }}）</span>
                    <span class="item-calc">{{ item.quantity }} × ¥ {{ item.unitPrice }} = ¥ {{ item.totalPrice }}</span>
                  </div>
                  <div class="detail-total">合计：¥ {{ o.amount }}，共 {{ itemCount(o) }} 件</div>
                  <div v-if="o.customerName" class="muted">顾客：{{ o.customerName }}</div>
                  <div v-if="o.remark" class="muted">备注：{{ o.remark }}</div>
                  <div class="pay-meta">
                    <span>支付方式：{{ payMethodLabel(o.paymentMethod) }}</span>
                    <span>支付状态：{{ paymentLabel(o.paymentStatus) }}</span>
                    <span>已支付：{{ o.paid ? '是' : '否' }}</span>
                    <span v-if="o.paymentAttemptId">支付单号：{{ o.paymentAttemptId }}</span>
                    <span v-if="o.handledBy">操作人：{{ o.handledBy }}</span>
                    <span v-if="o.cancelReason">取消原因：{{ o.cancelReason }}</span>
                  </div>
                  <div class="detail-actions">
                    <button class="small-btn primary-btn" @click="openReceipt(o.id)">查看小票</button>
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
      <button :disabled="page <= 0 || loading" @click="goFirst">首页</button>
      <button :disabled="page <= 0 || loading" @click="goPrev">上一页</button>
      <span>第 {{ page + 1 }} / {{ Math.max(totalPages, 1) }} 页</span>
      <button :disabled="page >= totalPages - 1 || loading" @click="goNext">下一页</button>
      <button :disabled="page >= totalPages - 1 || loading" @click="goLast">末页</button>
      <span class="page-jump">
        跳至
        <input
          v-model.number="jumpPage"
          class="page-input"
          type="number"
          min="1"
          :max="Math.max(totalPages, 1)"
          @keyup.enter="goToPage"
        />
        页
        <button :disabled="loading" @click="goToPage">跳转</button>
      </span>
    </div>

    <div v-if="receiptOpen" class="receipt-overlay" @click.self="closeReceipt">
      <div class="receipt-card">
        <div class="receipt-head">
          <h2>订单小票</h2>
          <button class="close-btn" @click="closeReceipt">×</button>
        </div>
        <div v-if="receiptLoading" class="empty">加载中...</div>
        <div v-else-if="receipt" class="receipt-print-area">
          <div class="receipt-title">好美餐厅</div>
          <div class="receipt-meta">
            <span>订单号：#{{ receipt.id }}</span>
            <span>桌号：{{ receipt.tableNo }}</span>
            <span>时间：{{ formatTime(receipt.createdAt) }}</span>
            <span v-if="receipt.customerName">顾客：{{ receipt.customerName }}</span>
            <span>人数：{{ receipt.diners }}</span>
          </div>
          <div class="receipt-items">
            <div v-for="(item, idx) in receipt.items" :key="idx" class="receipt-item">
              <span class="name">{{ item.dishName }}（{{ item.portion === 'LARGE' ? '大份' : '小份' }}）</span>
              <span class="qty">× {{ item.quantity }}</span>
              <span class="amt">¥ {{ item.totalPrice }}</span>
            </div>
          </div>
          <div class="receipt-total">合计：¥ {{ receipt.amount }}</div>
          <div class="receipt-meta">
            <span>支付方式：{{ payMethodLabel(receipt.paymentMethod) }}</span>
            <span>支付状态：{{ paymentLabel(receipt.paymentStatus) }}</span>
            <span>订单状态：{{ statusLabel(receipt.status) }}</span>
            <span v-if="receipt.handledBy">操作人：{{ receipt.handledBy }}</span>
          </div>
          <div v-if="receipt.remark" class="muted">备注：{{ receipt.remark }}</div>
          <div v-if="receipt.cancelReason" class="muted">取消原因：{{ receipt.cancelReason }}</div>
        </div>
        <div class="receipt-actions">
          <button class="small-btn" @click="closeReceipt">关闭</button>
          <button class="small-btn primary-btn" :disabled="receiptLoading || !receipt" @click="printReceipt">打印</button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { api } from '../services/api.js'
import { useHaomeiStore } from '../store/haomei.js'

const router = useRouter()
const route = useRoute()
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
const notice = ref('')
const expanded = ref({})
const summary = ref(null)
const statusCounts = ref({})
const selectedIds = ref([])
const batchLoading = ref(false)
const receiptOpen = ref(false)
const receiptLoading = ref(false)
const receipt = ref(null)
const jumpPage = ref(null)
const printLoading = ref(false)

const allowedSorts = ['createdAt,desc', 'createdAt,asc', 'amount,desc', 'amount,asc']
const allowedSizes = [10, 20, 50]
const statusValues = ['WAIT_PAY', 'PENDING', 'COOKING', 'COMPLETED', 'CANCELLED']
const paymentStatusValues = ['UNPAID', 'PAYING', 'PAID', 'FAILED', 'EXPIRED']
const FILTER_STORAGE_KEY = 'haomei_admin_order_filters'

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

function fmtDate(date) {
  const y = date.getFullYear()
  const m = String(date.getMonth() + 1).padStart(2, '0')
  const d = String(date.getDate()).padStart(2, '0')
  return `${y}-${m}-${d}`
}

function isRangeInvalid() {
  return Boolean(from.value && to.value && from.value > to.value)
}

const selectableOrders = computed(() => orders.value.filter((o) => !isFinalStatus(o.status)))

const allSelected = computed(
  () =>
    selectableOrders.value.length > 0 &&
    selectableOrders.value.every((o) => selectedIds.value.includes(o.id))
)

const statusTabs = computed(() => [
  { value: '', label: '全部' },
  ...statusValues.map((value) => ({ value, label: statusLabels[value] }))
].map((tab) => ({ ...tab, count: statusCounts.value[tab.value || 'ALL'] ?? 0 })))

const activeRange = computed(() => {
  if (!from.value || !to.value) return ''
  const now = new Date()
  if (to.value !== fmtDate(now)) return ''
  if (from.value === fmtDate(now)) return 'today'
  const start7 = new Date(now)
  start7.setDate(now.getDate() - 6)
  if (from.value === fmtDate(start7)) return '7d'
  const start30 = new Date(now)
  start30.setDate(now.getDate() - 29)
  if (from.value === fmtDate(start30)) return '30d'
  return ''
})

function isSelected(id) {
  return selectedIds.value.includes(id)
}

function toggleSelect(id) {
  const index = selectedIds.value.indexOf(id)
  if (index >= 0) selectedIds.value.splice(index, 1)
  else selectedIds.value.push(id)
}

function toggleAll(event) {
  selectedIds.value = event.target.checked ? selectableOrders.value.map((o) => o.id) : []
}

function clearSelection() {
  selectedIds.value = []
}

function toggleSort(field) {
  const [currentField, currentDirection] = sort.value.split(',')
  sort.value = currentField === field
    ? `${field},${currentDirection === 'desc' ? 'asc' : 'desc'}`
    : `${field},desc`
  applyFilters()
}

function sortIndicator(field) {
  const [currentField, currentDirection] = sort.value.split(',')
  if (currentField !== field) return ''
  return currentDirection === 'asc' ? '↑' : '↓'
}

function itemCount(order) {
  return (order.items || []).reduce((sum, item) => sum + (item.quantity || 0), 0)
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

function syncQuery() {
  const query = {}
  if (status.value) query.status = status.value
  if (paymentStatus.value) query.paymentStatus = paymentStatus.value
  if (keyword.value) query.keyword = keyword.value
  if (from.value) query.from = from.value
  if (to.value) query.to = to.value
  if (sort.value !== 'createdAt,desc') query.sort = sort.value
  if (size.value !== 20) query.size = String(size.value)
  if (page.value > 0) query.page = String(page.value)
  router.replace({ path: '/admin/orders', query }).catch(() => {})
}

const validDate = (value) => typeof value === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(value)

function restoreStoredFilters() {
  try {
    const raw = localStorage.getItem(FILTER_STORAGE_KEY)
    if (!raw) return
    const saved = JSON.parse(raw)
    if (statusValues.includes(saved.status)) status.value = saved.status
    if (paymentStatusValues.includes(saved.paymentStatus)) paymentStatus.value = saved.paymentStatus
    if (typeof saved.keyword === 'string') keyword.value = saved.keyword
    if (validDate(saved.from)) from.value = saved.from
    if (validDate(saved.to)) to.value = saved.to
    if (allowedSorts.includes(saved.sort)) sort.value = saved.sort
    const savedSize = Number(saved.size)
    if (allowedSizes.includes(savedSize)) size.value = savedSize
  } catch (e) {
    // 本地配置损坏时忽略
  }
}

function saveStoredFilters() {
  try {
    localStorage.setItem(FILTER_STORAGE_KEY, JSON.stringify({
      status: status.value,
      paymentStatus: paymentStatus.value,
      keyword: keyword.value,
      from: from.value,
      to: to.value,
      sort: sort.value,
      size: size.value
    }))
  } catch (e) {
    // 隐私模式等场景写入失败时忽略
  }
}

function initFromQuery() {
  const q = route.query
  const hasQuery = ['status', 'paymentStatus', 'keyword', 'from', 'to', 'sort', 'size', 'page']
    .some((key) => typeof q[key] === 'string')
  if (!hasQuery) {
    restoreStoredFilters()
    return
  }
  status.value = typeof q.status === 'string' ? q.status : ''
  paymentStatus.value = typeof q.paymentStatus === 'string' ? q.paymentStatus : ''
  keyword.value = typeof q.keyword === 'string' ? q.keyword : ''
  from.value = typeof q.from === 'string' ? q.from : ''
  to.value = typeof q.to === 'string' ? q.to : ''
  if (typeof q.sort === 'string' && allowedSorts.includes(q.sort)) sort.value = q.sort
  const sizeNum = Number(q.size)
  if (allowedSizes.includes(sizeNum)) size.value = sizeNum
  const pageNum = Number(q.page)
  if (Number.isInteger(pageNum) && pageNum >= 0) page.value = pageNum
}

async function fetchOrders() {
  if (isRangeInvalid()) {
    error.value = '开始日期不能晚于结束日期'
    return
  }
  loading.value = true
  error.value = ''
  syncQuery()
  saveStoredFilters()
  try {
    const params = { page: page.value, size: size.value, sort: sort.value, ...filterParams() }
    const { data } = await api.get('/api/admin/orders', { params })
    orders.value = data?.items || []
    total.value = data?.total || 0
    totalPages.value = data?.totalPages || 0
    fetchOrderSummary()
    fetchStatusCounts()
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

async function fetchStatusCounts() {
  const params = { ...filterParams() }
  delete params.status
  try {
    const { data } = await api.get('/api/admin/orders/status-counts', { params })
    statusCounts.value = data || {}
  } catch (e) {
    statusCounts.value = {}
  }
}

function selectStatus(value) {
  if (status.value === value) return
  status.value = value
  applyFilters()
}

async function updateStatus(order, nextStatus) {
  const action = nextStatus === 'COMPLETED' ? '完成' : nextStatus === 'COOKING' ? '开始制作' : '取消'
  let cancelReason = null
  if (nextStatus === 'CANCELLED') {
    const input = window.prompt(`请输入取消订单 #${order.id} 的原因（可选）`)
    if (input === null) return
    cancelReason = input.trim()
  } else if (!window.confirm(`确认${action}订单 #${order.id}？`)) {
    return
  }
  actingId.value = order.id
  error.value = ''
  try {
    const payload = { status: nextStatus }
    if (cancelReason) payload.cancelReason = cancelReason
    await api.patch(`/api/admin/orders/${order.id}/status`, payload)
    selectedIds.value = selectedIds.value.filter((id) => id !== order.id)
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

async function exportCsv(ids = null) {
  if (isRangeInvalid()) {
    error.value = '开始日期不能晚于结束日期'
    return
  }
  const selected = Array.isArray(ids) ? ids : []
  exporting.value = true
  error.value = ''
  try {
    const params = { sort: sort.value, ...filterParams() }
    if (selected.length) params.ids = selected.join(',')
    const { data } = await api.get('/api/admin/orders/export', {
      params,
      responseType: 'blob'
    })
    const url = URL.createObjectURL(data)
    const link = document.createElement('a')
    link.href = url
    const suffix = new Date().toISOString().slice(0, 10)
    link.download = selected.length ? `orders-selected-${suffix}.csv` : `orders-${suffix}.csv`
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

function escapeHtml(value) {
  return String(value ?? '').replace(/[&<>"']/g, (ch) => ({
    '&': '&amp;',
    '<': '&lt;',
    '>': '&gt;',
    '"': '&quot;',
    "'": '&#39;'
  })[ch])
}

function buildReceiptsHtml(receipts) {
  const sections = receipts.map((order) => {
    const items = (order.items || []).map((item) => `
      <div class="row">
        <span class="dish">${escapeHtml(item.dishName)}（${item.portion === 'LARGE' ? '大份' : '小份'}）</span>
        <span>× ${item.quantity}</span>
        <span>¥ ${escapeHtml(item.totalPrice)}</span>
      </div>`).join('')
    return `
      <section class="receipt">
        <h1>好美餐厅</h1>
        <div class="meta">订单号：#${order.id}　桌号：${order.tableNo}　人数：${order.diners}</div>
        <div class="meta">时间：${escapeHtml(formatTime(order.createdAt))}</div>
        ${order.customerName ? `<div class="meta">顾客：${escapeHtml(order.customerName)}</div>` : ''}
        <div class="items">${items}</div>
        <div class="total">合计：¥ ${escapeHtml(order.amount)}</div>
        <div class="meta">支付方式：${payMethodLabel(order.paymentMethod)}　支付状态：${paymentLabel(order.paymentStatus)}</div>
        <div class="meta">订单状态：${statusLabel(order.status)}</div>
        ${order.handledBy ? `<div class="meta">操作人：${escapeHtml(order.handledBy)}</div>` : ''}
        ${order.remark ? `<div class="meta">备注：${escapeHtml(order.remark)}</div>` : ''}
        ${order.cancelReason ? `<div class="meta">取消原因：${escapeHtml(order.cancelReason)}</div>` : ''}
      </section>`
  }).join('')

  return `<!doctype html><html lang="zh-CN"><head><meta charset="utf-8"><title>订单小票</title>
    <style>
      body { margin: 0; padding: 12px; font-family: "Microsoft YaHei", monospace; color: #111; }
      .receipt { width: 76mm; margin: 0 auto 16px; page-break-after: always; }
      .receipt:last-child { page-break-after: auto; }
      h1 { font-size: 16px; text-align: center; margin: 0 0 6px; }
      .meta { font-size: 12px; line-height: 1.6; }
      .items { margin: 6px 0; border-top: 1px dashed #999; border-bottom: 1px dashed #999; padding: 4px 0; }
      .row { display: flex; justify-content: space-between; gap: 6px; font-size: 12px; line-height: 1.7; }
      .dish { flex: 1; }
      .total { font-size: 14px; font-weight: 700; text-align: right; margin: 6px 0; }
      @media print { body { padding: 0; } @page { margin: 6mm; } }
    </style></head><body>${sections}</body></html>`
}

async function printSelectedReceipts() {
  const ids = [...selectedIds.value]
  if (!ids.length) return
  if (!window.confirm(`确认打印 ${ids.length} 笔订单的小票？`)) return

  // 先同步打开窗口，避免异步请求后被浏览器拦截
  const win = window.open('', '_blank')
  if (!win) {
    error.value = '浏览器拦截了打印窗口，请允许弹窗后重试'
    return
  }
  win.document.write('<p style="font-family:sans-serif;padding:16px">正在生成小票...</p>')
  printLoading.value = true
  error.value = ''
  notice.value = ''
  try {
    const receipts = []
    for (const id of ids) {
      const { data } = await api.get(`/api/admin/orders/${id}/receipt`)
      receipts.push(data)
    }
    win.document.open()
    win.document.write(buildReceiptsHtml(receipts))
    win.document.close()
    win.focus()
    setTimeout(() => win.print(), 300)
    notice.value = `已生成 ${receipts.length} 笔订单小票`
  } catch (e) {
    win.close()
    if (e?.response?.status === 401) {
      router.replace('/admin')
      return
    }
    error.value = e?.response?.data?.message || '生成小票失败，请稍后重试'
  } finally {
    printLoading.value = false
  }
}

function applyFilters() {
  page.value = 0
  expanded.value = {}
  notice.value = ''
  clearSelection()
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
  clearSelection()
  fetchOrders()
}

function goNext() {
  if (page.value >= totalPages.value - 1) return
  page.value += 1
  clearSelection()
  fetchOrders()
}

function goFirst() {
  if (page.value <= 0) return
  page.value = 0
  clearSelection()
  fetchOrders()
}

function goLast() {
  const last = Math.max(totalPages.value - 1, 0)
  if (page.value >= last) return
  page.value = last
  clearSelection()
  fetchOrders()
}

function goToPage() {
  if (jumpPage.value === null || jumpPage.value === '') return
  const target = Number(jumpPage.value)
  if (!Number.isInteger(target)) return
  const max = Math.max(totalPages.value, 1)
  const next = Math.min(Math.max(target, 1), max) - 1
  if (next === page.value) return
  page.value = next
  clearSelection()
  fetchOrders()
}

function applyQuickRange(days) {
  const end = new Date()
  const start = new Date()
  start.setDate(end.getDate() - (days - 1))
  from.value = fmtDate(start)
  to.value = fmtDate(end)
  applyFilters()
}

function clearRange() {
  from.value = ''
  to.value = ''
  applyFilters()
}

async function selectAllFiltered() {
  if (isRangeInvalid()) {
    error.value = '开始日期不能晚于结束日期'
    return
  }
  batchLoading.value = true
  error.value = ''
  notice.value = ''
  try {
    const { data } = await api.get('/api/admin/orders/actionable-ids', { params: filterParams() })
    selectedIds.value = Array.isArray(data) ? data : []
    if (!selectedIds.value.length) {
      error.value = '当前筛选结果没有可操作的未完成订单'
    }
  } catch (e) {
    if (e?.response?.status === 401) {
      router.replace('/admin')
      return
    }
    error.value = e?.response?.data?.message || '全选失败，请稍后重试'
  } finally {
    batchLoading.value = false
  }
}

async function batchUpdate(nextStatus) {
  const ids = [...selectedIds.value]
  if (!ids.length) return
  const action = nextStatus === 'COMPLETED' ? '完成' : nextStatus === 'COOKING' ? '开始制作' : '取消'
  let cancelReason = null
  if (nextStatus === 'CANCELLED') {
    const input = window.prompt(`请输入批量取消 ${ids.length} 笔订单的原因（可选）`)
    if (input === null) return
    cancelReason = input.trim()
  } else if (!window.confirm(`确认批量${action} ${ids.length} 笔订单？`)) {
    return
  }

  batchLoading.value = true
  error.value = ''
  notice.value = ''
  let success = 0
  const failed = []
  for (const id of ids) {
    try {
      const payload = { status: nextStatus }
      if (cancelReason) payload.cancelReason = cancelReason
      await api.patch(`/api/admin/orders/${id}/status`, payload)
      success += 1
    } catch (e) {
      if (e?.response?.status === 401) {
        batchLoading.value = false
        router.replace('/admin')
        return
      }
      failed.push(id)
    }
  }

  clearSelection()
  batchLoading.value = false
  await fetchOrders()
  if (failed.length) {
    error.value = `批量${action}完成 ${success} 笔，失败 ${failed.length} 笔（#${failed.join(', #')}）`
  } else {
    notice.value = `批量${action}成功 ${success} 笔`
  }
}

async function openReceipt(orderId) {
  receiptOpen.value = true
  receiptLoading.value = true
  receipt.value = null
  error.value = ''
  try {
    const { data } = await api.get(`/api/admin/orders/${orderId}/receipt`)
    receipt.value = data
  } catch (e) {
    if (e?.response?.status === 401) {
      router.replace('/admin')
      return
    }
    error.value = e?.response?.data?.message || '加载小票失败'
    receiptOpen.value = false
  } finally {
    receiptLoading.value = false
  }
}

function closeReceipt() {
  receiptOpen.value = false
  receipt.value = null
}

function printReceipt() {
  window.print()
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
  initFromQuery()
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

.notice {
  margin-bottom: 12px;
  padding: 10px 12px;
  border-radius: 8px;
  background: #ecfdf5;
  color: #047857;
  font-size: 13px;
}

.quick-group {
  display: flex;
  gap: 6px;
}

.quick-btn {
  padding: 6px 10px;
  font-size: 12px;
}

.quick-btn.active {
  border-color: #a5b4fc;
  background: #eef2ff;
  color: #4338ca;
}

.status-tabs {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
}

.status-tab {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 6px 12px;
  border: 1px solid #e5e7eb;
  border-radius: 999px;
  background: #fff;
  color: #4b5563;
  font-size: 13px;
  cursor: pointer;
}

.status-tab.active {
  border-color: #4338ca;
  background: #eef2ff;
  color: #3730a3;
}

.tab-count {
  min-width: 18px;
  padding: 0 5px;
  border-radius: 999px;
  background: #f3f4f6;
  color: #6b7280;
  font-size: 11px;
  text-align: center;
}

.status-tab.active .tab-count {
  background: #c7d2fe;
  color: #3730a3;
}

.batch-bar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
  padding: 10px 12px;
  border: 1px solid #c7d2fe;
  border-radius: 8px;
  background: #eef2ff;
  font-size: 13px;
  color: #3730a3;
}

.batch-bar.empty {
  border-color: #e5e7eb;
  background: #fff;
  color: #6b7280;
}

th.sortable {
  cursor: pointer;
  user-select: none;
}

th.sortable:hover {
  color: #374151;
}

.sort-indicator {
  margin-left: 4px;
  font-size: 12px;
  color: #4338ca;
}

.check-col {
  width: 36px;
  text-align: center;
}

.check-col input {
  cursor: pointer;
}

.detail-actions {
  margin-top: 4px;
}

.receipt-overlay {
  position: fixed;
  inset: 0;
  z-index: 50;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 16px;
  background: rgba(15, 23, 42, 0.45);
}

.receipt-card {
  width: 100%;
  max-width: 380px;
  max-height: 86vh;
  overflow-y: auto;
  padding: 16px;
  border-radius: 12px;
  background: #fff;
  box-shadow: 0 20px 50px rgba(15, 23, 42, 0.25);
}

.receipt-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 8px;
}

.receipt-head h2 {
  margin: 0;
  font-size: 16px;
}

.close-btn {
  padding: 0 6px;
  border: none;
  background: transparent;
  font-size: 20px;
  line-height: 1;
  color: #6b7280;
}

.receipt-title {
  margin-bottom: 8px;
  text-align: center;
  font-size: 18px;
  font-weight: 600;
}

.receipt-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 14px;
  margin-bottom: 8px;
  font-size: 12px;
  color: #6b7280;
}

.receipt-items {
  padding: 8px 0;
  border-top: 1px dashed #d1d5db;
  border-bottom: 1px dashed #d1d5db;
}

.receipt-item {
  display: flex;
  gap: 8px;
  padding: 3px 0;
  font-size: 13px;
}

.receipt-item .name {
  flex: 1;
}

.receipt-item .qty {
  color: #6b7280;
}

.receipt-item .amt {
  min-width: 64px;
  text-align: right;
}

.receipt-total {
  margin: 8px 0;
  text-align: right;
  font-size: 15px;
  font-weight: 600;
}

.receipt-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 12px;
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

.detail-summary {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 14px;
  color: #475569;
}

.item {
  color: #374151;
}

.item-line {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: 4px 12px;
}

.item-calc {
  color: #6b7280;
}

.detail-total {
  font-weight: 600;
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
  flex-wrap: wrap;
  gap: 12px;
  margin-top: 16px;
  font-size: 13px;
  color: #6b7280;
}

.page-jump {
  display: flex;
  align-items: center;
  gap: 6px;
}

.page-input {
  width: 56px;
  padding: 6px 8px;
  border: 1px solid #d1d5db;
  border-radius: 8px;
  font-size: 13px;
  text-align: center;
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

  .check-col::before {
    content: none;
  }
}
</style>

<style>
@media print {
  body * {
    visibility: hidden;
  }

  .receipt-print-area,
  .receipt-print-area * {
    visibility: visible;
  }

  .receipt-print-area {
    position: fixed;
    top: 0;
    left: 0;
    width: 100%;
    padding: 12px;
  }

  .receipt-overlay {
    position: static;
    background: none;
    padding: 0;
  }

  .receipt-card {
    max-width: none;
    max-height: none;
    box-shadow: none;
    border: none;
  }

  .receipt-head,
  .receipt-actions {
    display: none !important;
  }
}
</style>

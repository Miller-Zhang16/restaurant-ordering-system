<template>
  <div class="page">
    <header class="head">
      <div>
        <h1>订单历史</h1>
        <p class="sub">共 {{ total }} 笔订单</p>
      </div>
      <div class="actions">
        <select v-model="status" @change="onStatusChange">
          <option value="">全部状态</option>
          <option value="WAIT_PAY">待支付</option>
          <option value="PENDING">待制作</option>
          <option value="COOKING">制作中</option>
          <option value="COMPLETED">已完成</option>
          <option value="CANCELLED">已取消</option>
        </select>
        <button @click="fetchOrders" :disabled="loading">刷新</button>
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
            <th></th>
          </tr>
        </thead>
        <tbody>
          <template v-for="o in orders" :key="o.id">
            <tr>
              <td>#{{ o.id }}</td>
              <td>{{ o.tableNo }}</td>
              <td>{{ formatTime(o.createdAt) }}</td>
              <td>{{ o.diners }}</td>
              <td>¥ {{ o.amount }}</td>
              <td>{{ paymentLabel(o.paymentStatus) }}</td>
              <td><span class="tag" :class="o.status">{{ statusLabel(o.status) }}</span></td>
              <td>
                <button class="detail-btn" @click="toggle(o.id)">
                  {{ expanded[o.id] ? '收起' : '详情' }}
                </button>
              </td>
            </tr>
            <tr v-if="expanded[o.id]" class="detail-row">
              <td colspan="8">
                <div class="detail">
                  <div v-for="(item, idx) in o.items" :key="idx" class="item">
                    {{ item.dishName }}（{{ item.portion === 'LARGE' ? '大份' : '小份' }}）
                    × {{ item.quantity }}　¥ {{ item.totalPrice }}
                  </div>
                  <div v-if="o.customerName" class="muted">顾客：{{ o.customerName }}</div>
                  <div v-if="o.remark" class="muted">备注：{{ o.remark }}</div>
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
import { onMounted, onUnmounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { api } from '../services/api.js'

const router = useRouter()
const orders = ref([])
const total = ref(0)
const totalPages = ref(0)
const page = ref(0)
const size = 20
const status = ref('')
const loading = ref(false)
const error = ref('')
const expanded = ref({})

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

function formatTime(value) {
  if (!value) return '--'
  return new Date(value).toLocaleString()
}

async function fetchOrders() {
  loading.value = true
  error.value = ''
  try {
    const params = { page: page.value, size }
    if (status.value) params.status = status.value
    const { data } = await api.get('/api/admin/orders', { params })
    orders.value = data?.items || []
    total.value = data?.total || 0
    totalPages.value = data?.totalPages || 0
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

function onStatusChange() {
  page.value = 0
  fetchOrders()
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

onMounted(() => {
  if (!localStorage.getItem('haomei_admin_token')) {
    router.replace('/admin')
    return
  }
  window.addEventListener('haomei:unauthorized', onUnauthorized)
  fetchOrders()
})

onUnmounted(() => {
  window.removeEventListener('haomei:unauthorized', onUnauthorized)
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

.actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

select,
button {
  border: 1px solid #d1d5db;
  border-radius: 8px;
  background: #fff;
  padding: 7px 12px;
  font-size: 13px;
  cursor: pointer;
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
</style>

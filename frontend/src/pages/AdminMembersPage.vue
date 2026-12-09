<template>
  <div class="page">
    <header class="head">
      <div>
        <h1>会员档案</h1>
        <p class="sub">按手机号建档 · 消费 1 元累计 1 积分 · 共 {{ total }} 位会员</p>
      </div>
      <div class="actions">
        <input
          v-model.trim="keyword"
          class="filter-input"
          type="text"
          placeholder="手机号 / 姓名"
          @keyup.enter="applySearch"
        />
        <button @click="applySearch" :disabled="loading">查询</button>
        <button @click="resetSearch" :disabled="loading">重置</button>
        <RouterLink to="/admin" class="link-btn">返回后台</RouterLink>
      </div>
    </header>

    <div v-if="error" class="error">{{ error }}</div>

    <section class="panel">
      <table v-if="items.length">
        <thead>
          <tr>
            <th>姓名</th>
            <th>手机号</th>
            <th>积分</th>
            <th>消费总额</th>
            <th>订单数</th>
            <th>首次消费</th>
            <th>最近消费</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="member in items" :key="member.id">
            <td>{{ member.name || '--' }}</td>
            <td>{{ member.phone }}</td>
            <td>{{ member.points }}</td>
            <td>¥ {{ member.totalSpent }}</td>
            <td>{{ member.orderCount }}</td>
            <td>{{ formatTime(member.firstOrderAt) }}</td>
            <td>{{ formatTime(member.lastOrderAt) }}</td>
          </tr>
        </tbody>
      </table>
      <div v-else-if="!loading" class="empty">暂无会员数据</div>
      <div v-if="loading" class="empty">加载中...</div>
    </section>

    <div class="pager">
      <button :disabled="page <= 0 || loading" @click="goPage(page - 1)">上一页</button>
      <span>第 {{ page + 1 }} / {{ Math.max(totalPages, 1) }} 页</span>
      <button :disabled="page >= totalPages - 1 || loading" @click="goPage(page + 1)">下一页</button>
    </div>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { api } from '../services/api.js'

const router = useRouter()
const items = ref([])
const total = ref(0)
const totalPages = ref(0)
const page = ref(0)
const size = ref(20)
const keyword = ref('')
const loading = ref(false)
const error = ref('')

function formatTime(value) {
  return value ? new Date(value).toLocaleString() : '--'
}

async function fetchMembers() {
  loading.value = true
  error.value = ''
  try {
    const { data } = await api.get('/api/admin/customers', {
      params: { page: page.value, size: size.value, keyword: keyword.value || undefined }
    })
    items.value = data?.items || []
    total.value = data?.total || 0
    totalPages.value = data?.totalPages || 0
  } catch (e) {
    if (e?.response?.status === 401) {
      router.replace('/admin')
      return
    }
    error.value = e?.response?.data?.message || '加载会员数据失败'
  } finally {
    loading.value = false
  }
}

function applySearch() {
  page.value = 0
  fetchMembers()
}

function resetSearch() {
  keyword.value = ''
  page.value = 0
  fetchMembers()
}

function goPage(next) {
  if (next < 0 || next >= totalPages.value) return
  page.value = next
  fetchMembers()
}

onMounted(() => {
  if (!localStorage.getItem('haomei_admin_token')) {
    router.replace('/admin')
    return
  }
  fetchMembers()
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

.sub {
  margin: 6px 0 0;
  color: #6b7280;
  font-size: 13px;
}

.actions {
  display: flex;
  gap: 8px;
  align-items: center;
  flex-wrap: wrap;
}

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
  width: 160px;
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
  overflow: auto;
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
  background: #f8fafc;
  color: #475569;
  font-weight: 600;
}

.empty {
  padding: 24px;
  text-align: center;
  color: #9ca3af;
  font-size: 13px;
}

.pager {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12px;
  margin-top: 14px;
  font-size: 13px;
}
</style>

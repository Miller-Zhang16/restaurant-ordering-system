<template>
  <div class="page">
    <header class="head">
      <div>
        <h1>优惠券管理</h1>
        <p class="sub">满减 / 折扣券 · 支持有效期与发放数量 · 共 {{ items.length }} 张</p>
      </div>
      <div class="actions">
        <input v-model.trim="keyword" class="filter-input" type="text" placeholder="券码 / 名称" @keyup.enter="fetchCoupons" />
        <button @click="fetchCoupons" :disabled="loading">查询</button>
        <button class="primary" @click="openCreate">新建优惠券</button>
        <RouterLink to="/admin" class="link-btn">返回后台</RouterLink>
      </div>
    </header>

    <div v-if="error" class="error">{{ error }}</div>

    <section class="panel">
      <table v-if="items.length">
        <thead>
          <tr>
            <th>券码</th>
            <th>名称</th>
            <th>类型</th>
            <th>优惠</th>
            <th>门槛</th>
            <th>有效期</th>
            <th>已用 / 总量</th>
            <th>状态</th>
            <th>操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="c in items" :key="c.id">
            <td><b>{{ c.code }}</b></td>
            <td>{{ c.name }}</td>
            <td>{{ c.type === 'AMOUNT' ? '满减' : '折扣' }}</td>
            <td>{{ c.type === 'AMOUNT' ? `减 ¥${c.value}` : `${(Number(c.value) * 10).toFixed(1)} 折` }}</td>
            <td>¥ {{ c.minAmount }}</td>
            <td class="time-cell">{{ formatRange(c) }}</td>
            <td>{{ c.usedQuantity }} / {{ c.totalQuantity > 0 ? c.totalQuantity : '不限' }}</td>
            <td>
              <span class="tag" :class="c.enabled ? 'COMPLETED' : 'CANCELLED'">{{ c.enabled ? '启用' : '停用' }}</span>
            </td>
            <td class="row-actions">
              <button class="small-btn" @click="openEdit(c)">编辑</button>
              <button class="small-btn danger-btn" @click="remove(c)">删除</button>
            </td>
          </tr>
        </tbody>
      </table>
      <div v-else-if="!loading" class="empty">暂无优惠券</div>
      <div v-if="loading" class="empty">加载中...</div>
    </section>

    <div v-if="dialogOpen" class="modal-mask" @click.self="closeDialog">
      <div class="modal coupon-modal">
        <div class="modal-title">{{ form.id ? '编辑优惠券' : '新建优惠券' }}</div>
        <div class="row"><label>券码</label><input v-model.trim="form.code" maxlength="32" placeholder="如 NEW10" /></div>
        <div class="row"><label>名称</label><input v-model.trim="form.name" maxlength="64" placeholder="如 新客立减 10 元" /></div>
        <div class="row">
          <label>类型</label>
          <select v-model="form.type">
            <option value="AMOUNT">满减金额</option>
            <option value="DISCOUNT">折扣（0.9=九折）</option>
          </select>
        </div>
        <div class="row">
          <label>{{ form.type === 'AMOUNT' ? '减免金额' : '折扣率' }}</label>
          <input v-model.number="form.value" type="number" step="0.01" :placeholder="form.type === 'AMOUNT' ? '10.00' : '0.90'" />
        </div>
        <div class="row"><label>最低消费</label><input v-model.number="form.minAmount" type="number" step="0.01" placeholder="0 表示不限" /></div>
        <div class="row"><label>开始时间</label><input v-model="form.startAt" type="datetime-local" /></div>
        <div class="row"><label>结束时间</label><input v-model="form.endAt" type="datetime-local" /></div>
        <div class="row"><label>发放总量</label><input v-model.number="form.totalQuantity" type="number" min="0" placeholder="0 表示不限" /></div>
        <div class="row">
          <label>启用</label>
          <select v-model="form.enabled"><option :value="true">是</option><option :value="false">否</option></select>
        </div>
        <div v-if="dialogError" class="error">{{ dialogError }}</div>
        <div class="dialog-actions">
          <button @click="closeDialog">取消</button>
          <button class="primary" :disabled="saving" @click="save">{{ saving ? '保存中...' : '保存' }}</button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { api } from '../services/api.js'

const router = useRouter()
const items = ref([])
const keyword = ref('')
const loading = ref(false)
const error = ref('')
const dialogOpen = ref(false)
const dialogError = ref('')
const saving = ref(false)

const form = reactive({
  id: null,
  code: '',
  name: '',
  type: 'AMOUNT',
  value: 10,
  minAmount: 0,
  startAt: '',
  endAt: '',
  totalQuantity: 0,
  enabled: true
})

function formatRange(c) {
  if (!c.startAt && !c.endAt) return '长期有效'
  const fmt = (v) => (v ? new Date(v).toLocaleString() : '不限')
  return `${fmt(c.startAt)} ~ ${fmt(c.endAt)}`
}

function toLocalInput(value) {
  if (!value) return ''
  const d = new Date(value)
  const pad = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`
}

function toIso(value) {
  if (!value) return null
  const d = new Date(value)
  return Number.isNaN(d.getTime()) ? null : d.toISOString()
}

async function fetchCoupons() {
  loading.value = true
  error.value = ''
  try {
    const { data } = await api.get('/api/admin/coupons', { params: { keyword: keyword.value || undefined } })
    items.value = data || []
  } catch (e) {
    if (e?.response?.status === 401) {
      router.replace('/admin')
      return
    }
    error.value = e?.response?.data?.message || '加载优惠券失败'
  } finally {
    loading.value = false
  }
}

function openCreate() {
  Object.assign(form, {
    id: null, code: '', name: '', type: 'AMOUNT', value: 10, minAmount: 0,
    startAt: '', endAt: '', totalQuantity: 0, enabled: true
  })
  dialogError.value = ''
  dialogOpen.value = true
}

function openEdit(c) {
  Object.assign(form, {
    id: c.id,
    code: c.code,
    name: c.name,
    type: c.type,
    value: Number(c.value),
    minAmount: Number(c.minAmount),
    startAt: toLocalInput(c.startAt),
    endAt: toLocalInput(c.endAt),
    totalQuantity: c.totalQuantity,
    enabled: !!c.enabled
  })
  dialogError.value = ''
  dialogOpen.value = true
}

function closeDialog() {
  dialogOpen.value = false
}

async function save() {
  dialogError.value = ''
  if (!form.code) { dialogError.value = '请填写券码'; return }
  if (!form.name) { dialogError.value = '请填写名称'; return }
  if (!Number.isFinite(form.value) || form.value <= 0) { dialogError.value = '请输入有效的优惠值'; return }
  saving.value = true
  const payload = {
    code: form.code,
    name: form.name,
    type: form.type,
    value: Number(form.value),
    minAmount: Number.isFinite(form.minAmount) ? Number(form.minAmount) : 0,
    startAt: toIso(form.startAt),
    endAt: toIso(form.endAt),
    totalQuantity: Number(form.totalQuantity) || 0,
    enabled: !!form.enabled
  }
  try {
    if (form.id) {
      await api.put(`/api/admin/coupons/${form.id}`, payload)
    } else {
      await api.post('/api/admin/coupons', payload)
    }
    dialogOpen.value = false
    await fetchCoupons()
  } catch (e) {
    dialogError.value = e?.response?.data?.message || '保存失败'
  } finally {
    saving.value = false
  }
}

async function remove(c) {
  if (!window.confirm(`确定删除优惠券「${c.code}」吗？`)) return
  error.value = ''
  try {
    await api.delete(`/api/admin/coupons/${c.id}`)
    await fetchCoupons()
  } catch (e) {
    error.value = e?.response?.data?.message || '删除失败'
  }
}

onMounted(() => {
  if (!localStorage.getItem('haomei_admin_token')) {
    router.replace('/admin')
    return
  }
  fetchCoupons()
})
</script>

<style scoped>
.page {
  max-width: 1180px;
  margin: 0 auto;
  padding: 24px;
}
.head {
  display: flex;
  justify-content: space-between;
  align-items: flex-end;
  gap: 16px;
  flex-wrap: wrap;
  margin-bottom: 16px;
}
h1 { margin: 0 0 4px; font-size: 24px; color: #0f172a; }
.sub { margin: 0; color: #64748b; font-size: 13px; }
.actions { display: flex; gap: 8px; flex-wrap: wrap; align-items: center; }
.filter-input {
  padding: 8px 12px;
  border: 1px solid #cbd5e1;
  border-radius: 8px;
  min-width: 180px;
}
.panel {
  background: #fff;
  border-radius: 14px;
  padding: 8px 16px 16px;
  box-shadow: 0 10px 30px rgba(15, 23, 42, 0.06);
}
table { width: 100%; border-collapse: collapse; }
th, td { padding: 10px 8px; text-align: left; border-bottom: 1px solid #eef2f7; font-size: 13px; }
th { color: #64748b; font-weight: 600; }
.time-cell { font-size: 12px; color: #64748b; }
.tag { padding: 2px 8px; border-radius: 999px; font-size: 12px; }
.tag.COMPLETED { background: #dcfce7; color: #15803d; }
.tag.CANCELLED { background: #fee2e2; color: #b91c1c; }
.row-actions { display: flex; gap: 6px; }
button {
  cursor: pointer;
  border: 1px solid #cbd5e1;
  background: #fff;
  border-radius: 8px;
  padding: 7px 12px;
  font-size: 13px;
}
button.primary { background: #0f766e; border-color: #0f766e; color: #fff; }
button.small-btn { padding: 5px 10px; }
.danger-btn { color: #b91c1c; border-color: #fecaca; }
.link-btn { color: #0f766e; text-decoration: none; font-size: 13px; }
.empty { padding: 24px; text-align: center; color: #94a3b8; }
.error { color: #b91c1c; margin: 10px 0; font-size: 13px; }
.modal-mask {
  position: fixed;
  inset: 0;
  background: rgba(15, 23, 42, 0.45);
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 50;
}
.modal {
  background: #fff;
  border-radius: 16px;
  padding: 22px;
  width: 420px;
  max-width: calc(100vw - 32px);
  max-height: calc(100vh - 48px);
  overflow: auto;
}
.coupon-modal .modal-title { font-size: 18px; font-weight: 700; margin-bottom: 12px; color: #0f172a; }
.row { display: flex; align-items: center; gap: 10px; margin-bottom: 10px; }
.row label { min-width: 76px; color: #475569; font-size: 13px; }
.row input, .row select {
  flex: 1;
  padding: 8px 10px;
  border: 1px solid #cbd5e1;
  border-radius: 8px;
}
.dialog-actions { display: flex; justify-content: flex-end; gap: 8px; margin-top: 14px; }
</style>

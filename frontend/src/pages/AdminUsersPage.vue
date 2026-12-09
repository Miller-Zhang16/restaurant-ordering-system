<template>
  <div class="page">
    <header class="head">
      <div>
        <h1>账号管理</h1>
        <p class="sub">店长可维护收银 / 后厨账号，连续 5 次密码错误将锁定 15 分钟</p>
      </div>
      <div class="actions">
        <RouterLink to="/admin" class="link-btn">返回后台</RouterLink>
        <RouterLink to="/admin/orders" class="link-btn">订单历史</RouterLink>
      </div>
    </header>

    <div v-if="error" class="error">{{ error }}</div>
    <div v-if="notice" class="notice">{{ notice }}</div>

    <section v-if="!canManage" class="panel forbidden">
      当前账号不是店长，无法管理后台账号。
    </section>

    <template v-else>
      <section class="panel">
        <h2>新增账号</h2>
        <div class="create-form">
          <input v-model.trim="create.username" type="text" placeholder="登录用户名" maxlength="64" />
          <input v-model.trim="create.password" type="password" placeholder="登录密码" maxlength="64" />
          <input v-model.trim="create.displayName" type="text" placeholder="显示名称（可选）" maxlength="64" />
          <select v-model="create.role">
            <option value="ADMIN">店长</option>
            <option value="CASHIER">收银</option>
            <option value="KITCHEN">后厨</option>
          </select>
          <label class="check"><input v-model="create.enabled" type="checkbox" /> 启用</label>
          <button class="primary" :disabled="creating" @click="createUser">
            {{ creating ? '创建中...' : '创建账号' }}
          </button>
        </div>
      </section>

      <section class="panel">
        <h2>账号列表</h2>
        <table v-if="users.length">
          <thead>
            <tr>
              <th>用户名</th>
              <th>显示名称</th>
              <th>角色</th>
              <th>启用</th>
              <th>最近登录</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="user in users" :key="user.id">
              <td>{{ user.username }}</td>
              <td>
                <input v-model.trim="edit[user.id].displayName" type="text" maxlength="64" placeholder="--" />
              </td>
              <td>
                <select v-model="edit[user.id].role">
                  <option value="ADMIN">店长</option>
                  <option value="CASHIER">收银</option>
                  <option value="KITCHEN">后厨</option>
                </select>
              </td>
              <td>
                <input v-model="edit[user.id].enabled" type="checkbox" />
              </td>
              <td>{{ formatTime(user.lastLoginAt) }}</td>
              <td class="row-actions">
                <button class="small-btn" :disabled="savingId === user.id" @click="saveUser(user)">保存</button>
                <button class="small-btn" @click="resetPassword(user)">重置密码</button>
                <button class="small-btn danger" @click="deleteUser(user)">删除</button>
              </td>
            </tr>
          </tbody>
        </table>
        <div v-else-if="!loading" class="empty">暂无账号</div>
        <div v-if="loading" class="empty">加载中...</div>
      </section>

      <section class="panel">
        <h2>最近登录日志</h2>
        <table v-if="logs.length">
          <thead>
            <tr>
              <th>时间</th>
              <th>用户名</th>
              <th>结果</th>
              <th>IP</th>
              <th>说明</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="log in logs" :key="log.id">
              <td>{{ formatTime(log.createdAt) }}</td>
              <td>{{ log.username || '--' }}</td>
              <td :class="log.success ? 'ok' : 'off'">{{ log.success ? '成功' : '失败' }}</td>
              <td>{{ log.ip || '--' }}</td>
              <td>{{ log.message || '--' }}</td>
            </tr>
          </tbody>
        </table>
        <div v-else class="empty">暂无登录日志</div>
      </section>
    </template>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { api } from '../services/api.js'

const router = useRouter()
const role = ref(localStorage.getItem('haomei_admin_role') || 'ADMIN')
const canManage = role.value === 'ADMIN'
const users = ref([])
const logs = ref([])
const edit = reactive({})
const create = reactive({
  username: '',
  password: '',
  displayName: '',
  role: 'CASHIER',
  enabled: true
})
const loading = ref(false)
const creating = ref(false)
const savingId = ref(null)
const error = ref('')
const notice = ref('')

function formatTime(value) {
  return value ? new Date(value).toLocaleString() : '--'
}

function handleUnauthorized(e) {
  if (e?.response?.status === 401) {
    router.replace('/admin')
    return true
  }
  if (e?.response?.status === 403) {
    error.value = '当前账号无权限执行该操作'
    return true
  }
  return false
}

async function fetchUsers() {
  loading.value = true
  error.value = ''
  try {
    const { data } = await api.get('/api/admin/users')
    users.value = Array.isArray(data) ? data : []
    for (const user of users.value) {
      edit[user.id] = {
        displayName: user.displayName || '',
        role: user.role,
        enabled: Boolean(user.enabled)
      }
    }
  } catch (e) {
    if (handleUnauthorized(e)) return
    error.value = e?.response?.data?.message || '加载账号失败'
  } finally {
    loading.value = false
  }
}

async function fetchLogs() {
  try {
    const { data } = await api.get('/api/admin/login-logs')
    logs.value = Array.isArray(data) ? data : []
  } catch (e) {
    if (handleUnauthorized(e)) return
  }
}

async function createUser() {
  error.value = ''
  notice.value = ''
  if (!create.username || !create.password) {
    error.value = '用户名与密码不能为空'
    return
  }
  creating.value = true
  try {
    await api.post('/api/admin/users', {
      username: create.username,
      password: create.password,
      displayName: create.displayName || null,
      role: create.role,
      enabled: create.enabled
    })
    notice.value = `账号「${create.username}」已创建`
    create.username = ''
    create.password = ''
    create.displayName = ''
    create.role = 'CASHIER'
    create.enabled = true
    await fetchUsers()
  } catch (e) {
    if (handleUnauthorized(e)) return
    error.value = e?.response?.data?.message || '创建账号失败'
  } finally {
    creating.value = false
  }
}

async function saveUser(user) {
  error.value = ''
  notice.value = ''
  savingId.value = user.id
  try {
    await api.patch(`/api/admin/users/${user.id}`, {
      displayName: edit[user.id].displayName || null,
      role: edit[user.id].role,
      enabled: edit[user.id].enabled
    })
    notice.value = `账号「${user.username}」已保存`
    await fetchUsers()
    await fetchLogs()
  } catch (e) {
    if (handleUnauthorized(e)) return
    error.value = e?.response?.data?.message || '保存账号失败'
  } finally {
    savingId.value = null
  }
}

async function resetPassword(user) {
  const input = window.prompt(`为账号「${user.username}」设置新密码（至少 6 位）`)
  if (input === null) return
  if (input.trim().length < 6) {
    error.value = '密码至少 6 位'
    return
  }
  error.value = ''
  notice.value = ''
  try {
    await api.patch(`/api/admin/users/${user.id}`, { password: input.trim() })
    notice.value = `账号「${user.username}」密码已重置`
  } catch (e) {
    if (handleUnauthorized(e)) return
    error.value = e?.response?.data?.message || '重置密码失败'
  }
}

async function deleteUser(user) {
  if (!window.confirm(`确认删除账号「${user.username}」？`)) return
  error.value = ''
  notice.value = ''
  try {
    await api.delete(`/api/admin/users/${user.id}`)
    notice.value = `账号「${user.username}」已删除`
    await fetchUsers()
  } catch (e) {
    if (handleUnauthorized(e)) return
    error.value = e?.response?.data?.message || '删除账号失败'
  }
}

onMounted(() => {
  if (!localStorage.getItem('haomei_admin_token')) {
    router.replace('/admin')
    return
  }
  if (!canManage) return
  fetchUsers()
  fetchLogs()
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
  flex-wrap: wrap;
}

button,
input,
select {
  border: 1px solid #d1d5db;
  border-radius: 8px;
  background: #fff;
  padding: 7px 10px;
  font-size: 13px;
  cursor: pointer;
}

input[type="checkbox"] {
  cursor: pointer;
}

input {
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

.panel {
  background: #fff;
  border: 1px solid #e5e7eb;
  border-radius: 12px;
  padding: 14px;
  margin-bottom: 16px;
  overflow: auto;
}

.forbidden {
  color: #b91c1c;
  font-size: 14px;
}

.create-form {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.check {
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 13px;
  color: #374151;
}

table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}

th,
td {
  padding: 9px 10px;
  border-bottom: 1px solid #f1f5f9;
  text-align: left;
  white-space: nowrap;
}

th {
  background: #f8fafc;
  color: #475569;
  font-weight: 600;
}

.row-actions {
  display: flex;
  gap: 6px;
}

.small-btn {
  padding: 5px 10px;
  font-size: 12px;
}

.primary {
  background: #2563eb;
  color: #fff;
  border-color: #2563eb;
}

.danger {
  color: #b91c1c;
  border-color: #fecaca;
}

.ok {
  color: #047857;
}

.off {
  color: #b91c1c;
}

.empty {
  padding: 20px;
  text-align: center;
  color: #9ca3af;
  font-size: 13px;
}
</style>

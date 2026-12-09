<template>
  <div class="page">
    <header class="head">
      <div>
        <h1>系统维护</h1>
        <p class="sub">数据库备份 · 每日 02:00 自动备份并保留最近 7 份</p>
      </div>
      <div class="actions">
        <button class="primary" :disabled="creating" @click="createBackup">
          {{ creating ? '备份中...' : '立即备份' }}
        </button>
        <RouterLink to="/admin" class="link-btn">返回后台</RouterLink>
      </div>
    </header>

    <div v-if="error" class="error">{{ error }}</div>
    <div v-if="notice" class="notice">{{ notice }}</div>

    <section class="panel">
      <table v-if="items.length">
        <thead>
          <tr>
            <th>备份文件</th>
            <th>大小</th>
            <th>生成时间</th>
            <th>操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="b in items" :key="b.name">
            <td class="mono">{{ b.name }}</td>
            <td>{{ formatSize(b.size) }}</td>
            <td>{{ formatTime(b.createdAt) }}</td>
            <td class="actions-cell">
              <button class="small-btn" @click="download(b.name)">下载</button>
              <button class="small-btn" :disabled="verifying === b.name" @click="verify(b.name)">
                {{ verifying === b.name ? '校验中...' : '校验' }}
              </button>
            </td>
          </tr>
        </tbody>
      </table>
      <div v-else-if="!loading" class="empty">暂无备份文件</div>
      <div v-if="loading" class="empty">加载中...</div>
    </section>

    <section class="panel tip-panel">
      <div class="tip-title">OpenAPI 接口文档</div>
      <p class="muted">
        后端启动后可访问 <a href="/swagger-ui.html" target="_blank" rel="noopener">Swagger UI</a>
        （<span class="mono">/swagger-ui.html</span>）查看全部接口。
      </p>
    </section>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { api } from '../services/api.js'

const router = useRouter()
const items = ref([])
const loading = ref(false)
const creating = ref(false)
const verifying = ref('')
const error = ref('')
const notice = ref('')

function formatTime(value) {
  return value ? new Date(value).toLocaleString() : '--'
}

function formatSize(size) {
  const n = Number(size) || 0
  if (n >= 1024 * 1024) return `${(n / 1024 / 1024).toFixed(2)} MB`
  if (n >= 1024) return `${(n / 1024).toFixed(1)} KB`
  return `${n} B`
}

async function fetchBackups() {
  loading.value = true
  error.value = ''
  try {
    const { data } = await api.get('/api/admin/system/backups')
    items.value = data || []
  } catch (e) {
    if (e?.response?.status === 401 || e?.response?.status === 403) {
      router.replace('/admin')
      return
    }
    error.value = e?.response?.data?.message || '加载备份列表失败'
  } finally {
    loading.value = false
  }
}

async function createBackup() {
  creating.value = true
  error.value = ''
  notice.value = ''
  try {
    const { data } = await api.post('/api/admin/system/backups')
    notice.value = `已生成备份：${data?.name || ''}`
    await fetchBackups()
  } catch (e) {
    error.value = e?.response?.data?.message || '备份失败'
  } finally {
    creating.value = false
  }
}

async function verify(name) {
  verifying.value = name
  error.value = ''
  notice.value = ''
  try {
    const { data } = await api.get(`/api/admin/system/backups/${encodeURIComponent(name)}/verify`)
    if (data?.ok) {
      notice.value = `备份校验通过：${name}`
    } else {
      error.value = `备份校验异常：${data?.result || 'unknown'}`
    }
  } catch (e) {
    error.value = e?.response?.data?.message || '校验失败'
  } finally {
    verifying.value = ''
  }
}

async function download(name) {
  error.value = ''
  try {
    const { data } = await api.get(`/api/admin/system/backups/${encodeURIComponent(name)}`, {
      responseType: 'blob'
    })
    const url = URL.createObjectURL(data)
    const link = document.createElement('a')
    link.href = url
    link.download = name
    link.click()
    URL.revokeObjectURL(url)
  } catch (e) {
    error.value = e?.response?.data?.message || '下载失败'
  }
}

onMounted(() => {
  if (!localStorage.getItem('haomei_admin_token')) {
    router.replace('/admin')
    return
  }
  fetchBackups()
})
</script>

<style scoped>
.page {
  max-width: 1000px;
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
.actions { display: flex; gap: 8px; align-items: center; }
.panel {
  background: #fff;
  border-radius: 14px;
  padding: 8px 16px 16px;
  box-shadow: 0 10px 30px rgba(15, 23, 42, 0.06);
  margin-bottom: 16px;
}
table { width: 100%; border-collapse: collapse; }
th, td { padding: 10px 8px; text-align: left; border-bottom: 1px solid #eef2f7; font-size: 13px; }
th { color: #64748b; font-weight: 600; }
.mono { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 12px; }
.actions-cell { display: flex; gap: 6px; }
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
.link-btn { color: #0f766e; text-decoration: none; font-size: 13px; }
.empty { padding: 24px; text-align: center; color: #94a3b8; }
.error { color: #b91c1c; margin: 10px 0; font-size: 13px; }
.notice { color: #15803d; margin: 10px 0; font-size: 13px; }
.tip-panel { padding: 16px; }
.tip-title { font-weight: 700; color: #0f172a; margin-bottom: 6px; }
.muted { color: #64748b; font-size: 13px; margin: 0; }
.muted a { color: #0f766e; }
</style>

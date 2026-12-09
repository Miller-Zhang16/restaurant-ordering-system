import axios from 'axios'

// 开发时留空，请求发往当前域名(5173)，由 Vite 代理到 8081，避免跨域与连不上后端
const apiBase = import.meta.env.VITE_API_BASE ?? ''

export const api = axios.create({
  baseURL: apiBase
})

function isAdminRequest(url) {
  return typeof url === 'string' && url.includes('/api/admin')
}

// 解析 JWT 过期时间，提前清理过期 token，避免每次请求都先收到 401
function isTokenExpired(token) {
  try {
    const payload = token.split('.')[1]
    const json = JSON.parse(atob(payload.replace(/-/g, '+').replace(/_/g, '/')))
    return typeof json.exp === 'number' && json.exp * 1000 <= Date.now()
  } catch (e) {
    return false
  }
}

api.interceptors.request.use((config) => {
  // 仅管理端接口携带 token，避免过期 token 影响公开的点餐/菜单接口
  if (isAdminRequest(config.url)) {
    const token = localStorage.getItem('haomei_admin_token')
    if (token && isTokenExpired(token)) {
      localStorage.removeItem('haomei_admin_token')
      window.dispatchEvent(new Event('haomei:unauthorized'))
    } else if (token) {
      config.headers = config.headers || {}
      config.headers.Authorization = `Bearer ${token}`
    }
  }
  return config
})

api.interceptors.response.use(
  (response) => response,
  (error) => {
    if (error?.response?.status === 401 && isAdminRequest(error?.config?.url)) {
      localStorage.removeItem('haomei_admin_token')
      window.dispatchEvent(new Event('haomei:unauthorized'))
    }
    return Promise.reject(error)
  }
)


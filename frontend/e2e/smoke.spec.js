import { test, expect } from '@playwright/test'

const API = 'http://localhost:8081'
const adminPassword = process.env.E2E_ADMIN_PASSWORD || 'admin123'

async function loginAsAdmin(page) {
  await page.goto('/admin')
  await page.locator('input[placeholder="admin"]').fill('admin')
  await page.locator('input[type="password"]').fill(adminPassword)
  await page.getByRole('button', { name: '登录' }).click()
  await expect(page.getByText('桌台状态')).toBeVisible()
}

test('顾客扫码点单支付后，后台可查看并完成订单', async ({ page, request }) => {
  // 通过接口获取桌台 token，模拟扫码
  const loginRes = await request.post(`${API}/api/admin/login`, {
    data: { username: 'admin', password: adminPassword }
  })
  expect(loginRes.ok()).toBeTruthy()
  const { token: adminToken } = await loginRes.json()

  const authHeader = { Authorization: `Bearer ${adminToken}` }
  const tablesRes = await request.get(`${API}/api/admin/tables`, { headers: authHeader })
  const tables = await tablesRes.json()
  const table = tables[0]

  // 顾客端：填写人数、加菜、下单并模拟支付
  await page.goto(`/?t=${table.token}`)
  await page.locator('.modal input[type="number"]').fill('2')
  await page.getByRole('button', { name: '确定' }).click()

  await expect(page.locator('.dish').first()).toBeVisible()
  await page.getByRole('button', { name: '小份 +1' }).first().click()
  await page.getByRole('button', { name: '去付款' }).click()

  await expect(page.getByText('确认付款')).toBeVisible()
  await page.getByRole('button', { name: /确认支付/ }).click()
  await expect(page.getByText('支付成功')).toBeVisible({ timeout: 25_000 })
  await page.getByRole('button', { name: '我知道了' }).click()

  // 后台：登录后选中该桌，确认订单可见并完成
  const ordersRes = await request.get(
    `${API}/api/admin/orders/table/${table.tableNo}?activeOnly=true`,
    { headers: authHeader }
  )
  const activeOrders = await ordersRes.json()
  const newestOrderId = activeOrders.items[0].id

  await loginAsAdmin(page)
  await page.locator('.status-card')
    .filter({ has: page.getByText(`桌号 ${table.tableNo}`, { exact: true }) })
    .locator('.s-no')
    .click()

  const orderCard = page.locator('.order').filter({ hasText: `订单 #${newestOrderId}` })
  await expect(orderCard).toBeVisible()
  await orderCard.getByRole('button', { name: '完成' }).click()
  await expect(orderCard).toBeHidden()
})

test('后台首页展示今日经营与趋势统计', async ({ page }) => {
  const statsResponse = page.waitForResponse(
    (r) => r.url().includes('/api/admin/stats/today') && r.request().method() === 'GET'
  )
  const rangeResponse = page.waitForResponse(
    (r) => r.url().includes('/api/admin/stats/range') && r.request().method() === 'GET'
  )

  await loginAsAdmin(page)

  await expect(page.getByText('今日经营')).toBeVisible()
  await expect(page.getByText('营业额', { exact: true })).toBeVisible()
  await expect(page.getByText('已支付订单', { exact: true })).toBeVisible()
  await expect(page.getByText('客单价', { exact: true })).toBeVisible()

  await expect(page.getByText('经营趋势')).toBeVisible()
  await expect(page.locator('.trend-chart .trend-col')).toHaveCount(7)

  expect((await statsResponse).status()).toBe(200)
  expect((await rangeResponse).status()).toBe(200)
})

test('后台订单历史页可筛选查看', async ({ page }) => {
  await loginAsAdmin(page)
  await page.getByRole('link', { name: '订单历史' }).click()

  await expect(page).toHaveURL(/\/admin\/orders$/)
  await expect(page.getByRole('heading', { name: '订单历史' })).toBeVisible()
  await expect(page.locator('tbody tr').first()).toBeVisible()

  const responsePromise = page.waitForResponse(
    (r) => r.url().includes('/api/admin/orders') && r.request().method() === 'GET'
  )
  await page.locator('.status-select').selectOption('COMPLETED')
  await responsePromise

  await expect(page.locator('.error')).toHaveCount(0)
  await expect(page.getByText('上一页')).toBeVisible()
  await expect(page.getByText('下一页')).toBeVisible()
})

test('后台订单历史页记住最近筛选', async ({ page }) => {
  await loginAsAdmin(page)
  await page.getByRole('link', { name: '订单历史' }).click()
  await expect(page.getByRole('heading', { name: '订单历史' })).toBeVisible()

  await page.locator('.status-select').selectOption('COMPLETED')
  await expect(page).toHaveURL(/status=COMPLETED/)

  // 不带查询参数重新进入，应从 localStorage 恢复筛选
  await page.goto('/admin/orders')
  await expect(page.locator('.status-select')).toHaveValue('COMPLETED')
  await expect(page).toHaveURL(/status=COMPLETED/)
})

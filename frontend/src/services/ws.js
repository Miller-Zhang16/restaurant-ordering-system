import { Client } from '@stomp/stompjs'
import SockJS from 'sockjs-client'

let client = null

export function connectHaomeiWs({ onOrder, onMenu, orderTopic, token } = {}) {
  if (client && client.active) return client

  client = new Client({
    // Vite 会把 /ws 代理到后端的 WebSocket 端点
    webSocketFactory: () => new SockJS('/ws'),
    connectHeaders: token ? { Authorization: `Bearer ${token}` } : {},
    reconnectDelay: 5000,
    debug: false,
    onConnect: () => {
      // 顾客订阅自己桌台的 token 频道；管理端订阅需管理员 token 的频道
      if (onOrder && orderTopic) {
        client.subscribe(orderTopic, (message) => {
          try {
            onOrder(JSON.parse(message.body))
          } catch (e) {}
        })
      }
      if (onMenu) {
        client.subscribe('/topic/menu', (message) => {
          try {
            onMenu(JSON.parse(message.body))
          } catch (e) {}
        })
      }
    }
  })

  client.activate()
  return client
}

export function disconnectHaomeiWs() {
  const current = client
  client = null
  if (current) {
    try {
      current.deactivate()
    } catch (e) {}
  }
}

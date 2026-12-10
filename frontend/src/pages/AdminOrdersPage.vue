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
        <div class="view-group">
          <select v-model="activeView" class="view-select" @change="applyView(activeView)">
            <option value="">筛选视图</option>
            <option v-for="view in views" :key="view.name" :value="view.name">{{ view.name }}</option>
          </select>
          <button class="small-btn" @click="saveCurrentView">保存视图</button>
          <button class="small-btn" :disabled="!activeView" @click="deleteCurrentView">删除视图</button>
        </div>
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
        <select v-model="archivedScope" class="archived-select" @change="applyFilters">
          <option value="false">未归档</option>
          <option value="true">已归档</option>
          <option value="all">全部订单</option>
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
        <button class="export-btn" @click="openExport()" :disabled="exporting || loading">
          {{ exporting ? '导出中...' : '导出 CSV' }}
        </button>
        <button class="small-btn" :class="{ 'alert-on': showAdvanced }" @click="showAdvanced = !showAdvanced">高级筛选</button>
        <button class="small-btn" @click="openReport">销售报表</button>
        <button class="small-btn" @click="openBusinessReport">经营报表</button>
        <button class="small-btn" @click="openReconciliation">支付对账</button>
        <button class="small-btn" @click="openStoreSettings">小票设置</button>
        <button
          class="small-btn"
          :class="{ 'alert-on': soundEnabled }"
          :title="soundEnabled ? '点击关闭新订单提示音' : '点击开启新订单提示音'"
          @click="toggleSound"
        >提示音：{{ soundEnabled ? '开' : '关' }}</button>
        <button
          class="small-btn"
          :class="{ 'alert-on': desktopEnabled }"
          :title="desktopEnabled ? '点击关闭桌面通知' : '点击开启桌面通知'"
          @click="toggleDesktop"
        >桌面通知：{{ desktopEnabled ? '开' : '关' }}</button>
        <RouterLink to="/admin/kds" class="link-btn">后厨看板</RouterLink>
        <RouterLink to="/admin/members" class="link-btn">会员档案</RouterLink>
        <RouterLink to="/admin/queue" class="link-btn">排队叫号</RouterLink>
        <button class="small-btn" @click="openAuditLogs">审计日志</button>
        <RouterLink to="/admin" class="link-btn">返回后台</RouterLink>
      </div>
    </header>

    <div v-if="showAdvanced" class="advanced-panel">
      <select v-model="paymentMethod" class="payment-method-select" @change="applyFilters">
        <option value="">全部支付方式</option>
        <option value="WECHAT">微信支付</option>
        <option value="ALIPAY">支付宝</option>
        <option value="CASH">现金</option>
      </select>
      <input v-model="minAmount" class="filter-input range-input" type="number" min="0" step="0.01" placeholder="最低金额" @keyup.enter="applyFilters" />
      <span class="date-sep">至</span>
      <input v-model="maxAmount" class="filter-input range-input" type="number" min="0" step="0.01" placeholder="最高金额" @keyup.enter="applyFilters" />
      <input v-model="minDiners" class="filter-input range-input" type="number" min="1" placeholder="最少人数" @keyup.enter="applyFilters" />
      <span class="date-sep">至</span>
      <input v-model="maxDiners" class="filter-input range-input" type="number" min="1" placeholder="最多人数" @keyup.enter="applyFilters" />
      <select v-model="tagFilter" class="tag-select" @change="applyFilters">
        <option value="">全部标签</option>
        <option v-for="t in tagOptions" :key="t" :value="t">{{ t }}</option>
      </select>
      <label class="urgent-check">
        <input v-model="urgentOnly" type="checkbox" @change="applyFilters" />
        仅看加急
      </label>
      <button @click="applyFilters" :disabled="loading">应用</button>
      <button @click="clearAdvancedFilters" :disabled="loading">清空高级筛选</button>
    </div>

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
      <span>已选 <b>{{ selectedIds.length }}</b> 笔订单</span>
      <button v-if="archivedScope !== 'true'" class="small-btn" :disabled="batchLoading || loading" @click="selectAllFiltered">全选筛选结果</button>
      <button class="small-btn" :disabled="batchLoading || loading" @click="archiveFiltered">
        {{ archivedScope === 'true' ? '恢复筛选结果' : '归档筛选结果' }}
      </button>
      <template v-if="selectedIds.length">
        <template v-if="archivedScope !== 'true'">
          <button class="small-btn" :disabled="batchLoading" @click="batchUpdate('COOKING')">批量开始制作</button>
          <button class="small-btn primary-btn" :disabled="batchLoading" @click="batchUpdate('COMPLETED')">批量完成</button>
          <button class="small-btn danger-btn" :disabled="batchLoading" @click="batchUpdate('CANCELLED')">批量取消</button>
          <button class="small-btn" :disabled="batchLoading || printLoading" @click="printSelectedReceipts">
            {{ printLoading ? '生成中...' : '批量打印小票' }}
          </button>
        </template>
        <button class="small-btn" :disabled="batchLoading || exporting" @click="openExport(selectedIds)">
          {{ exporting ? '导出中...' : '导出选中' }}
        </button>
        <button class="small-btn" :disabled="batchLoading" @click="batchArchive(archivedScope !== 'true')">
          {{ archivedScope === 'true' ? '批量恢复' : '批量归档' }}
        </button>
        <button class="small-btn" :disabled="batchLoading" @click="batchAddTag">批量加标签</button>
        <button class="small-btn" :disabled="batchLoading" @click="batchSetUrgent(true)">批量加急</button>
        <button class="small-btn" :disabled="batchLoading" @click="batchSetUrgent(false)">取消加急</button>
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
                  :disabled="(!isArchivedView && isFinalStatus(o.status)) || batchLoading"
                  @change="toggleSelect(o.id)"
                />
              </td>
              <td data-label="订单号">
                #{{ o.id }}
                <span v-if="o.urgent" class="urgent-tag">加急</span>
                <div v-if="o.tags && o.tags.length" class="tag-list">
                  <span v-for="t in o.tags" :key="t" class="order-tag">{{ t }}</span>
                </div>
              </td>
              <td data-label="桌号">{{ o.tableNo }}</td>
              <td data-label="下单时间">{{ formatTime(o.createdAt) }}</td>
              <td data-label="人数">{{ o.diners }}</td>
              <td data-label="金额">
                ¥ {{ o.amount }}
                <div v-if="refundedAmount(o) > 0" class="refund-hint">已退 ¥ {{ refundedAmount(o) }}</div>
              </td>
              <td data-label="支付状态">{{ paymentLabel(o.paymentStatus) }}</td>
              <td data-label="订单状态">
                <span class="tag" :class="o.status">{{ statusLabel(o.status) }}</span>
                <span v-if="o.archived" class="archived-tag">已归档</span>
              </td>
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
                  <div v-if="Number(o.discountAmount) > 0" class="muted">
                    原价 ¥ {{ o.originalAmount }}，优惠 ¥ {{ o.discountAmount }}
                    <span v-if="o.couponCode">（券 {{ o.couponCode }}）</span>
                    <span v-if="o.pointsUsed">（积分 {{ o.pointsUsed }}）</span>
                  </div>
                  <div v-if="o.customerName" class="muted">
                    顾客：{{ o.customerName }}
                    <button class="small-btn inline-btn" @click="openProfile(o.customerName)">消费档案</button>
                  </div>
                  <div v-if="o.remark" class="muted">备注：{{ o.remark }}</div>
                  <div v-if="o.invoiceTitle" class="muted">
                    发票：{{ o.invoiceTitle }}<span v-if="o.invoiceTaxNo">（{{ o.invoiceTaxNo }}）</span>
                  </div>
                  <div class="pay-meta">
                    <span>支付方式：{{ payMethodLabel(o.paymentMethod) }}</span>
                    <span>支付状态：{{ paymentLabel(o.paymentStatus) }}</span>
                    <span>已支付：{{ o.paid ? '是' : '否' }}</span>
                    <span v-if="o.paymentAttemptId">支付单号：{{ o.paymentAttemptId }}</span>
                    <span v-if="o.handledBy">操作人：{{ o.handledBy }}</span>
                    <span v-if="o.cancelReason">取消原因：{{ o.cancelReason }}</span>
                    <span v-if="refundedAmount(o) > 0">已退款：¥ {{ refundedAmount(o) }}（可退 ¥ {{ refundableAmount(o) }}）</span>
                    <span v-if="o.archived">归档时间：{{ formatTime(o.archivedAt) }}</span>
                  </div>
                  <div class="detail-actions">
                    <button class="small-btn primary-btn" @click="openReceipt(o.id)">查看小票</button>
                    <button class="small-btn" @click="openReceipt(o.id, true)">预结单</button>
                    <button
                      v-if="o.status === 'PENDING' || o.status === 'COOKING'"
                      class="small-btn"
                      @click="openSplit(o)"
                    >拆单</button>
                    <button v-if="canRefund(o)" class="small-btn danger-btn" @click="openRefund(o)">退款</button>
                    <button class="small-btn" @click="editTags(o)">编辑标签</button>
                    <button class="small-btn" :class="{ 'alert-on': o.urgent }" @click="toggleUrgent(o)">
                      {{ o.urgent ? '取消加急' : '设为加急' }}
                    </button>
                    <button v-if="o.archived" class="small-btn" :disabled="batchLoading" @click="unarchiveOrder(o)">恢复归档</button>
                    <button class="small-btn" @click="toggleAudit(o.id)">
                      {{ auditOpen[o.id] ? '收起日志' : '操作日志' }}
                    </button>
                  </div>
                  <div v-if="auditOpen[o.id]" class="audit-panel">
                    <div v-if="auditLoading[o.id]" class="muted">加载中...</div>
                    <div v-else-if="(auditLogs[o.id] || []).length" class="audit-list">
                      <div v-for="log in auditLogs[o.id]" :key="log.id" class="audit-row">
                        <span class="audit-time">{{ formatTime(log.createdAt) }}</span>
                        <span class="audit-action">{{ log.actionLabel }}</span>
                        <span class="audit-detail">{{ log.detail || '--' }}</span>
                        <span class="muted">{{ log.operator || '--' }}</span>
                      </div>
                    </div>
                    <div v-else class="muted">暂无操作日志</div>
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
          <h2>{{ receiptTitle }}</h2>
          <button class="close-btn" @click="closeReceipt">×</button>
        </div>
        <div v-if="receiptLoading" class="empty">加载中...</div>
        <div v-else-if="receipt" class="receipt-print-area">
          <div class="receipt-title">{{ storeSettings.storeName || '好美餐厅' }}</div>
          <div v-if="storeSettings.address || storeSettings.phone" class="receipt-meta receipt-store-meta">
            <span v-if="storeSettings.address">{{ storeSettings.address }}</span>
            <span v-if="storeSettings.phone">电话：{{ storeSettings.phone }}</span>
          </div>
          <div class="receipt-meta">
            <span>订单号：#{{ receipt.id }}</span>
            <span>桌号：{{ receipt.tableNo }}</span>
            <span>时间：{{ formatTime(receipt.createdAt) }}</span>
            <span v-if="receipt.customerName">顾客：{{ receipt.customerName }}</span>
          <span v-if="receipt.invoiceTitle">
            发票：{{ receipt.invoiceTitle }}<span v-if="receipt.invoiceTaxNo">（{{ receipt.invoiceTaxNo }}）</span>
          </span>
            <span>人数：{{ receipt.diners }}</span>
          </div>
          <div v-if="storeSettings.showItems" class="receipt-items">
            <div v-for="(item, idx) in receipt.items" :key="idx" class="receipt-item">
              <span class="name">{{ item.dishName }}（{{ item.portion === 'LARGE' ? '大份' : '小份' }}）</span>
              <span class="qty">× {{ item.quantity }}</span>
              <span class="amt">¥ {{ item.totalPrice }}</span>
            </div>
          </div>
          <div class="receipt-total">合计：¥ {{ receipt.amount }}</div>
          <div v-if="Number(receipt.discountAmount) > 0" class="receipt-meta">
            <span>原价：¥ {{ receipt.originalAmount }}</span>
            <span>优惠：¥ {{ receipt.discountAmount }}</span>
            <span v-if="receipt.couponCode">券码：{{ receipt.couponCode }}</span>
            <span v-if="receipt.pointsUsed">使用积分：{{ receipt.pointsUsed }}</span>
          </div>
          <div v-if="refundedAmount(receipt) > 0" class="receipt-total refund-total">
            已退款：¥ {{ refundedAmount(receipt) }}
          </div>
          <div class="receipt-meta">
            <span>支付方式：{{ payMethodLabel(receipt.paymentMethod) }}</span>
            <span>支付状态：{{ paymentLabel(receipt.paymentStatus) }}</span>
            <span>订单状态：{{ statusLabel(receipt.status) }}</span>
            <span v-if="receipt.handledBy">操作人：{{ receipt.handledBy }}</span>
          </div>
          <div v-if="receipt.remark" class="muted">备注：{{ receipt.remark }}</div>
          <div v-if="receipt.cancelReason" class="muted">取消原因：{{ receipt.cancelReason }}</div>
          <div v-if="storeSettings.footerText" class="receipt-footer">{{ storeSettings.footerText }}</div>
        </div>
        <div class="receipt-actions">
          <button class="small-btn" @click="closeReceipt">关闭</button>
          <button class="small-btn primary-btn" :disabled="receiptLoading || !receipt" @click="printReceipt">打印</button>
        </div>
      </div>
    </div>

    <div v-if="refundOpen" class="receipt-overlay" @click.self="closeRefund">
      <div class="receipt-card refund-card">
        <div class="receipt-head">
          <h2>订单退款 #{{ refundOrder?.id }}</h2>
          <button class="close-btn" @click="closeRefund">×</button>
        </div>
        <div v-if="refundOrder" class="refund-summary">
          <span>订单金额：¥ {{ refundOrder.amount }}</span>
          <span>已退款：¥ {{ refundedAmount(refundOrder) }}</span>
          <span>可退余额：¥ {{ refundableAmount(refundOrder) }}</span>
        </div>
        <div class="refund-form">
          <label class="refund-field">
            退款金额
            <input
              v-model="refundAmount"
              class="filter-input"
              type="number"
              min="0.01"
              step="0.01"
              :max="refundableAmount(refundOrder)"
            />
          </label>
          <label class="refund-field">
            退款原因
            <input v-model.trim="refundReason" class="filter-input" type="text" maxlength="255" placeholder="可选" />
          </label>
          <div class="refund-actions">
            <button class="small-btn" :disabled="refundSubmitting" @click="fillFullRefund">全额退款</button>
            <button class="small-btn primary-btn" :disabled="refundSubmitting" @click="submitRefund">
              {{ refundSubmitting ? '提交中...' : '确认退款' }}
            </button>
          </div>
        </div>
        <div class="refund-history-title">退款记录</div>
        <div v-if="refundHistoryLoading" class="empty">加载中...</div>
        <div v-else-if="refundHistory.length" class="refund-history">
          <div v-for="item in refundHistory" :key="item.id" class="refund-row">
            <span>{{ formatTime(item.createdAt) }}</span>
            <span class="refund-amount">¥ {{ item.amount }}</span>
            <span>{{ item.operator || '--' }}</span>
            <span class="muted">{{ item.reason || '--' }}</span>
          </div>
        </div>
        <div v-else class="muted">暂无退款记录</div>
      </div>
    </div>

    <div v-if="settingsOpen" class="receipt-overlay" @click.self="settingsOpen = false">
      <div class="receipt-card">
        <div class="receipt-head">
          <h2>小票与门店设置</h2>
          <button class="close-btn" @click="settingsOpen = false">×</button>
        </div>
        <div class="settings-form">
          <label class="refund-field">
            门店名称
            <input v-model.trim="settingsForm.storeName" class="filter-input" type="text" maxlength="80" />
          </label>
          <label class="refund-field">
            门店地址
            <input v-model.trim="settingsForm.address" class="filter-input" type="text" maxlength="255" placeholder="可选" />
          </label>
          <label class="refund-field">
            联系电话
            <input v-model.trim="settingsForm.phone" class="filter-input" type="text" maxlength="40" placeholder="可选" />
          </label>
          <label class="refund-field">
            页脚标语
            <input v-model.trim="settingsForm.footerText" class="filter-input" type="text" maxlength="255" placeholder="可选" />
          </label>
          <label class="settings-check">
            <input v-model="settingsForm.showItems" type="checkbox" />
            小票打印菜品明细
          </label>
        </div>
        <div class="receipt-actions">
          <button class="small-btn" @click="settingsOpen = false">取消</button>
          <button class="small-btn primary-btn" :disabled="settingsSaving" @click="saveStoreSettings">
            {{ settingsSaving ? '保存中...' : '保存设置' }}
          </button>
        </div>
      </div>
    </div>

    <div v-if="reportOpen" class="receipt-overlay" @click.self="reportOpen = false">
      <div class="receipt-card report-card">
        <div class="receipt-head">
          <h2>销售报表</h2>
          <button class="close-btn" @click="reportOpen = false">×</button>
        </div>
        <div v-if="reportLoading" class="empty">加载中...</div>
        <template v-else-if="report">
          <div class="report-summary">
            <span>订单数：<b>{{ report.totalOrders }}</b></span>
            <span>订单金额：<b>¥ {{ report.totalAmount }}</b></span>
          </div>
          <div class="report-section-title">菜品销量 TOP</div>
          <div v-if="report.dishRanking.length" class="report-list">
            <div class="report-row report-head-row">
              <span>菜品</span><span>数量</span><span>金额</span>
            </div>
            <div v-for="row in report.dishRanking" :key="row.dishName" class="report-row">
              <span>{{ row.dishName }}</span><span>{{ row.quantity }}</span><span>¥ {{ row.amount }}</span>
            </div>
          </div>
          <div v-else class="muted">暂无菜品数据</div>
          <div class="report-section-title">下单时段分布</div>
          <div v-if="activeHourly.length" class="report-list">
            <div class="report-row report-head-row">
              <span>时段</span><span>订单数</span><span>金额</span>
            </div>
            <div v-for="row in activeHourly" :key="row.hour" class="report-row">
              <span>{{ String(row.hour).padStart(2, '0') }}:00 - {{ String(row.hour).padStart(2, '0') }}:59</span>
              <span>{{ row.orders }}</span><span>¥ {{ row.amount }}</span>
            </div>
          </div>
          <div v-else class="muted">暂无时段数据</div>
        </template>
        <div class="receipt-actions">
          <button class="small-btn" @click="reportOpen = false">关闭</button>
          <button class="small-btn primary-btn" :disabled="reportLoading || !report" @click="exportReport">导出报表 CSV</button>
        </div>
      </div>
    </div>

    <div v-if="businessOpen" class="receipt-overlay" @click.self="businessOpen = false">
      <div class="receipt-card report-card">
        <div class="receipt-head">
          <h2>经营报表（含成本毛利）</h2>
          <button class="close-btn" @click="businessOpen = false">×</button>
        </div>
        <div class="audit-toolbar">
          <select v-model="businessGranularity" class="sort-select" @change="fetchBusinessReport">
            <option value="day">按日</option>
            <option value="month">按月</option>
          </select>
          <span class="muted">日期范围沿用顶部筛选（{{ from || '最早' }} ~ {{ to || '今天' }}）</span>
        </div>
        <div v-if="businessLoading" class="empty">加载中...</div>
        <template v-else-if="business">
          <div class="report-summary">
            <span>订单数：<b>{{ business.totalOrders }}</b></span>
            <span>营业额：<b>¥ {{ business.totalRevenue }}</b></span>
            <span>成本：<b>¥ {{ business.totalCost }}</b></span>
            <span>毛利：<b>¥ {{ business.totalGrossProfit }}</b></span>
          </div>
          <div v-if="business.rows.length" class="report-list">
            <div class="report-row report-row-7 report-head-row">
              <span>期间</span><span>订单</span><span>已支付</span><span>营业额</span><span>退款</span><span>成本</span><span>毛利</span>
            </div>
            <div v-for="row in business.rows" :key="row.period" class="report-row report-row-7">
              <span>{{ row.period }}</span>
              <span>{{ row.orderCount }}</span>
              <span>{{ row.paidOrders }}</span>
              <span>¥ {{ row.revenue }}</span>
              <span>¥ {{ row.refunded }}</span>
              <span>¥ {{ row.cost }}</span>
              <span>¥ {{ row.grossProfit }}</span>
            </div>
          </div>
          <div v-else class="muted">当前范围暂无数据</div>
        </template>
        <div class="receipt-actions">
          <button class="small-btn" @click="businessOpen = false">关闭</button>
          <button class="small-btn primary-btn" :disabled="businessLoading || !business" @click="exportBusinessReport">导出 Excel</button>
        </div>
      </div>
    </div>

    <div v-if="splitOpen && splitOrder" class="receipt-overlay" @click.self="splitOpen = false">
      <div class="receipt-card">
        <div class="receipt-head">
          <h2>拆单 #{{ splitOrder.id }}</h2>
          <button class="close-btn" @click="splitOpen = false">×</button>
        </div>
        <div class="muted" style="margin:8px 0;">
          填写要拆到新订单的数量（不超过剩余数量），优惠与积分会按金额比例分摊到两单。
        </div>
        <div class="split-list">
          <div v-for="item in splitOrder.items" :key="item.id" class="split-row">
            <span class="split-name">{{ item.dishName }}（{{ item.portion === 'LARGE' ? '大份' : '小份' }}）</span>
            <span class="muted">剩余 {{ item.quantity }}</span>
            <input
              v-model.number="splitQty[item.id]"
              class="filter-input split-input"
              type="number"
              min="0"
              :max="item.quantity"
            />
          </div>
        </div>
        <div class="receipt-actions">
          <button class="small-btn" @click="splitOpen = false">取消</button>
          <button class="small-btn primary-btn" :disabled="splitSaving" @click="submitSplit">
            {{ splitSaving ? '拆单中...' : '确认拆单' }}
          </button>
        </div>
      </div>
    </div>

    <div v-if="reconcileOpen" class="receipt-overlay" @click.self="reconcileOpen = false">
      <div class="receipt-card report-card">
        <div class="receipt-head">
          <h2>支付对账</h2>
          <button class="close-btn" @click="reconcileOpen = false">×</button>
        </div>
        <div v-if="reconcileLoading" class="empty">加载中...</div>
        <template v-else-if="reconciliation">
          <div v-if="reconciliation.rows.length" class="report-list">
            <div class="report-row report-row-4 report-head-row">
              <span>支付方式</span><span>已支付单数</span><span>已收金额</span><span>退款 / 净收入</span>
            </div>
            <div v-for="row in reconciliation.rows" :key="row.paymentMethod" class="report-row report-row-4">
              <span>{{ payMethodLabel(row.paymentMethod) }}</span>
              <span>{{ row.paidOrders }}</span>
              <span>¥ {{ row.paidAmount }}</span>
              <span>¥ {{ row.refundedAmount }} / ¥ {{ row.netAmount }}</span>
            </div>
          </div>
          <div v-else class="muted">当前筛选下没有已支付订单</div>
          <div class="report-summary report-totals">
            <span>已收合计：<b>¥ {{ reconciliation.totalPaid }}</b></span>
            <span>退款合计：<b>¥ {{ reconciliation.totalRefunded }}</b></span>
            <span>净收入：<b>¥ {{ reconciliation.totalNet }}</b></span>
          </div>
        </template>
        <div class="receipt-actions">
          <button class="small-btn" @click="reconcileOpen = false">关闭</button>
          <button class="small-btn primary-btn" :disabled="reconcileLoading || !reconciliation" @click="exportReconciliation">导出对账 CSV</button>
        </div>
      </div>
    </div>

    <div v-if="auditLogsOpen" class="receipt-overlay" @click.self="auditLogsOpen = false">
      <div class="receipt-card report-card">
        <div class="receipt-head">
          <h2>操作审计日志</h2>
          <button class="close-btn" @click="auditLogsOpen = false">×</button>
        </div>
        <div class="audit-toolbar">
          <span class="muted">清理截止日期之前的历史日志：</span>
          <input v-model="auditCleanupDate" class="filter-input" type="date" />
          <button class="small-btn" :disabled="!auditCleanupDate" @click="cleanupAuditLogs">清理</button>
        </div>
        <div v-if="auditLogLoading" class="empty">加载中...</div>
        <div v-else-if="auditLogList.length" class="audit-list">
          <div class="audit-row audit-row-head">
            <span>时间</span><span>操作</span><span>详情</span><span>操作人</span>
          </div>
          <div v-for="log in auditLogList" :key="log.id" class="audit-row">
            <span class="audit-time">{{ formatTime(log.createdAt) }}</span>
            <span class="audit-action">{{ log.actionLabel }}</span>
            <span class="audit-detail">{{ log.detail || '--' }}</span>
            <span class="muted">{{ log.operator || '--' }}</span>
          </div>
        </div>
        <div v-else class="muted">暂无审计日志</div>
        <div class="pager audit-pager">
          <button class="small-btn" :disabled="auditLogPage <= 0 || auditLogLoading" @click="goAuditPage(auditLogPage - 1)">上一页</button>
          <span>第 {{ auditLogPage + 1 }} / {{ Math.max(auditLogPages, 1) }} 页</span>
          <button class="small-btn" :disabled="auditLogPage >= auditLogPages - 1 || auditLogLoading" @click="goAuditPage(auditLogPage + 1)">下一页</button>
        </div>
        <div class="receipt-actions">
          <button class="small-btn" @click="auditLogsOpen = false">关闭</button>
        </div>
      </div>
    </div>

    <div v-if="exportOpen" class="receipt-overlay" @click.self="exportOpen = false">
      <div class="receipt-card">
        <div class="receipt-head">
          <h2>导出订单 CSV</h2>
          <button class="close-btn" @click="exportOpen = false">×</button>
        </div>
        <div class="export-hint muted">
          导出范围：{{ exportTargetIds ? `所选 ${exportTargetIds.length} 笔订单` : '当前筛选结果' }}
        </div>
        <div class="export-fields">
          <label v-for="col in exportColumnOptions" :key="col.key" class="export-check">
            <input v-model="exportFields" type="checkbox" :value="col.key" />
            {{ col.label }}
          </label>
        </div>
        <div class="receipt-actions">
          <button class="small-btn" @click="selectAllExportFields">全选</button>
          <button class="small-btn" @click="clearExportFields">清空</button>
          <button class="small-btn" @click="exportOpen = false">取消</button>
          <button class="small-btn primary-btn" :disabled="exporting" @click="submitExport">
            {{ exporting ? '导出中...' : '开始导出' }}
          </button>
        </div>
      </div>
    </div>

    <div v-if="profileOpen" class="receipt-overlay" @click.self="profileOpen = false">
      <div class="receipt-card profile-card">
        <div class="receipt-head">
          <h2>顾客消费档案 · {{ profileName }}</h2>
          <button class="close-btn" @click="profileOpen = false">×</button>
        </div>
        <div v-if="profileLoading" class="empty">加载中...</div>
        <template v-else-if="profile">
          <div class="profile-summary">
            <span>订单数：<b>{{ profile.orderCount }}</b></span>
            <span>已支付：<b>{{ profile.paidOrderCount }}</b></span>
            <span>消费总额：<b>¥ {{ profile.totalAmount }}</b></span>
            <span>客单价：<b>¥ {{ profile.averageOrderValue }}</b></span>
            <span>退款合计：<b>¥ {{ profile.refundedAmount }}</b></span>
          </div>
          <div class="report-summary">
            <span>首次下单：{{ formatTime(profile.firstOrderAt) }}</span>
            <span>最近下单：{{ formatTime(profile.lastOrderAt) }}</span>
          </div>
          <div class="report-section-title">常点菜品 TOP</div>
          <div v-if="profile.topDishes.length" class="report-list">
            <div class="report-row report-head-row">
              <span>菜品</span><span>数量</span><span>金额</span>
            </div>
            <div v-for="row in profile.topDishes" :key="row.dishName" class="report-row">
              <span>{{ row.dishName }}</span><span>{{ row.quantity }}</span><span>¥ {{ row.amount }}</span>
            </div>
          </div>
          <div v-else class="muted">暂无菜品数据</div>
        </template>
        <div class="receipt-actions">
          <button class="small-btn" @click="profileOpen = false">关闭</button>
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
const archivedScope = ref('false')
const refundOpen = ref(false)
const refundOrder = ref(null)
const refundAmount = ref('')
const refundReason = ref('')
const refundSubmitting = ref(false)
const refundHistory = ref([])
const refundHistoryLoading = ref(false)
const storeSettings = ref({
  storeName: '好美餐厅',
  address: '',
  phone: '',
  footerText: '',
  showItems: true
})
const settingsOpen = ref(false)
const settingsSaving = ref(false)
const settingsForm = ref({ storeName: '好美餐厅', address: '', phone: '', footerText: '', showItems: true })
const soundEnabled = ref(false)
const desktopEnabled = ref(false)
const ALERT_STORAGE_KEY = 'haomei_admin_alerts'
const knownOrderIds = new Set()
let alertsInitialized = false
const showAdvanced = ref(false)
const paymentMethod = ref('')
const minAmount = ref('')
const maxAmount = ref('')
const minDiners = ref('')
const maxDiners = ref('')
const tagFilter = ref('')
const urgentOnly = ref(false)
const tagOptions = ref([])
const reportOpen = ref(false)
const reportLoading = ref(false)
const report = ref(null)
const businessOpen = ref(false)
const businessLoading = ref(false)
const business = ref(null)
const businessGranularity = ref('day')
const receiptTitle = ref('订单小票')
const splitOpen = ref(false)
const splitOrder = ref(null)
const splitQty = ref({})
const splitSaving = ref(false)
const reconcileOpen = ref(false)
const reconcileLoading = ref(false)
const reconciliation = ref(null)
const VIEW_STORAGE_KEY = 'haomei_admin_order_views'
const views = ref([])
const activeView = ref('')
const exportOpen = ref(false)
const exportTargetIds = ref(null)
const exportFields = ref([])
const auditOpen = ref({})
const auditLogs = ref({})
const auditLoading = ref({})
const profileOpen = ref(false)
const profileLoading = ref(false)
const profileName = ref('')
const profile = ref(null)
const auditLogsOpen = ref(false)
const auditLogList = ref([])
const auditLogLoading = ref(false)
const auditLogPage = ref(0)
const auditLogPages = ref(0)
const auditLogTotal = ref(0)
const auditCleanupDate = ref('')

const exportColumnOptions = [
  { key: 'id', label: '订单号' },
  { key: 'tableNo', label: '桌号' },
  { key: 'createdAt', label: '下单时间' },
  { key: 'diners', label: '人数' },
  { key: 'amount', label: '金额(元)' },
  { key: 'paymentStatus', label: '支付状态' },
  { key: 'status', label: '订单状态' },
  { key: 'paymentMethod', label: '支付方式' },
  { key: 'customerName', label: '顾客姓名' },
  { key: 'remark', label: '备注' },
  { key: 'cancelReason', label: '取消原因' },
  { key: 'handledBy', label: '操作人' },
  { key: 'refundedAmount', label: '退款金额(元)' },
  { key: 'tags', label: '标签' },
  { key: 'urgent', label: '加急' },
  { key: 'paidAt', label: '支付时间' },
  { key: 'completedAt', label: '完成时间' }
]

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

const isArchivedView = computed(() => archivedScope.value === 'true')

const selectableOrders = computed(() =>
  isArchivedView.value
    ? orders.value
    : orders.value.filter((o) => !isFinalStatus(o.status))
)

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
  params.archived = archivedScope.value
  if (paymentMethod.value) params.paymentMethod = paymentMethod.value
  if (minAmount.value !== '' && minAmount.value !== null) params.minAmount = minAmount.value
  if (maxAmount.value !== '' && maxAmount.value !== null) params.maxAmount = maxAmount.value
  if (minDiners.value !== '' && minDiners.value !== null) params.minDiners = minDiners.value
  if (maxDiners.value !== '' && maxDiners.value !== null) params.maxDiners = maxDiners.value
  if (tagFilter.value) params.tag = tagFilter.value
  if (urgentOnly.value) params.urgent = true
  return params
}

function syncQuery() {
  const query = {}
  if (status.value) query.status = status.value
  if (paymentStatus.value) query.paymentStatus = paymentStatus.value
  if (keyword.value) query.keyword = keyword.value
  if (from.value) query.from = from.value
  if (to.value) query.to = to.value
  if (archivedScope.value !== 'false') query.archived = archivedScope.value
  if (paymentMethod.value) query.paymentMethod = paymentMethod.value
  if (minAmount.value !== '' && minAmount.value !== null) query.minAmount = String(minAmount.value)
  if (maxAmount.value !== '' && maxAmount.value !== null) query.maxAmount = String(maxAmount.value)
  if (minDiners.value !== '' && minDiners.value !== null) query.minDiners = String(minDiners.value)
  if (maxDiners.value !== '' && maxDiners.value !== null) query.maxDiners = String(maxDiners.value)
  if (tagFilter.value) query.tag = tagFilter.value
  if (urgentOnly.value) query.urgent = 'true'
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
    if (['false', 'true', 'all'].includes(saved.archived)) archivedScope.value = saved.archived
    if (['WECHAT', 'ALIPAY', 'CASH'].includes(saved.paymentMethod)) paymentMethod.value = saved.paymentMethod
    if (typeof saved.minAmount === 'string' || typeof saved.minAmount === 'number') minAmount.value = String(saved.minAmount)
    if (typeof saved.maxAmount === 'string' || typeof saved.maxAmount === 'number') maxAmount.value = String(saved.maxAmount)
    if (typeof saved.minDiners === 'string' || typeof saved.minDiners === 'number') minDiners.value = String(saved.minDiners)
    if (typeof saved.maxDiners === 'string' || typeof saved.maxDiners === 'number') maxDiners.value = String(saved.maxDiners)
    if (typeof saved.tag === 'string') tagFilter.value = saved.tag
    urgentOnly.value = Boolean(saved.urgent)
    if (allowedSorts.includes(saved.sort)) sort.value = saved.sort
    const savedSize = Number(saved.size)
    if (allowedSizes.includes(savedSize)) size.value = savedSize
  } catch (e) {
    // 本地配置损坏时忽略
  }
}

function filtersSnapshot() {
  return {
    status: status.value,
    paymentStatus: paymentStatus.value,
    keyword: keyword.value,
    from: from.value,
    to: to.value,
    archived: archivedScope.value,
    paymentMethod: paymentMethod.value,
    minAmount: minAmount.value,
    maxAmount: maxAmount.value,
    minDiners: minDiners.value,
    maxDiners: maxDiners.value,
    tag: tagFilter.value,
    urgent: urgentOnly.value,
    sort: sort.value,
    size: size.value
  }
}

function saveStoredFilters() {
  try {
    localStorage.setItem(FILTER_STORAGE_KEY, JSON.stringify(filtersSnapshot()))
  } catch (e) {
    // 隐私模式等场景写入失败时忽略
  }
}

function loadViews() {
  try {
    const raw = localStorage.getItem(VIEW_STORAGE_KEY)
    const saved = raw ? JSON.parse(raw) : []
    views.value = Array.isArray(saved)
      ? saved.filter((view) => view && typeof view.name === 'string' && view.filters)
      : []
  } catch (e) {
    views.value = []
  }
}

function persistViews() {
  try {
    localStorage.setItem(VIEW_STORAGE_KEY, JSON.stringify(views.value))
  } catch (e) {
    // 隐私模式等场景写入失败时忽略
  }
}

function saveCurrentView() {
  const input = window.prompt('为当前筛选条件命名（最多 20 字）')
  if (input === null) return
  const name = input.trim().slice(0, 20)
  if (!name) {
    error.value = '视图名称不能为空'
    return
  }
  const view = { name, filters: filtersSnapshot() }
  const index = views.value.findIndex((item) => item.name === name)
  if (index >= 0) views.value.splice(index, 1, view)
  else views.value.push(view)
  persistViews()
  activeView.value = name
  notice.value = `筛选视图「${name}」已保存`
}

function applyView(name) {
  activeView.value = name
  const view = views.value.find((item) => item.name === name)
  if (!view) return
  const saved = view.filters || {}
  status.value = statusValues.includes(saved.status) ? saved.status : ''
  paymentStatus.value = paymentStatusValues.includes(saved.paymentStatus) ? saved.paymentStatus : ''
  keyword.value = typeof saved.keyword === 'string' ? saved.keyword : ''
  from.value = validDate(saved.from) ? saved.from : ''
  to.value = validDate(saved.to) ? saved.to : ''
  archivedScope.value = ['false', 'true', 'all'].includes(saved.archived) ? saved.archived : 'false'
  paymentMethod.value = ['WECHAT', 'ALIPAY', 'CASH'].includes(saved.paymentMethod) ? saved.paymentMethod : ''
  minAmount.value = typeof saved.minAmount === 'string' ? saved.minAmount : ''
  maxAmount.value = typeof saved.maxAmount === 'string' ? saved.maxAmount : ''
  minDiners.value = typeof saved.minDiners === 'string' ? saved.minDiners : ''
  maxDiners.value = typeof saved.maxDiners === 'string' ? saved.maxDiners : ''
  tagFilter.value = typeof saved.tag === 'string' ? saved.tag : ''
  urgentOnly.value = Boolean(saved.urgent)
  sort.value = allowedSorts.includes(saved.sort) ? saved.sort : 'createdAt,desc'
  const savedSize = Number(saved.size)
  size.value = allowedSizes.includes(savedSize) ? savedSize : 20
  showAdvanced.value = Boolean(
    paymentMethod.value || minAmount.value !== '' || maxAmount.value !== ''
    || minDiners.value !== '' || maxDiners.value !== '' || tagFilter.value || urgentOnly.value
  )
  applyFilters()
}

function deleteCurrentView() {
  if (!activeView.value) return
  if (!window.confirm(`确认删除筛选视图「${activeView.value}」？`)) return
  views.value = views.value.filter((item) => item.name !== activeView.value)
  persistViews()
  activeView.value = ''
  notice.value = '筛选视图已删除'
}

function initFromQuery() {
  const q = route.query
  const hasQuery = ['status', 'paymentStatus', 'keyword', 'from', 'to', 'sort', 'size', 'page', 'archived',
    'paymentMethod', 'minAmount', 'maxAmount', 'minDiners', 'maxDiners', 'tag', 'urgent']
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
  archivedScope.value = ['false', 'true', 'all'].includes(q.archived) ? q.archived : 'false'
  paymentMethod.value = ['WECHAT', 'ALIPAY', 'CASH'].includes(q.paymentMethod) ? q.paymentMethod : ''
  minAmount.value = typeof q.minAmount === 'string' ? q.minAmount : ''
  maxAmount.value = typeof q.maxAmount === 'string' ? q.maxAmount : ''
  minDiners.value = typeof q.minDiners === 'string' ? q.minDiners : ''
  maxDiners.value = typeof q.maxDiners === 'string' ? q.maxDiners : ''
  tagFilter.value = typeof q.tag === 'string' ? q.tag : ''
  urgentOnly.value = q.urgent === 'true'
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
    if (!alertsInitialized) {
      orders.value.forEach((o) => knownOrderIds.add(o.id))
      alertsInitialized = true
    }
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

function openExport(ids = null) {
  if (isRangeInvalid()) {
    error.value = '开始日期不能晚于结束日期'
    return
  }
  exportTargetIds.value = Array.isArray(ids) && ids.length ? [...ids] : null
  exportFields.value = exportColumnOptions.map((col) => col.key)
  exportOpen.value = true
}

function selectAllExportFields() {
  exportFields.value = exportColumnOptions.map((col) => col.key)
}

function clearExportFields() {
  exportFields.value = []
}

async function submitExport() {
  if (!exportFields.value.length) {
    error.value = '请至少选择一个导出字段'
    return
  }
  const ids = exportTargetIds.value
  const fields = [...exportFields.value]
  exportOpen.value = false
  await exportCsv(ids, fields)
}

async function exportCsv(ids = null, fields = null) {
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
    if (Array.isArray(fields) && fields.length) params.fields = fields.join(',')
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
  const s = storeSettings.value
  const sections = receipts.map((order) => {
    const items = (order.items || []).map((item) => `
      <div class="row">
        <span class="dish">${escapeHtml(item.dishName)}（${item.portion === 'LARGE' ? '大份' : '小份'}）</span>
        <span>× ${item.quantity}</span>
        <span>¥ ${escapeHtml(item.totalPrice)}</span>
      </div>`).join('')
    return `
      <section class="receipt">
        <h1>${escapeHtml(s.storeName || '好美餐厅')}</h1>
        ${s.address ? `<div class="meta">${escapeHtml(s.address)}</div>` : ''}
        ${s.phone ? `<div class="meta">电话：${escapeHtml(s.phone)}</div>` : ''}
        <div class="meta">订单号：#${order.id}　桌号：${order.tableNo}　人数：${order.diners}</div>
        <div class="meta">时间：${escapeHtml(formatTime(order.createdAt))}</div>
        ${order.customerName ? `<div class="meta">顾客：${escapeHtml(order.customerName)}</div>` : ''}
        ${order.invoiceTitle ? `<div class="meta">发票：${escapeHtml(order.invoiceTitle)}${order.invoiceTaxNo ? `（${escapeHtml(order.invoiceTaxNo)}）` : ''}</div>` : ''}
        ${s.showItems ? `<div class="items">${items}</div>` : ''}
        <div class="total">合计：¥ ${escapeHtml(order.amount)}</div>
        ${refundedAmount(order) > 0 ? `<div class="meta">已退款：¥ ${refundedAmount(order)}</div>` : ''}
        <div class="meta">支付方式：${payMethodLabel(order.paymentMethod)}　支付状态：${paymentLabel(order.paymentStatus)}</div>
        <div class="meta">订单状态：${statusLabel(order.status)}</div>
        ${order.handledBy ? `<div class="meta">操作人：${escapeHtml(order.handledBy)}</div>` : ''}
        ${order.remark ? `<div class="meta">备注：${escapeHtml(order.remark)}</div>` : ''}
        ${order.cancelReason ? `<div class="meta">取消原因：${escapeHtml(order.cancelReason)}</div>` : ''}
        ${s.footerText ? `<div class="footer">${escapeHtml(s.footerText)}</div>` : ''}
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
      .footer { margin-top: 8px; text-align: center; font-size: 12px; color: #444; }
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
  archivedScope.value = 'false'
  clearAdvancedFilterValues()
  applyFilters()
}

function clearAdvancedFilterValues() {
  paymentMethod.value = ''
  minAmount.value = ''
  maxAmount.value = ''
  minDiners.value = ''
  maxDiners.value = ''
  tagFilter.value = ''
  urgentOnly.value = false
}

function clearAdvancedFilters() {
  clearAdvancedFilterValues()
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

function refundedAmount(order) {
  return Number(order?.refundedAmount || 0)
}

function refundableAmount(order) {
  if (!order) return 0
  const remain = Number(order.amount || 0) - refundedAmount(order)
  return Math.max(0, Math.round(remain * 100) / 100)
}

function canRefund(order) {
  return Boolean(order?.paid) && refundableAmount(order) > 0
}

async function openRefund(order) {
  refundOrder.value = order
  refundOpen.value = true
  refundAmount.value = ''
  refundReason.value = ''
  refundHistory.value = []
  refundHistoryLoading.value = true
  try {
    const { data } = await api.get(`/api/admin/orders/${order.id}/refunds`)
    refundHistory.value = Array.isArray(data) ? data : []
  } catch (e) {
    if (e?.response?.status === 401) {
      router.replace('/admin')
      return
    }
    error.value = e?.response?.data?.message || '加载退款记录失败'
  } finally {
    refundHistoryLoading.value = false
  }
}

function closeRefund() {
  refundOpen.value = false
  refundOrder.value = null
}

function fillFullRefund() {
  if (!refundOrder.value) return
  refundAmount.value = refundableAmount(refundOrder.value).toFixed(2)
}

async function submitRefund() {
  if (!refundOrder.value) return
  const amount = Number(refundAmount.value)
  const limit = refundableAmount(refundOrder.value)
  if (!Number.isFinite(amount) || amount <= 0) {
    error.value = '请输入大于 0 的退款金额'
    return
  }
  if (amount - limit > 0.001) {
    error.value = `退款金额不能超过可退余额 ¥ ${limit.toFixed(2)}`
    return
  }
  const orderId = refundOrder.value.id
  refundSubmitting.value = true
  error.value = ''
  notice.value = ''
  try {
    await api.post(`/api/admin/orders/${orderId}/refunds`, {
      amount,
      reason: refundReason.value || null
    })
    const { data } = await api.get(`/api/admin/orders/${orderId}/refunds`)
    refundHistory.value = Array.isArray(data) ? data : []
    refundAmount.value = ''
    refundReason.value = ''
    notice.value = `订单 #${orderId} 退款 ¥ ${amount.toFixed(2)} 成功`
    await fetchOrders()
    const latest = orders.value.find((o) => o.id === orderId)
    if (latest) refundOrder.value = latest
  } catch (e) {
    if (e?.response?.status === 401) {
      router.replace('/admin')
      return
    }
    error.value = e?.response?.data?.message || '退款失败'
  } finally {
    refundSubmitting.value = false
  }
}

async function batchArchive(archived) {
  const ids = [...selectedIds.value]
  if (!ids.length) return
  const action = archived ? '归档' : '恢复'
  if (!window.confirm(`确认${action} ${ids.length} 笔订单？`)) return

  batchLoading.value = true
  error.value = ''
  notice.value = ''
  try {
    const { data } = await api.post('/api/admin/orders/archive', { ids, archived })
    const updated = Number(data?.updated || 0)
    clearSelection()
    await fetchOrders()
    const skipped = ids.length - updated
    notice.value = `${action}成功 ${updated} 笔${skipped > 0 ? `，${skipped} 笔进行中订单已跳过` : ''}`
  } catch (e) {
    if (e?.response?.status === 401) {
      router.replace('/admin')
      return
    }
    error.value = e?.response?.data?.message || `${action}失败`
  } finally {
    batchLoading.value = false
  }
}

async function archiveFiltered() {
  const archived = archivedScope.value !== 'true'
  const action = archived ? '归档' : '恢复'
  if (!window.confirm(`确认${action}当前筛选结果中的已完成/已取消订单？`)) return

  batchLoading.value = true
  error.value = ''
  notice.value = ''
  try {
    const { data } = await api.post('/api/admin/orders/archive', { ...filterParams(), archived })
    notice.value = `已${action} ${Number(data?.updated || 0)} 笔订单`
    clearSelection()
    await fetchOrders()
  } catch (e) {
    if (e?.response?.status === 401) {
      router.replace('/admin')
      return
    }
    error.value = e?.response?.data?.message || `${action}失败`
  } finally {
    batchLoading.value = false
  }
}

async function unarchiveOrder(order) {
  if (!window.confirm(`确认恢复归档订单 #${order.id}？`)) return
  batchLoading.value = true
  error.value = ''
  notice.value = ''
  try {
    await api.post('/api/admin/orders/archive', { ids: [order.id], archived: false })
    notice.value = `订单 #${order.id} 已恢复`
    await fetchOrders()
  } catch (e) {
    if (e?.response?.status === 401) {
      router.replace('/admin')
      return
    }
    error.value = e?.response?.data?.message || '恢复归档失败'
  } finally {
    batchLoading.value = false
  }
}

function openStoreSettings() {
  settingsForm.value = {
    storeName: storeSettings.value.storeName || '好美餐厅',
    address: storeSettings.value.address || '',
    phone: storeSettings.value.phone || '',
    footerText: storeSettings.value.footerText || '',
    showItems: storeSettings.value.showItems !== false
  }
  settingsOpen.value = true
}

async function fetchStoreSettings() {
  try {
    const { data } = await api.get('/api/admin/settings/store')
    if (data) storeSettings.value = { ...storeSettings.value, ...data }
  } catch (e) {
    if (e?.response?.status === 401) router.replace('/admin')
  }
}

async function saveStoreSettings() {
  if (!settingsForm.value.storeName) {
    error.value = '门店名称不能为空'
    return
  }
  settingsSaving.value = true
  error.value = ''
  notice.value = ''
  try {
    const { data } = await api.put('/api/admin/settings/store', settingsForm.value)
    if (data) storeSettings.value = { ...storeSettings.value, ...data }
    settingsOpen.value = false
    notice.value = '小票设置已保存'
  } catch (e) {
    if (e?.response?.status === 401) {
      router.replace('/admin')
      return
    }
    error.value = e?.response?.data?.message || '保存小票设置失败'
  } finally {
    settingsSaving.value = false
  }
}

function loadAlertPrefs() {
  try {
    const saved = JSON.parse(localStorage.getItem(ALERT_STORAGE_KEY) || '{}')
    soundEnabled.value = Boolean(saved.sound)
    desktopEnabled.value = Boolean(saved.desktop)
  } catch (e) {
    // 本地配置损坏时忽略
  }
}

function saveAlertPrefs() {
  try {
    localStorage.setItem(ALERT_STORAGE_KEY, JSON.stringify({
      sound: soundEnabled.value,
      desktop: desktopEnabled.value
    }))
  } catch (e) {
    // 隐私模式等场景写入失败时忽略
  }
}

function playBeep() {
  try {
    const Ctx = window.AudioContext || window.webkitAudioContext
    if (!Ctx) return
    const ctx = new Ctx()
    const osc = ctx.createOscillator()
    const gain = ctx.createGain()
    osc.type = 'sine'
    osc.frequency.value = 880
    gain.gain.setValueAtTime(0.12, ctx.currentTime)
    gain.gain.exponentialRampToValueAtTime(0.001, ctx.currentTime + 0.5)
    osc.connect(gain)
    gain.connect(ctx.destination)
    osc.start()
    osc.stop(ctx.currentTime + 0.5)
    osc.onended = () => ctx.close()
  } catch (e) {
    // 浏览器限制自动播放时忽略
  }
}

function toggleSound() {
  soundEnabled.value = !soundEnabled.value
  saveAlertPrefs()
  if (soundEnabled.value) playBeep()
}

async function toggleDesktop() {
  if (desktopEnabled.value) {
    desktopEnabled.value = false
    saveAlertPrefs()
    return
  }
  if (!('Notification' in window)) {
    error.value = '当前浏览器不支持桌面通知'
    return
  }
  const permission = Notification.permission === 'granted'
    ? 'granted'
    : await Notification.requestPermission()
  if (permission !== 'granted') {
    error.value = '桌面通知权限未开启，请在浏览器地址栏允许通知'
    return
  }
  desktopEnabled.value = true
  saveAlertPrefs()
}

function notifyNewOrders(fresh) {
  if (soundEnabled.value) playBeep()
  if (desktopEnabled.value && 'Notification' in window && Notification.permission === 'granted') {
    const first = fresh[0]
    new Notification('收到新订单', {
      body: `桌号 ${first.tableNo} · ¥ ${first.amount}`,
      tag: `order-${first.id}`
    })
  }
}

function normalizeTagsInput(value) {
  return [...new Set(String(value || '').split(/[,，]/).map((t) => t.trim()).filter(Boolean))].slice(0, 10)
}

async function saveTags(order, tags, urgent) {
  error.value = ''
  notice.value = ''
  try {
    await api.patch(`/api/admin/orders/${order.id}/tags`, { tags, urgent })
    notice.value = `订单 #${order.id} 标签已更新`
    await fetchOrders()
    await fetchTagOptions()
  } catch (e) {
    if (e?.response?.status === 401) {
      router.replace('/admin')
      return
    }
    error.value = e?.response?.data?.message || '更新标签失败'
  }
}

async function editTags(order) {
  const input = window.prompt('输入标签，用逗号分隔（最多 10 个）', (order.tags || []).join(','))
  if (input === null) return
  await saveTags(order, normalizeTagsInput(input), undefined)
}

async function toggleUrgent(order) {
  await saveTags(order, order.tags || [], !order.urgent)
}

async function toggleAudit(orderId) {
  if (auditOpen.value[orderId]) {
    auditOpen.value = { ...auditOpen.value, [orderId]: false }
    return
  }
  auditOpen.value = { ...auditOpen.value, [orderId]: true }
  if (auditLogs.value[orderId]) return
  auditLoading.value = { ...auditLoading.value, [orderId]: true }
  try {
    const { data } = await api.get(`/api/admin/orders/${orderId}/audit`)
    auditLogs.value = { ...auditLogs.value, [orderId]: Array.isArray(data) ? data : [] }
  } catch (e) {
    if (e?.response?.status === 401) {
      router.replace('/admin')
      return
    }
    error.value = e?.response?.data?.message || '加载操作日志失败'
    auditOpen.value = { ...auditOpen.value, [orderId]: false }
  } finally {
    auditLoading.value = { ...auditLoading.value, [orderId]: false }
  }
}

async function openAuditLogs() {
  auditLogsOpen.value = true
  auditLogPage.value = 0
  await fetchAuditLogs()
}

async function fetchAuditLogs() {
  auditLogLoading.value = true
  try {
    const { data } = await api.get('/api/admin/orders/audit-logs', {
      params: { page: auditLogPage.value, size: 20 }
    })
    auditLogList.value = data?.items || []
    auditLogTotal.value = data?.total || 0
    auditLogPages.value = data?.totalPages || 0
  } catch (e) {
    if (e?.response?.status === 401) {
      router.replace('/admin')
      return
    }
    error.value = e?.response?.data?.message || '加载审计日志失败'
  } finally {
    auditLogLoading.value = false
  }
}

function goAuditPage(next) {
  if (next < 0 || next >= auditLogPages.value) return
  auditLogPage.value = next
  fetchAuditLogs()
}

async function cleanupAuditLogs() {
  if (!auditCleanupDate.value) return
  if (!window.confirm(`确认清理 ${auditCleanupDate.value} 之前的审计日志？`)) return
  try {
    const { data } = await api.delete('/api/admin/orders/audit-logs', {
      params: { before: auditCleanupDate.value }
    })
    notice.value = `已清理 ${Number(data?.deleted || 0)} 条审计日志`
    auditLogPage.value = 0
    await fetchAuditLogs()
  } catch (e) {
    if (e?.response?.status === 401) {
      router.replace('/admin')
      return
    }
    error.value = e?.response?.data?.message || '清理审计日志失败'
  }
}

async function openProfile(name) {
  profileName.value = name
  profileOpen.value = true
  profileLoading.value = true
  profile.value = null
  error.value = ''
  try {
    const { data } = await api.get('/api/admin/orders/customer-profile', { params: { name } })
    profile.value = data
  } catch (e) {
    if (e?.response?.status === 401) {
      router.replace('/admin')
      return
    }
    error.value = e?.response?.data?.message || '加载顾客档案失败'
    profileOpen.value = false
  } finally {
    profileLoading.value = false
  }
}

async function fetchTagOptions() {
  try {
    const { data } = await api.get('/api/admin/orders/tags')
    tagOptions.value = Array.isArray(data) ? data : []
  } catch (e) {
    tagOptions.value = []
  }
}

async function batchTagsRequest(payload) {
  const ids = [...selectedIds.value]
  if (!ids.length) return
  batchLoading.value = true
  error.value = ''
  notice.value = ''
  try {
    const { data } = await api.post('/api/admin/orders/tags/batch', { ids, ...payload })
    notice.value = `已更新 ${Number(data?.updated || 0)} 笔订单`
    clearSelection()
    await fetchOrders()
    await fetchTagOptions()
  } catch (e) {
    if (e?.response?.status === 401) {
      router.replace('/admin')
      return
    }
    error.value = e?.response?.data?.message || '批量更新标签失败'
  } finally {
    batchLoading.value = false
  }
}

async function batchAddTag() {
  const input = window.prompt('输入要追加到所选订单的标签（最多 20 字）')
  if (input === null) return
  const tag = normalizeTagsInput(input)[0]
  if (!tag) {
    error.value = '标签不能为空'
    return
  }
  await batchTagsRequest({ addTag: tag })
}

async function batchSetUrgent(urgent) {
  await batchTagsRequest({ urgent })
}

const activeHourly = computed(() => (report.value?.hourly || []).filter((row) => row.orders > 0))

async function openReport() {
  reportOpen.value = true
  reportLoading.value = true
  report.value = null
  error.value = ''
  try {
    const { data } = await api.get('/api/admin/orders/report', { params: filterParams() })
    report.value = data
  } catch (e) {
    if (e?.response?.status === 401) {
      router.replace('/admin')
      return
    }
    error.value = e?.response?.data?.message || '加载销售报表失败'
    reportOpen.value = false
  } finally {
    reportLoading.value = false
  }
}

async function openReconciliation() {
  reconcileOpen.value = true
  reconcileLoading.value = true
  reconciliation.value = null
  error.value = ''
  try {
    const { data } = await api.get('/api/admin/orders/reconciliation', { params: filterParams() })
    reconciliation.value = data
  } catch (e) {
    if (e?.response?.status === 401) {
      router.replace('/admin')
      return
    }
    error.value = e?.response?.data?.message || '加载对账数据失败'
    reconcileOpen.value = false
  } finally {
    reconcileLoading.value = false
  }
}

function csvCell(value) {
  const text = String(value ?? '')
  return /[",\n]/.test(text) ? `"${text.replace(/"/g, '""')}"` : text
}

function downloadCsv(filename, rows) {
  const content = rows.map((row) => row.map(csvCell).join(',')).join('\n')
  const blob = new Blob(['\uFEFF' + content], { type: 'text/csv;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = filename
  link.click()
  URL.revokeObjectURL(url)
}

function todaySuffix() {
  return new Date().toISOString().slice(0, 10)
}

function exportReport() {
  if (!report.value) return
  const rows = [['类型', '名称', '数量/订单数', '金额(元)']]
  for (const row of report.value.dishRanking) {
    rows.push(['菜品', row.dishName, row.quantity, row.amount])
  }
  for (const row of activeHourly.value) {
    rows.push(['时段', `${String(row.hour).padStart(2, '0')}:00`, row.orders, row.amount])
  }
  downloadCsv(`order-report-${todaySuffix()}.csv`, rows)
}

function exportReconciliation() {
  if (!reconciliation.value) return
  const rows = [['支付方式', '已支付单数', '已收金额(元)', '退款金额(元)', '净收入(元)']]
  for (const row of reconciliation.value.rows) {
    rows.push([
      payMethodLabel(row.paymentMethod),
      row.paidOrders,
      row.paidAmount,
      row.refundedAmount,
      row.netAmount
    ])
  }
  rows.push(['合计', '', reconciliation.value.totalPaid, reconciliation.value.totalRefunded, reconciliation.value.totalNet])
  downloadCsv(`order-reconciliation-${todaySuffix()}.csv`, rows)
}

async function openBusinessReport() {
  businessOpen.value = true
  await fetchBusinessReport()
}

async function fetchBusinessReport() {
  businessLoading.value = true
  business.value = null
  error.value = ''
  try {
    const params = { granularity: businessGranularity.value }
    if (from.value) params.from = from.value
    if (to.value) params.to = to.value
    const { data } = await api.get('/api/admin/reports/business', { params })
    business.value = data
  } catch (e) {
    if (e?.response?.status === 401) {
      router.replace('/admin')
      return
    }
    error.value = e?.response?.data?.message || '加载经营报表失败'
    businessOpen.value = false
  } finally {
    businessLoading.value = false
  }
}

async function exportBusinessReport() {
  const params = { granularity: businessGranularity.value }
  if (from.value) params.from = from.value
  if (to.value) params.to = to.value
  try {
    const { data } = await api.get('/api/admin/reports/business/export', {
      params,
      responseType: 'blob'
    })
    const url = URL.createObjectURL(data)
    const link = document.createElement('a')
    link.href = url
    link.download = `business-report-${businessGranularity.value}-${todaySuffix()}.xlsx`
    link.click()
    URL.revokeObjectURL(url)
  } catch (e) {
    error.value = e?.response?.data?.message || '导出经营报表失败'
  }
}

function openSplit(o) {
  splitOrder.value = o
  const init = {}
  for (const item of o.items || []) init[item.id] = 0
  splitQty.value = init
  splitOpen.value = true
  error.value = ''
}

async function submitSplit() {
  if (!splitOrder.value) return
  const items = Object.entries(splitQty.value)
    .map(([itemId, qty]) => ({ itemId: Number(itemId), quantity: Number(qty) || 0 }))
    .filter((item) => item.quantity > 0)
  if (!items.length) {
    error.value = '请填写要拆出的菜品数量'
    return
  }
  splitSaving.value = true
  error.value = ''
  try {
    const { data } = await api.post(`/api/admin/orders/${splitOrder.value.id}/split`, { items })
    notice.value = `已拆出新订单 #${data.id}（¥ ${data.amount}）`
    splitOpen.value = false
    await fetchOrders()
  } catch (e) {
    error.value = e?.response?.data?.message || '拆单失败'
  } finally {
    splitSaving.value = false
  }
}

async function openReceipt(orderId, prebill = false) {
  receiptTitle.value = prebill ? '预结单' : '订单小票'
  receiptOpen.value = true
  receiptLoading.value = true
  receipt.value = null
  error.value = ''
  try {
    const suffix = prebill ? 'prebill' : 'receipt'
    const { data } = await api.get(`/api/admin/orders/${orderId}/${suffix}`)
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
  (list) => {
    const fresh = []
    for (const order of list || []) {
      if (!knownOrderIds.has(order.id)) {
        knownOrderIds.add(order.id)
        // 只对刚到店的新订单提醒，状态变更不重复提醒
        if (alertsInitialized && (order.status === 'WAIT_PAY' || order.status === 'PENDING')) {
          fresh.push(order)
        }
      }
    }
    if (fresh.length) notifyNewOrders(fresh)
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
  loadAlertPrefs()
  loadViews()
  exportFields.value = exportColumnOptions.map((col) => col.key)
  store.connectRealtime('admin')
  initFromQuery()
  showAdvanced.value = Boolean(
    paymentMethod.value || minAmount.value !== '' || maxAmount.value !== ''
    || minDiners.value !== '' || maxDiners.value !== '' || tagFilter.value || urgentOnly.value
  )
  fetchStoreSettings()
  fetchTagOptions()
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

.small-btn.alert-on {
  border-color: #86efac;
  background: #ecfdf5;
  color: #047857;
}

.advanced-panel {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
  padding: 10px 12px;
  border: 1px solid #e5e7eb;
  border-radius: 8px;
  background: #fff;
}

.range-input {
  width: 100px;
  cursor: text;
}

.urgent-check {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: #4b5563;
}

.urgent-tag {
  display: inline-block;
  margin-left: 6px;
  padding: 1px 6px;
  border-radius: 999px;
  background: #fef2f2;
  color: #b91c1c;
  font-size: 11px;
  font-weight: 600;
}

.tag-list {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  margin-top: 3px;
}

.order-tag {
  padding: 1px 6px;
  border-radius: 999px;
  background: #eef2ff;
  color: #4338ca;
  font-size: 11px;
}

.report-card {
  max-width: 520px;
}

.report-summary {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 16px;
  padding: 8px 10px;
  border-radius: 8px;
  background: #f9fafb;
  font-size: 13px;
  color: #374151;
}

.report-totals {
  margin-top: 10px;
}

.report-section-title {
  margin: 12px 0 6px;
  font-size: 13px;
  font-weight: 600;
  color: #111827;
}

.report-list {
  display: flex;
  flex-direction: column;
  gap: 4px;
  max-height: 240px;
  overflow-y: auto;
}

.report-row {
  display: grid;
  grid-template-columns: 1.6fr 0.8fr 0.9fr;
  gap: 8px;
  padding: 4px 0;
  border-bottom: 1px solid #f1f5f9;
  font-size: 12px;
  color: #374151;
}

.report-row-4 {
  grid-template-columns: 1.1fr 0.9fr 1fr 1.6fr;
}

.report-row-7 {
  grid-template-columns: 1.1fr 0.6fr 0.7fr 0.9fr 0.9fr 0.9fr 0.9fr;
}

.split-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin: 10px 0;
}

.split-row {
  display: flex;
  align-items: center;
  gap: 10px;
}

.split-name {
  flex: 1;
  font-size: 13px;
  color: #0f172a;
}

.split-input {
  width: 84px;
}

.report-head-row {
  color: #6b7280;
  font-weight: 600;
}

.refund-hint {
  margin-top: 2px;
  font-size: 11px;
  color: #b91c1c;
}

.archived-tag {
  margin-left: 6px;
  padding: 2px 6px;
  border-radius: 999px;
  background: #f3f4f6;
  color: #6b7280;
  font-size: 11px;
}

.receipt-store-meta {
  justify-content: center;
}

.receipt-footer {
  margin-top: 10px;
  padding-top: 8px;
  border-top: 1px dashed #d1d5db;
  text-align: center;
  font-size: 12px;
  color: #4b5563;
}

.refund-total {
  color: #b91c1c;
}

.refund-card {
  max-width: 460px;
}

.refund-summary {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 14px;
  margin-bottom: 10px;
  padding: 8px 10px;
  border-radius: 8px;
  background: #f9fafb;
  font-size: 12px;
  color: #374151;
}

.refund-form {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-bottom: 12px;
}

.refund-field {
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: 12px;
  color: #4b5563;
}

.refund-field .filter-input {
  width: 100%;
  cursor: text;
}

.refund-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}

.refund-history-title {
  margin: 8px 0 6px;
  font-size: 13px;
  font-weight: 600;
}

.refund-history {
  display: flex;
  flex-direction: column;
  gap: 6px;
  max-height: 200px;
  overflow-y: auto;
}

.refund-row {
  display: grid;
  grid-template-columns: 1.4fr 0.8fr 0.8fr 1.4fr;
  gap: 8px;
  padding: 4px 0;
  border-bottom: 1px solid #f1f5f9;
  font-size: 12px;
  color: #374151;
}

.refund-amount {
  color: #b91c1c;
  font-weight: 600;
}

.settings-form {
  display: flex;
  flex-direction: column;
  gap: 10px;
  margin-bottom: 12px;
}

.settings-check {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  color: #374151;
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

.view-group {
  display: flex;
  align-items: center;
  gap: 6px;
}

.view-select {
  min-width: 110px;
}

.inline-btn {
  margin-left: 6px;
  padding: 2px 8px;
  font-size: 12px;
}

.audit-panel {
  margin-top: 10px;
  padding: 8px 10px;
  border: 1px solid #e5e7eb;
  border-radius: 8px;
  background: #fff;
}

.audit-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.audit-row {
  display: grid;
  grid-template-columns: 150px 90px 1fr 90px;
  gap: 8px;
  align-items: center;
  font-size: 12px;
  color: #334155;
}

.audit-time {
  color: #64748b;
}

.audit-action {
  font-weight: 600;
  color: #0f172a;
}

.audit-detail {
  word-break: break-all;
}

.export-hint {
  margin-bottom: 10px;
  font-size: 13px;
}

.export-fields {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(130px, 1fr));
  gap: 8px 12px;
  margin-bottom: 12px;
}

.export-check {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: #111827;
}

.profile-summary {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 18px;
  margin-bottom: 8px;
  font-size: 13px;
  color: #334155;
}

.profile-summary b {
  color: #0f172a;
}

.audit-toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 10px;
  font-size: 13px;
}

.audit-row-head {
  font-weight: 600;
  color: #475569;
}

.audit-pager {
  gap: 10px;
  font-size: 12px;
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

<!--
  Copyright (C) 2026 CustomReport Authors
  SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
-->
<template>
  <div class="home">
    <el-row :gutter="16" class="stats">
      <el-col :xs="12" :sm="12" :lg="6">
        <el-card shadow="hover" class="stat-card-wrap">
          <div class="stat-card">
            <div class="ico-chip blue"><el-icon :size="22"><Coin /></el-icon></div>
            <div class="stat-meta">
              <div class="value">{{ stats.datasources }}</div>
              <div class="label">数据源</div>
            </div>
          </div>
        </el-card>
      </el-col>
      <el-col :xs="12" :sm="12" :lg="6">
        <el-card shadow="hover" class="stat-card-wrap">
          <div class="stat-card">
            <div class="ico-chip green"><el-icon :size="22"><Document /></el-icon></div>
            <div class="stat-meta">
              <div class="value">{{ stats.reports }}</div>
              <div class="label">报表</div>
            </div>
          </div>
        </el-card>
      </el-col>
      <el-col :xs="12" :sm="12" :lg="6">
        <el-card shadow="hover" class="stat-card-wrap">
          <div class="stat-card">
            <div class="ico-chip orange"><el-icon :size="22"><Folder /></el-icon></div>
            <div class="stat-meta">
              <div class="value">{{ stats.categories }}</div>
              <div class="label">分类</div>
            </div>
          </div>
        </el-card>
      </el-col>
      <el-col :xs="12" :sm="12" :lg="6">
        <el-card shadow="hover" class="stat-card-wrap">
          <div class="stat-card">
            <div class="ico-chip red"><el-icon :size="22"><Clock /></el-icon></div>
            <div class="stat-meta">
              <div class="value">{{ stats.schedules }}</div>
              <div class="label">调度任务</div>
            </div>
          </div>
        </el-card>
      </el-col>
    </el-row>

    <el-row :gutter="16" class="main-row">
      <el-col :xs="24" :lg="12">
        <el-card>
          <template #header>
            <div class="card-header">
              <span>分类树</span>
              <el-button text type="primary" @click="$router.push('/categories')">管理 →</el-button>
            </div>
          </template>
          <el-tree
            v-if="categoryTree.length"
            :data="categoryTree"
            :props="{ label: 'name', children: 'children' }"
            node-key="id"
            default-expand-all
            empty-text="暂无分类"
          >
            <template #default="{ node, data }">
              <span class="tree-row">
                <el-icon style="margin-right:4px; color:#909399"><Folder /></el-icon>
                <span>{{ node.label }}</span>
                <el-tag v-if="data.totalReportCount" size="small" type="info" effect="plain" style="margin-left:6px">
                  {{ data.totalReportCount }}
                </el-tag>
              </span>
            </template>
          </el-tree>
          <el-empty v-else description="暂无分类" :image-size="60" />
        </el-card>
      </el-col>

      <el-col :xs="24" :lg="12">
        <el-card>
          <template #header>
            <div class="card-header">
              <el-tabs v-model="activeTab" class="home-tabs">
                <el-tab-pane label="收藏" name="favorites" />
                <el-tab-pane label="最近执行" name="recent" />
                <el-tab-pane label="最近报表" name="latest" />
              </el-tabs>
              <el-button text type="primary" @click="$router.push('/reports')">全部 →</el-button>
            </div>
          </template>

          <!-- 收藏列表 -->
          <el-table v-if="activeTab === 'favorites'" :data="favoriteReports" stripe size="small" max-height="320" empty-text="暂无收藏, 点击报表执行页的星标添加">
            <el-table-column prop="id" label="ID" width="60" />
            <el-table-column prop="name" label="名称" min-width="160" show-overflow-tooltip />
            <el-table-column prop="code" label="编码" width="140" show-overflow-tooltip />
            <el-table-column label="操作" width="120" fixed="right">
              <template #default="{ row }">
                <el-button size="small" type="primary" link @click="$router.push(`/reports/execute/${row.id}`)">执行</el-button>
                <el-button size="small" type="danger" link @click="removeFavorite(row.id)">取消收藏</el-button>
              </template>
            </el-table-column>
          </el-table>

          <!-- 最近执行 -->
          <el-table v-else-if="activeTab === 'recent'" :data="recentExecReports" stripe size="small" max-height="320" empty-text="暂无执行记录">
            <el-table-column prop="report_id" label="ID" width="60" />
            <el-table-column prop="report_name" label="名称" min-width="200" show-overflow-tooltip />
            <el-table-column label="操作" width="80" fixed="right">
              <template #default="{ row }">
                <el-button size="small" type="primary" link @click="$router.push(`/reports/execute/${row.report_id}`)">执行</el-button>
              </template>
            </el-table-column>
          </el-table>

          <!-- 最近报表 -->
          <el-table v-else :data="recentReports" stripe size="small" max-height="320">
            <el-table-column prop="id" label="ID" width="60" />
            <el-table-column prop="name" label="名称" min-width="160" show-overflow-tooltip />
            <el-table-column prop="code" label="编码" width="140" show-overflow-tooltip />
            <el-table-column label="类型" width="70">
              <template #default="{ row }">
                <el-tag v-if="row.isComposite" type="warning" size="small">合订</el-tag>
                <el-tag v-else size="small" type="info">普通</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="状态" width="70">
              <template #default="{ row }">
                <el-tag :type="row.status === 1 ? 'success' : 'info'" size="small">
                  {{ row.status === 1 ? '启用' : '禁用' }}
                </el-tag>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-col>
    </el-row>

    <el-card class="welcome">
      <h2>欢迎，{{ auth.user?.realName || auth.user?.username }} 👋</h2>
      <p>当前账号: <el-tag v-for="r in auth.roles" :key="r" style="margin-right:6px">{{ r }}</el-tag></p>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import { Coin, Document, Folder, Clock } from '@element-plus/icons-vue'
import { categoryApi, type CategoryNode } from '@/api/category'
import { reportApi, type Report } from '@/api/report'
import { datasourceApi } from '@/api/datasource'
import { scheduleApi } from '@/api/schedule'
import { favoriteApi, type FavoriteReport, type RecentReport } from '@/api/favorite'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const categoryTree = ref<CategoryNode[]>([])
const recentReports = ref<Report[]>([])
const favoriteReports = ref<FavoriteReport[]>([])
const recentExecReports = ref<RecentReport[]>([])
const activeTab = ref('favorites')
const stats = reactive({ datasources: 0, reports: 0, categories: 0, schedules: 0 })

async function loadAll() {
  try {
    const [ct, ds, rp, sc] = await Promise.all([
      categoryApi.tree(),
      datasourceApi.listAll(),
      reportApi.page({ pageNum: 1, pageSize: 8 }),
      scheduleApi.pageSilent({ pageNum: 1, pageSize: 1 })
    ])
    categoryTree.value = (ct as any).data || []
    stats.datasources = ((ds as any).data || []).length
    stats.reports = (rp as any).data?.total || 0
    recentReports.value = (rp as any).data?.records || []
    stats.schedules = (sc as any).data?.total || 0
    stats.categories = countNodes(categoryTree.value)
  } catch (e) { /* 静默 */ }
  loadFavorites()
  loadRecentExec()
}

async function loadFavorites() {
  try {
    const resp = await favoriteApi.list()
    favoriteReports.value = (resp as any).data || []
  } catch { /* 静默 */ }
}

async function loadRecentExec() {
  try {
    const resp = await favoriteApi.recent()
    recentExecReports.value = (resp as any).data || []
  } catch { /* 静默 */ }
}

async function removeFavorite(reportId: number) {
  try {
    await favoriteApi.remove(reportId)
    ElMessage.success('已取消收藏')
    loadFavorites()
  } catch (e: any) {
    ElMessage.error(e.message || '操作失败')
  }
}

function countNodes(nodes: CategoryNode[]): number {
  let n = 0
  for (const x of nodes) { n += 1 + countNodes(x.children || []) }
  return n
}

onMounted(async () => {
  if (auth.user && !auth.user.realName) {
    try { await auth.fetchMe() } catch { /* ignore */ }
  }
  loadAll()
})
</script>

<style scoped>
.home { padding: 0; min-width: 0; }
.stats { margin-bottom: 16px; }
.stats :deep(.el-col) { margin-bottom: 12px; }
.stat-card-wrap :deep(.el-card__body) { padding: 18px 20px; }
.stat-card { display: flex; align-items: center; gap: 14px; }

/* 渐变图标芯片：四种业务色对应四张卡 */
.ico-chip {
  flex: 0 0 auto;
  display: grid;
  place-items: center;
  width: 52px;
  height: 52px;
  border-radius: 12px;
  color: #fff;
}
.ico-chip.blue { background: linear-gradient(135deg, #409eff, #2f7cd8); box-shadow: 0 6px 14px rgba(64, 158, 255, 0.32); }
.ico-chip.green { background: linear-gradient(135deg, #67c23a, #4d9e28); box-shadow: 0 6px 14px rgba(103, 194, 58, 0.32); }
.ico-chip.orange { background: linear-gradient(135deg, #e6a23c, #cf8312); box-shadow: 0 6px 14px rgba(230, 162, 60, 0.32); }
.ico-chip.red { background: linear-gradient(135deg, #f56c6c, #d94a4a); box-shadow: 0 6px 14px rgba(245, 108, 108, 0.32); }

.stat-meta { min-width: 0; }
.stat-meta .value {
  font-size: 26px;
  font-weight: 700;
  line-height: 1.15;
  font-variant-numeric: tabular-nums;
  letter-spacing: -0.5px;
}
.stat-meta .label { color: var(--el-text-color-secondary); font-size: 12px; margin-top: 5px; }

/* 数字进入视口时的轻量浮现动画（尊重系统减少动效设置） */
.stat-meta .value {
  animation: stat-in 0.45s cubic-bezier(0.22, 0.61, 0.36, 1) both;
}
.stats :deep(.el-col:nth-child(2)) .value { animation-delay: 0.05s; }
.stats :deep(.el-col:nth-child(3)) .value { animation-delay: 0.1s; }
.stats :deep(.el-col:nth-child(4)) .value { animation-delay: 0.15s; }
@keyframes stat-in {
  from { opacity: 0; transform: translateY(8px); }
  to { opacity: 1; transform: translateY(0); }
}
@media (prefers-reduced-motion: reduce) {
  .stat-meta .value { animation: none; }
}

.main-row { margin-bottom: 0; }
.main-row > :deep(.el-col) { margin-bottom: 16px; }
.card-header { display: flex; justify-content: space-between; align-items: center; }
.card-header > :first-child { min-width: 0; }
.home-tabs { margin-bottom: -10px; }
.home-tabs :deep(.el-tabs__header) { margin-bottom: 0; }
.welcome { margin-top: 0; }
.welcome h2 { margin-top: 0; }
.tree-row { display: flex; align-items: center; }
@media (max-width: 760px) {
  .stat-card { gap: 10px; }
  .ico-chip { width: 44px; height: 44px; border-radius: 10px; }
  .stat-meta .value { font-size: 21px; }
  .card-header { gap: 8px; }
  .welcome h2 { font-size: 20px; line-height: 1.45; }
}
</style>

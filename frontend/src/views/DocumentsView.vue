<script setup lang="ts">
// 引入 Vue 的计算属性、生命周期、响应式对象、变量和监听器
import { computed, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
// 引入路由读取工具，用来接住从总览页传来的筛选条件
import { useRoute } from 'vue-router'
// 引入上传、文档、刷新、重试、删除、预览、关闭、加载和搜索图标
import {
  UploadCloud,
  Plus,
  FileText,
  RefreshCw,
  RotateCcw,
  Trash2,
  Eye,
  X,
  Loader2,
  AlertCircle,
  Search,
  FilterX
} from 'lucide-vue-next'
// 引入用户身份和租户仓库
import { useAuthStore } from '@/stores/auth'
// 引入文档列表和轮询管理仓库
import { useDocumentsStore } from '@/stores/documents'
// 引入消息提示气泡仓库
import { useToastStore } from '@/stores/toast'
// 引入统一状态徽章组件
import StatusBadge from '@/components/StatusBadge.vue'
// 引入密级和文档对象类型
import type { AccessLevel, DocumentItem } from '@/types/api'
// 引入文件大小和时间格式化工具
import { formatBytes, formatDateTime } from '@/utils/format'
// 引入分类翻译、企业来源提取和汇总工具
import {
  categoryLabel,
  extractCompanyName,
  summarizeCorpusProvenance
} from '@/utils/corpusMeta'

// 拿到当前页面网址查询参数
const route = useRoute()
// 拿到用户权限和租户列表仓库
const auth = useAuthStore()
// 拿到文档仓库
const docsStore = useDocumentsStore()
// 拿到轻提示仓库
const toast = useToastStore()

// 渐进式披露：上传弹窗默认折叠在“+ 上传文档”按钮后面，保持主页面清爽
const uploadModalOpen = ref(false)
// 拖拽文件经过上传区域时的高亮状态
const isDragging = ref(false)
// 隐藏的文件选择输入框引用
const fileInput = ref<HTMLInputElement | null>(null)
// 用户刚选好等待上传的文件对象
const pendingFile = ref<File | null>(null)
// 上传表单填写的标题、分类、密级和（全球管理员专用）目标企业
const uploadForm = reactive({
  title: '',
  category: 'GENERAL',
  accessLevel: 'ALL_EMPLOYEES' as AccessLevel,
  targetWorkspaceId: ''
})

// 工具栏搜索关键词，支持从 URL ?q= 自动带入
const searchFilter = ref(typeof route.query.q === 'string' ? route.query.q : '')
// 全球管理员租户筛选，支持从 URL ?workspaceId= 自动带入
const workspaceFilter = ref(
  typeof route.query.workspaceId === 'string' ? route.query.workspaceId : ''
)
// 分类下拉筛选，支持从 URL ?category= 自动带入
const categoryFilter = ref(typeof route.query.category === 'string' ? route.query.category : '')
// 文档处理状态下拉筛选
const statusFilter = ref('')
// 访问密级下拉筛选
const accessFilter = ref('')

// 等待用户二次确认删除的那份文档
const confirmDeleteDoc = ref<DocumentItem | null>(null)
// 删除请求进行中标记
const deleting = ref(false)
// 正在重新解析的那份文档 ID
const retryingId = ref<string | null>(null)

// 允许上传的 4 种企业文档格式白名单
const ACCEPTED_EXTENSIONS = ['.pdf', '.docx', '.txt', '.md']

// 根据现有文档汇总分类列表
const provenance = computed(() => summarizeCorpusProvenance(docsStore.documents))

// 把全部企业租户按文档数量排序，供全球管理员下拉选择
const tenantWorkspaces = computed(() =>
  [...auth.workspaces].sort(
    (a, b) => (b.documentCount ?? 0) - (a.documentCount ?? 0) || a.name.localeCompare(b.name)
  )
)

// 判断当前是不是开启了任意一个筛选条件（用来决定是否显示“重置”按钮）
const hasActiveFilters = computed(() =>
  Boolean(
    searchFilter.value.trim() ||
      (auth.isGlobalAdmin && workspaceFilter.value) ||
      categoryFilter.value ||
      statusFilter.value ||
      accessFilter.value
  )
)

// 按关键词、租户、分类、状态和密级联合过滤表格里的文档
const filteredDocuments = computed(() => {
  const q = searchFilter.value.trim().toLowerCase()
  return docsStore.documents.filter((doc) => {
    // 全球管理员选中了特定租户时只保留该租户文档
    if (auth.isGlobalAdmin && workspaceFilter.value && doc.workspaceId !== workspaceFilter.value) {
      return false
    }
    // 分类不匹配就跳过
    if (categoryFilter.value && (doc.category || 'GENERAL') !== categoryFilter.value) return false
    // 索引状态不匹配就跳过
    if (statusFilter.value && doc.status !== statusFilter.value) return false
    // 密级不匹配就跳过
    if (accessFilter.value && doc.accessLevel !== accessFilter.value) return false
    // 没输入搜索词就直接保留
    if (!q) return true
    // 匹配标题、文件名、所属企业名或中英文分类
    const tenantName = doc.workspaceName || extractCompanyName(doc)
    return (
      (doc.title || '').toLowerCase().includes(q) ||
      doc.fileName.toLowerCase().includes(q) ||
      tenantName.toLowerCase().includes(q) ||
      (doc.category || '').toLowerCase().includes(q) ||
      categoryLabel(doc.category).toLowerCase().includes(q)
    )
  })
})

// 计算当前筛选结果一共包含多少条知识切片
const filteredChunkSum = computed(() =>
  filteredDocuments.value.reduce((sum, doc) => sum + (doc.chunkCount || 0), 0)
)

// 全球管理员切换企业租户下拉框时，立刻向后端拉取对应租户文档
watch(workspaceFilter, (nextWs) => {
  if (!auth.isGlobalAdmin) return
  void docsStore.fetchDocuments({ workspaceId: nextWs || undefined }).catch(() => {})
})

// 一键清空所有搜索词和下拉筛选条件
function clearFilters() {
  searchFilter.value = ''
  workspaceFilter.value = ''
  categoryFilter.value = ''
  statusFilter.value = ''
  accessFilter.value = ''
}

// 检查用户选中的文件扩展名是否合法，并自动把文件名填成默认标题
function validateAndSetFile(file: File | null) {
  if (!file) return
  const lower = file.name.toLowerCase()
  const ok = ACCEPTED_EXTENSIONS.some((ext) => lower.endsWith(ext))
  // 格式不对立刻弹出提醒
  if (!ok) {
    toast.error('不支持的文件格式', '仅支持 .pdf、.docx、.txt、.md')
    return
  }
  pendingFile.value = file
  // 如果标题还是空的，就顺手去掉后缀名当默认标题
  if (!uploadForm.title.trim()) {
    uploadForm.title = file.name.replace(/\.[^/.]+$/, '')
  }
}

// 点击文件选择框选完文件后的回调
function handleFileSelect(e: Event) {
  const input = e.target as HTMLInputElement
  validateAndSetFile(input.files?.[0] || null)
}

// 把文件拖进虚线框松手时的回调
function handleDrop(e: DragEvent) {
  isDragging.value = false
  validateAndSetFile(e.dataTransfer?.files?.[0] || null)
}

// 真正把文件上传到后端解析入库，上传完自动关掉弹窗
async function submitUpload() {
  if (!pendingFile.value) {
    toast.warning('请先选择需要上传的文件')
    return
  }
  try {
    const doc = await docsStore.uploadDocument({
      file: pendingFile.value,
      title: uploadForm.title.trim() || undefined,
      category: uploadForm.category.trim() || 'GENERAL',
      accessLevel: uploadForm.accessLevel,
      // 全球管理员指定目标租户时才传 targetWorkspaceId
      ...(auth.isGlobalAdmin && uploadForm.targetWorkspaceId
        ? { targetWorkspaceId: uploadForm.targetWorkspaceId }
        : {})
    })
    // 后端如果发现 SHA-256 指纹完全一样，告诉用户已自动去重
    if (doc.deduplicated) {
      toast.info('已自动去重（文件内容相同）', doc.title)
    } else {
      toast.success('文档已提交解析队列', doc.title)
    }
    // 重置表单并收起上传弹窗
    pendingFile.value = null
    uploadForm.title = ''
    if (fileInput.value) fileInput.value.value = ''
    uploadModalOpen.value = false
  } catch (err) {
    toast.error('上传失败', err instanceof Error ? err.message : undefined)
  }
}

// 重新触发失败或已有文档的解析分块任务
async function handleRetry(doc: DocumentItem) {
  retryingId.value = doc.id
  try {
    await docsStore.retryDocument(doc.id)
    toast.success('已重新提交解析', doc.title)
  } catch (err) {
    toast.error('重试失败', err instanceof Error ? err.message : undefined)
  } finally {
    retryingId.value = null
  }
}

// 确认删除文档和它名下所有向量切片
async function confirmDelete() {
  if (!confirmDeleteDoc.value) return
  deleting.value = true
  try {
    const title = confirmDeleteDoc.value.title
    await docsStore.deleteDocument(confirmDeleteDoc.value.id)
    toast.success('文档已删除', title)
    confirmDeleteDoc.value = null
  } catch (err) {
    toast.error('删除失败', err instanceof Error ? err.message : undefined)
  } finally {
    deleting.value = false
  }
}

// 打开切片预览弹窗查看这份文档被拆成了哪些知识卡片
async function openChunks(doc: DocumentItem) {
  try {
    await docsStore.loadChunks(doc)
  } catch (err) {
    toast.error('读取切片失败', err instanceof Error ? err.message : undefined)
  }
}

// 按当前租户过滤条件刷新文档列表
async function refreshDocs() {
  await docsStore
    .fetchDocuments({
      workspaceId: auth.isGlobalAdmin && workspaceFilter.value ? workspaceFilter.value : undefined
    })
    .catch(() => {})
}

// 页面挂载时加载租户选项和文档清单
onMounted(async () => {
  if (auth.isGlobalAdmin) {
    void auth.fetchWorkspaces()
  }
  await refreshDocs()
})

// 离开页面时停掉后台状态轮询，避免浪费流量
onUnmounted(() => {
  docsStore.stopPolling()
})
</script>

<template>
  <!-- 宽裕清爽的文档库页面：把庞大的上传区藏进按钮弹窗，主视野只聚焦文档列表 -->
  <div class="mx-auto max-w-6xl space-y-5 p-5 sm:p-8">
    <!-- 顶部单行标题与主操作栏 -->
    <div class="flex flex-wrap items-center justify-between gap-3">
      <div>
        <h2 class="text-base font-semibold text-slate-900 dark:text-white">企业文档库</h2>
        <p class="mt-0.5 font-mono text-xs text-slate-500 dark:text-slate-400">
          匹配 <strong class="text-slate-800 dark:text-slate-100">{{ filteredDocuments.length }}</strong> / {{ docsStore.documents.length }} 份文档 ·
          <strong class="text-indigo-600 dark:text-indigo-400">{{ filteredChunkSum.toLocaleString() }}</strong> 条知识切片
        </p>
      </div>

      <div class="flex items-center gap-2">
        <!-- 有文档在后台解析时，安静显示一个转圈状态胶囊 -->
        <span
          v-if="docsStore.hasProcessingDocuments"
          class="inline-flex items-center gap-1.5 rounded-full bg-amber-50 px-2.5 py-1 text-xs font-medium text-amber-700 dark:bg-amber-500/15 dark:text-amber-300"
        >
          <Loader2 class="h-3 w-3 animate-spin" />
          索引更新中
        </span>
        <!-- 刷新列表按钮 -->
        <button
          type="button"
          class="btn-secondary !py-1.5 text-xs"
          :disabled="docsStore.loading"
          @click="refreshDocs"
        >
          <RefreshCw class="h-3.5 w-3.5" :class="{ 'animate-spin': docsStore.loading }" />
          刷新
        </button>
        <!-- 主操作按钮：点击打开安静的上传文档弹窗 -->
        <button
          type="button"
          class="btn-primary !py-1.5 text-xs"
          data-testid="open-upload-modal"
          @click="uploadModalOpen = true"
        >
          <Plus class="h-4 w-4" />
          上传文档
        </button>
      </div>
    </div>

    <!-- 单行清爽筛选工具栏 + 文档数据表（去掉满屏分类胶囊，一次专注扫描） -->
    <div class="card overflow-hidden">
      <!-- 单行搜索与紧凑下拉筛选栏 -->
      <div
        class="flex flex-wrap items-center gap-2.5 border-b border-slate-200/70 px-5 py-3.5 dark:border-slate-800/80"
      >
        <!-- 关键词搜索框 -->
        <div class="relative min-w-[200px] flex-1 sm:max-w-xs">
          <Search class="pointer-events-none absolute left-3 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-slate-400" />
          <input
            v-model="searchFilter"
            type="text"
            class="input-field !py-1.5 pl-8 text-xs"
            :placeholder="auth.isGlobalAdmin ? '搜索标题、企业租户、文件名…' : '搜索标题、分类、文件名…'"
          />
        </div>

        <!-- 全球管理员专属：所属企业租户下拉筛选 -->
        <select
          v-if="auth.isGlobalAdmin"
          v-model="workspaceFilter"
          class="input-field !w-48 !py-1.5 text-xs"
          data-testid="documents-workspace-filter"
        >
          <option value="">全部企业租户 ({{ tenantWorkspaces.length }})</option>
          <option v-for="ws in tenantWorkspaces" :key="ws.id" :value="ws.id">
            {{ ws.name }} ({{ ws.documentCount ?? 0 }})
          </option>
        </select>

        <!-- 业务分类下拉筛选 -->
        <select v-model="categoryFilter" class="input-field !w-40 !py-1.5 text-xs">
          <option value="">全部分类</option>
          <option v-for="cat in provenance.byCategory" :key="cat.category" :value="cat.category">
            {{ cat.label }} ({{ cat.documentCount }})
          </option>
        </select>

        <!-- 密级下拉筛选 -->
        <select v-model="accessFilter" class="input-field !w-36 !py-1.5 text-xs">
          <option value="">全部密级</option>
          <option value="ALL_EMPLOYEES">全员可见</option>
          <option value="FINANCE">仅财务 / 管理员</option>
          <option value="ADMIN_ONLY">仅管理员</option>
        </select>

        <!-- 索引状态下拉筛选 -->
        <select v-model="statusFilter" class="input-field !w-28 !py-1.5 text-xs">
          <option value="">全部状态</option>
          <option value="READY">已就绪</option>
          <option value="PENDING">排队中</option>
          <option value="PARSING">解析中</option>
          <option value="CHUNKING">分块中</option>
          <option value="EMBEDDING">向量化</option>
          <option value="FAILED">失败</option>
        </select>

        <!-- 激活了任意筛选条件时才出现重置小按钮 -->
        <button
          v-if="hasActiveFilters"
          type="button"
          class="btn-ghost !px-2 !py-1.5 text-xs"
          @click="clearFilters"
        >
          <FilterX class="h-3.5 w-3.5" />
          重置
        </button>
      </div>

      <!-- 宽松易扫视的企业文档表格 -->
      <div class="overflow-x-auto">
        <table class="w-full text-left text-xs">
          <thead
            class="border-b border-slate-200/70 bg-[#fafbfc] text-[11px] font-medium text-slate-500 dark:border-slate-800 dark:bg-[#151a26]"
          >
            <tr>
              <th class="px-5 py-3">{{ auth.isGlobalAdmin ? '文档与所属企业' : '文档名称' }}</th>
              <th class="px-4 py-3">密级与分类</th>
              <th class="px-4 py-3">状态</th>
              <th class="px-4 py-3">切片 / 大小</th>
              <th class="px-4 py-3">上传时间</th>
              <th class="px-5 py-3 text-right">操作</th>
            </tr>
          </thead>
          <tbody class="divide-y divide-slate-100 dark:divide-slate-800/70">
            <!-- 无匹配文档时的留白提示 -->
            <tr v-if="filteredDocuments.length === 0">
              <td colspan="6" class="px-5 py-14 text-center text-slate-400">
                暂无符合条件的文档
              </td>
            </tr>
            <!-- 逐行渲染文档记录 -->
            <tr
              v-for="doc in filteredDocuments"
              :key="doc.id"
              class="transition-colors hover:bg-slate-50/70 dark:hover:bg-slate-800/25"
            >
              <!-- 文档标题、租户标签与原始文件名 -->
              <td class="px-5 py-4">
                <div class="flex items-start gap-2.5">
                  <FileText class="mt-0.5 h-4 w-4 shrink-0 text-slate-400" />
                  <div class="min-w-0">
                    <div class="flex flex-wrap items-center gap-1.5">
                      <span
                        v-if="auth.isGlobalAdmin"
                        class="rounded-md bg-slate-100 px-1.5 py-0.5 text-[10px] font-medium text-slate-600 dark:bg-slate-800 dark:text-slate-300"
                      >
                        {{ doc.workspaceName || extractCompanyName(doc) }}
                      </span>
                      <p class="font-medium text-slate-900 dark:text-slate-100">{{ doc.title }}</p>
                    </div>
                    <p class="mt-0.5 font-mono text-[11px] text-slate-400">{{ doc.fileName }}</p>
                    <p
                      v-if="doc.errorMessage"
                      class="mt-1 flex items-center gap-1 text-[11px] text-rose-600 dark:text-rose-400"
                    >
                      <AlertCircle class="h-3 w-3 shrink-0" />
                      {{ doc.errorMessage }}
                    </p>
                  </div>
                </div>
              </td>
              <!-- 密级与中文分类 -->
              <td class="px-4 py-4">
                <div class="flex flex-col items-start gap-1">
                  <StatusBadge kind="access" :value="doc.accessLevel" />
                  <span v-if="doc.category" class="text-[11px] text-slate-400">
                    {{ categoryLabel(doc.category) }}
                  </span>
                </div>
              </td>
              <!-- 异步解析状态 -->
              <td class="px-4 py-4">
                <StatusBadge kind="document" :value="doc.status" />
              </td>
              <!-- 切片数与文件体积 -->
              <td class="px-4 py-4 font-mono text-slate-600 dark:text-slate-300">
                <div>{{ doc.chunkCount.toLocaleString() }} 条</div>
                <div class="text-[11px] text-slate-400">{{ formatBytes(doc.fileSizeBytes) }}</div>
              </td>
              <!-- 上传时间 -->
              <td class="px-4 py-4 font-mono text-[11px] text-slate-400">
                {{ formatDateTime(doc.createdAt) }}
              </td>
              <!-- 切片查看、重试、删除动作 -->
              <td class="px-5 py-4 text-right">
                <div class="inline-flex items-center gap-1">
                  <button
                    type="button"
                    class="btn-ghost !px-2 !py-1 text-xs"
                    title="查看切片"
                    :disabled="doc.status !== 'READY'"
                    @click="openChunks(doc)"
                  >
                    <Eye class="h-3.5 w-3.5" />
                    切片
                  </button>
                  <button
                    v-if="doc.status === 'FAILED' || doc.status === 'READY'"
                    type="button"
                    class="btn-ghost !px-2 !py-1 text-xs"
                    title="重新解析"
                    :disabled="retryingId === doc.id"
                    @click="handleRetry(doc)"
                  >
                    <RotateCcw class="h-3.5 w-3.5" :class="{ 'animate-spin': retryingId === doc.id }" />
                    重试
                  </button>
                  <button
                    type="button"
                    class="btn-ghost !px-2 !py-1 text-xs text-slate-400 hover:bg-rose-50 hover:text-rose-600 dark:hover:bg-rose-950/40 dark:hover:text-rose-400"
                    title="删除文档"
                    @click="confirmDeleteDoc = doc"
                  >
                    <Trash2 class="h-3.5 w-3.5" />
                  </button>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>

    <!-- 渐进式披露：点击“+ 上传文档”后才弹出的安静上传弹窗（100% 功能完整） -->
    <div
      v-if="uploadModalOpen"
      class="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/45 p-4 backdrop-blur-xs"
      data-testid="upload-modal"
      @click.self="uploadModalOpen = false"
    >
      <div class="card w-full max-w-xl p-6">
        <!-- 弹窗标题与关闭叉号 -->
        <div class="flex items-center justify-between">
          <div>
            <h3 class="text-sm font-semibold text-slate-900 dark:text-white">上传企业文档</h3>
            <p class="mt-0.5 text-xs text-slate-500">支持 PDF / DOCX / Markdown / TXT，内置 SHA-256 去重。</p>
          </div>
          <button type="button" class="btn-ghost !p-1" @click="uploadModalOpen = false">
            <X class="h-4 w-4" />
          </button>
        </div>

        <!-- 拖拽上传区 -->
        <div
          class="mt-4 flex cursor-pointer flex-col items-center justify-center rounded-2xl border-2 border-dashed px-4 py-7 text-center transition-colors"
          :class="
            isDragging
              ? 'border-indigo-500 bg-indigo-50/60 dark:bg-indigo-500/10'
              : 'border-slate-200 bg-[#fafbfc] hover:border-indigo-300 dark:border-slate-700 dark:bg-[#0d1017]'
          "
          @dragover.prevent="isDragging = true"
          @dragleave.prevent="isDragging = false"
          @drop.prevent="handleDrop"
          @click="fileInput?.click()"
        >
          <input
            ref="fileInput"
            type="file"
            accept=".pdf,.docx,.txt,.md"
            class="hidden"
            @change="handleFileSelect"
          />
          <UploadCloud class="h-7 w-7 text-indigo-500" />
          <p v-if="pendingFile" class="mt-2 text-sm font-semibold text-slate-900 dark:text-white">
            {{ pendingFile.name }}
          </p>
          <p v-else class="mt-2 text-sm font-medium text-slate-700 dark:text-slate-200">
            拖拽文件到这里，或点击选择文件
          </p>
          <p class="mt-1 text-xs text-slate-400">
            {{ pendingFile ? formatBytes(pendingFile.size) : '支持 .pdf、.docx、.md、.txt' }}
          </p>
        </div>

        <!-- 文档属性配置表单 -->
        <form class="mt-4 space-y-3.5" @submit.prevent="submitUpload">
          <div class="grid gap-3 sm:grid-cols-2">
            <div :class="auth.isGlobalAdmin ? '' : 'sm:col-span-2'">
              <label class="mb-1 block text-xs font-medium text-slate-600 dark:text-slate-300">
                文档标题（可选）
              </label>
              <input
                v-model="uploadForm.title"
                type="text"
                class="input-field"
                placeholder="默认使用文件名"
              />
            </div>

            <!-- 全球管理员可指定上传到哪家企业工作区 -->
            <div v-if="auth.isGlobalAdmin">
              <label class="mb-1 block text-xs font-medium text-slate-600 dark:text-slate-300">
                目标企业工作区
              </label>
              <select
                v-model="uploadForm.targetWorkspaceId"
                class="input-field"
                data-testid="upload-target-workspace"
              >
                <option value="">默认当前工作区</option>
                <option v-for="ws in tenantWorkspaces" :key="ws.id" :value="ws.id">
                  {{ ws.name }}
                </option>
              </select>
            </div>

            <!-- 业务分类下拉框 -->
            <div>
              <label class="mb-1 block text-xs font-medium text-slate-600 dark:text-slate-300">
                业务分类
              </label>
              <select v-model="uploadForm.category" class="input-field">
                <option value="GENERAL">综合制度 (GENERAL)</option>
                <option value="HR">人力资源 (HR)</option>
                <option value="TRAVEL">差旅报销 (TRAVEL)</option>
                <option value="FINANCE">财务规范 (FINANCE)</option>
                <option value="SUPPORT">产品售后 (SUPPORT)</option>
                <option value="LEGAL">合同法务 (LEGAL)</option>
                <option value="SECURITY">信息安全 (SECURITY)</option>
                <option value="ENGINEERING">工程规范 (ENGINEERING)</option>
                <option value="CULTURE">企业文化 (CULTURE)</option>
              </select>
            </div>

            <!-- 访问密级下拉框 -->
            <div>
              <label class="mb-1 block text-xs font-medium text-slate-600 dark:text-slate-300">
                访问密级
              </label>
              <select v-model="uploadForm.accessLevel" class="input-field">
                <option value="ALL_EMPLOYEES">全员可见 (ALL_EMPLOYEES)</option>
                <option value="FINANCE">仅财务与管理员 (FINANCE)</option>
                <option value="ADMIN_ONLY">仅管理员 (ADMIN_ONLY)</option>
              </select>
            </div>
          </div>

          <!-- 弹窗底部取消与确认上传按钮 -->
          <div class="flex items-center justify-end gap-2 pt-2">
            <button type="button" class="btn-secondary text-xs" @click="uploadModalOpen = false">
              取消
            </button>
            <button
              type="submit"
              class="btn-primary text-xs"
              :disabled="!pendingFile || docsStore.uploading"
            >
              <Loader2 v-if="docsStore.uploading" class="h-3.5 w-3.5 animate-spin" />
              <UploadCloud v-else class="h-3.5 w-3.5" />
              开始上传并索引
            </button>
          </div>
        </form>
      </div>
    </div>

    <!-- 文档切片预览弹窗 -->
    <div
      v-if="docsStore.selectedDocument"
      class="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/45 p-4 backdrop-blur-xs"
      @click.self="docsStore.closeChunksModal()"
    >
      <div class="card flex max-h-[82vh] w-full max-w-3xl flex-col overflow-hidden">
        <div
          class="flex items-center justify-between border-b border-slate-200/80 px-5 py-4 dark:border-slate-800"
        >
          <div class="min-w-0">
            <h3 class="truncate text-sm font-semibold text-slate-900 dark:text-white">
              {{ docsStore.selectedDocument.title }}
            </h3>
            <p class="font-mono text-[11px] text-slate-400">
              {{ docsStore.selectedDocument.workspaceName || extractCompanyName(docsStore.selectedDocument) }} · 共 {{ docsStore.chunks.length.toLocaleString() }} 条切片
            </p>
          </div>
          <button type="button" class="btn-ghost !p-1" @click="docsStore.closeChunksModal()">
            <X class="h-4 w-4" />
          </button>
        </div>

        <div class="flex-1 space-y-3 overflow-y-auto p-5">
          <div v-if="docsStore.chunksLoading" class="flex items-center justify-center py-12 text-xs text-slate-400">
            <Loader2 class="mr-2 h-4 w-4 animate-spin" />
            正在加载切片…
          </div>
          <div
            v-for="c in docsStore.chunks"
            :key="c.id"
            class="rounded-2xl border border-slate-200/75 bg-[#fafbfc] p-4 dark:border-slate-800 dark:bg-[#0d1017]"
          >
            <div class="mb-2 flex flex-wrap items-center justify-between gap-2 text-[11px]">
              <div class="flex items-center gap-2">
                <span class="rounded-md bg-indigo-50 px-1.5 py-0.5 font-mono font-semibold text-indigo-700 dark:bg-indigo-500/20 dark:text-indigo-300">
                  #{{ c.chunkIndex }}
                </span>
                <span v-if="c.pageNumber != null" class="font-mono text-slate-400">P{{ c.pageNumber }}</span>
                <span v-if="c.sectionTitle" class="font-medium text-slate-700 dark:text-slate-200">
                  {{ c.sectionTitle }}
                </span>
              </div>
              <span v-if="c.tokenEstimate" class="font-mono text-slate-400">~{{ c.tokenEstimate }} tok</span>
            </div>
            <p class="whitespace-pre-wrap text-xs leading-6 text-slate-700 dark:text-slate-300">
              {{ c.content }}
            </p>
          </div>
        </div>
      </div>
    </div>

    <!-- 删除二次确认对话框 -->
    <div
      v-if="confirmDeleteDoc"
      class="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/45 p-4 backdrop-blur-xs"
      @click.self="confirmDeleteDoc = null"
    >
      <div class="card w-full max-w-sm p-5">
        <h3 class="text-sm font-semibold text-slate-900 dark:text-white">确认删除文档？</h3>
        <p class="mt-2 text-xs leading-relaxed text-slate-500 dark:text-slate-400">
          删除 <strong class="text-slate-900 dark:text-slate-100">{{ confirmDeleteDoc.title }}</strong> 会一并移除它名下所有已索引切片，操作无法撤销。
        </p>
        <div class="mt-5 flex justify-end gap-2">
          <button type="button" class="btn-secondary text-xs" @click="confirmDeleteDoc = null">
            取消
          </button>
          <button
            type="button"
            class="btn-danger text-xs"
            :disabled="deleting"
            @click="confirmDelete"
          >
            <Loader2 v-if="deleting" class="h-3.5 w-3.5 animate-spin" />
            确认删除
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

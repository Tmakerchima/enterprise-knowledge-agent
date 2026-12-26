<script setup lang="ts">
import { computed, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import {
  UploadCloud,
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
import { useAuthStore } from '@/stores/auth'
import { useDocumentsStore } from '@/stores/documents'
import { useToastStore } from '@/stores/toast'
import StatusBadge from '@/components/StatusBadge.vue'
import type { AccessLevel, DocumentItem } from '@/types/api'
import { formatBytes, formatDateTime } from '@/utils/format'
import {
  categoryLabel,
  extractCompanyName,
  summarizeCorpusProvenance
} from '@/utils/corpusMeta'

const route = useRoute()
const auth = useAuthStore()
const docsStore = useDocumentsStore()
const toast = useToastStore()

const isDragging = ref(false)
const fileInput = ref<HTMLInputElement | null>(null)
const pendingFile = ref<File | null>(null)
const uploadForm = reactive({
  title: '',
  category: 'GENERAL',
  accessLevel: 'ALL_EMPLOYEES' as AccessLevel,
  targetWorkspaceId: ''
})

const searchFilter = ref(typeof route.query.q === 'string' ? route.query.q : '')
const workspaceFilter = ref(
  typeof route.query.workspaceId === 'string' ? route.query.workspaceId : ''
)
const categoryFilter = ref(typeof route.query.category === 'string' ? route.query.category : '')
const statusFilter = ref('')
const accessFilter = ref('')

const confirmDeleteDoc = ref<DocumentItem | null>(null)
const deleting = ref(false)
const retryingId = ref<string | null>(null)

const ACCEPTED_EXTENSIONS = ['.pdf', '.docx', '.txt', '.md']

const provenance = computed(() => summarizeCorpusProvenance(docsStore.documents))

const tenantWorkspaces = computed(() =>
  [...auth.workspaces].sort(
    (a, b) => (b.documentCount ?? 0) - (a.documentCount ?? 0) || a.name.localeCompare(b.name)
  )
)

const hasActiveFilters = computed(() =>
  Boolean(
    searchFilter.value.trim() ||
      (auth.isGlobalAdmin && workspaceFilter.value) ||
      categoryFilter.value ||
      statusFilter.value ||
      accessFilter.value
  )
)

const filteredDocuments = computed(() => {
  const q = searchFilter.value.trim().toLowerCase()
  return docsStore.documents.filter((doc) => {
    if (auth.isGlobalAdmin && workspaceFilter.value && doc.workspaceId !== workspaceFilter.value) {
      return false
    }
    if (categoryFilter.value && (doc.category || 'GENERAL') !== categoryFilter.value) return false
    if (statusFilter.value && doc.status !== statusFilter.value) return false
    if (accessFilter.value && doc.accessLevel !== accessFilter.value) return false
    if (!q) return true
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

const filteredChunkSum = computed(() =>
  filteredDocuments.value.reduce((sum, doc) => sum + (doc.chunkCount || 0), 0)
)

watch(workspaceFilter, (nextWs) => {
  if (!auth.isGlobalAdmin) return
  void docsStore.fetchDocuments({ workspaceId: nextWs || undefined }).catch(() => {})
})

function clearFilters() {
  searchFilter.value = ''
  workspaceFilter.value = ''
  categoryFilter.value = ''
  statusFilter.value = ''
  accessFilter.value = ''
}

function validateAndSetFile(file: File | null) {
  if (!file) return
  const lower = file.name.toLowerCase()
  const ok = ACCEPTED_EXTENSIONS.some((ext) => lower.endsWith(ext))
  if (!ok) {
    toast.error('不支持的文件格式', '仅支持上传 .pdf、.docx、.txt、.md 文档')
    return
  }
  pendingFile.value = file
  if (!uploadForm.title.trim()) {
    uploadForm.title = file.name.replace(/\.[^/.]+$/, '')
  }
}

function handleFileSelect(e: Event) {
  const input = e.target as HTMLInputElement
  validateAndSetFile(input.files?.[0] || null)
}

function handleDrop(e: DragEvent) {
  isDragging.value = false
  validateAndSetFile(e.dataTransfer?.files?.[0] || null)
}

async function submitUpload() {
  if (!pendingFile.value) {
    toast.warning('请先选择或拖拽需要上传的文件')
    return
  }
  try {
    const doc = await docsStore.uploadDocument({
      file: pendingFile.value,
      title: uploadForm.title.trim() || undefined,
      category: uploadForm.category.trim() || 'GENERAL',
      accessLevel: uploadForm.accessLevel,
      ...(auth.isGlobalAdmin && uploadForm.targetWorkspaceId
        ? { targetWorkspaceId: uploadForm.targetWorkspaceId }
        : {})
    })
    if (doc.deduplicated) {
      toast.info('检测到重复内容（SHA-256 去重）', `已复用现有文档：${doc.title}`)
    } else {
      toast.success('文档已提交解析队列', `正在异步解析与向量化：${doc.title}`)
    }
    pendingFile.value = null
    uploadForm.title = ''
    if (fileInput.value) fileInput.value.value = ''
  } catch (err) {
    toast.error('上传失败', err instanceof Error ? err.message : undefined)
  }
}

async function handleRetry(doc: DocumentItem) {
  retryingId.value = doc.id
  try {
    await docsStore.retryDocument(doc.id)
    toast.success('已重新提交解析任务', doc.title)
  } catch (err) {
    toast.error('重试失败', err instanceof Error ? err.message : undefined)
  } finally {
    retryingId.value = null
  }
}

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

async function openChunks(doc: DocumentItem) {
  try {
    await docsStore.loadChunks(doc)
  } catch (err) {
    toast.error('读取切片失败', err instanceof Error ? err.message : undefined)
  }
}

async function refreshDocs() {
  await docsStore
    .fetchDocuments({
      workspaceId: auth.isGlobalAdmin && workspaceFilter.value ? workspaceFilter.value : undefined
    })
    .catch(() => {})
}

onMounted(async () => {
  if (auth.isGlobalAdmin) {
    void auth.fetchWorkspaces()
  }
  await refreshDocs()
})

onUnmounted(() => {
  docsStore.stopPolling()
})
</script>

<template>
  <div class="mx-auto max-w-7xl space-y-6 p-4 sm:p-6">
    <!-- Upload Zone Card -->
    <div class="card p-5">
      <div class="mb-4 flex flex-wrap items-center justify-between gap-2">
        <div>
          <h2 class="text-sm font-semibold text-slate-900 dark:text-white">上传企业知识文档</h2>
          <p class="text-xs text-slate-500 dark:text-slate-400">
            支持 .pdf / .docx / .txt / .md，内置 SHA-256 去重与幂等键保护，上传后自动异步分块向量化。
          </p>
        </div>
        <span
          v-if="docsStore.hasProcessingDocuments"
          class="inline-flex items-center gap-1.5 rounded-full bg-amber-50 px-2.5 py-1 text-xs font-medium text-amber-700 dark:bg-amber-500/15 dark:text-amber-300"
        >
          <Loader2 class="h-3 w-3 animate-spin" />
          实时轮询索引状态中...
        </span>
      </div>

      <div class="grid gap-4 lg:grid-cols-12">
        <!-- Dropzone -->
        <div
          class="flex cursor-pointer flex-col items-center justify-center rounded-xl border-2 border-dashed px-4 py-7 text-center transition-colors lg:col-span-5"
          :class="
            isDragging
              ? 'border-indigo-500 bg-indigo-50/70 dark:bg-indigo-500/10'
              : 'border-slate-300 bg-slate-50/70 hover:border-indigo-400 dark:border-slate-700 dark:bg-[#0d1017]'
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
          <UploadCloud class="h-8 w-8 text-indigo-500" />
          <p v-if="pendingFile" class="mt-2 text-sm font-semibold text-slate-900 dark:text-white">
            {{ pendingFile.name }}
          </p>
          <p v-else class="mt-2 text-sm font-medium text-slate-700 dark:text-slate-200">
            拖拽文件至此，或点击选择文件
          </p>
          <p class="mt-1 text-xs text-slate-500">
            {{ pendingFile ? formatBytes(pendingFile.size) : '支持 PDF、DOCX、Markdown、TXT' }}
          </p>
        </div>

        <!-- Metadata fields -->
        <form class="flex flex-col justify-between gap-3 lg:col-span-7" @submit.prevent="submitUpload">
          <div class="grid gap-3 sm:grid-cols-2">
            <div :class="auth.isGlobalAdmin ? '' : 'sm:col-span-2'">
              <label class="mb-1 block text-xs font-medium text-slate-700 dark:text-slate-300">
                文档标题（可选）
              </label>
              <input
                v-model="uploadForm.title"
                type="text"
                class="input-field"
                placeholder="默认使用文件名作为文档标题"
              />
            </div>

            <!-- GLOBAL_ADMIN target tenant workspace selector -->
            <div v-if="auth.isGlobalAdmin">
              <label class="mb-1 block text-xs font-medium text-slate-700 dark:text-slate-300">
                目标企业工作区 (Target Tenant)
              </label>
              <select
                v-model="uploadForm.targetWorkspaceId"
                class="input-field"
                data-testid="upload-target-workspace"
              >
                <option value="">默认当前平台工作区</option>
                <option v-for="ws in tenantWorkspaces" :key="ws.id" :value="ws.id">
                  {{ ws.name }}
                </option>
              </select>
            </div>

            <div>
              <label class="mb-1 block text-xs font-medium text-slate-700 dark:text-slate-300">
                业务分类 (Category)
              </label>
              <select v-model="uploadForm.category" class="input-field">
                <option value="GENERAL">GENERAL (综合制度)</option>
                <option value="HR">HR (人力资源 / 员工手册)</option>
                <option value="TRAVEL">TRAVEL (差旅报销)</option>
                <option value="FINANCE">FINANCE (财务与采购)</option>
                <option value="SUPPORT">SUPPORT (产品售后 / SLA)</option>
                <option value="LEGAL">LEGAL (合同与法务)</option>
                <option value="SECURITY">SECURITY (信息安全)</option>
                <option value="ENGINEERING">ENGINEERING (工程规范)</option>
                <option value="CULTURE">CULTURE (企业文化)</option>
              </select>
            </div>

            <div>
              <label class="mb-1 block text-xs font-medium text-slate-700 dark:text-slate-300">
                访问密级 (RBAC Access Level)
              </label>
              <select v-model="uploadForm.accessLevel" class="input-field">
                <option value="ALL_EMPLOYEES">ALL_EMPLOYEES · 全员可见</option>
                <option value="FINANCE">FINANCE · 仅财务部门与管理员</option>
                <option value="ADMIN_ONLY">ADMIN_ONLY · 仅工作区管理员</option>
              </select>
            </div>
          </div>

          <div class="flex items-center justify-end gap-2 pt-1">
            <button
              v-if="pendingFile"
              type="button"
              class="btn-ghost text-xs"
              @click="pendingFile = null"
            >
              清除文件
            </button>
            <button
              type="submit"
              class="btn-primary"
              :disabled="!pendingFile || docsStore.uploading"
            >
              <Loader2 v-if="docsStore.uploading" class="h-4 w-4 animate-spin" />
              <UploadCloud v-else class="h-4 w-4" />
              上传并索引文档
            </button>
          </div>
        </form>
      </div>
    </div>

    <!-- Document Table Card -->
    <div class="card overflow-hidden">
      <div
        class="space-y-3 border-b border-slate-200/80 px-5 py-3.5 dark:border-slate-800/80"
      >
        <div class="flex flex-wrap items-center justify-between gap-2.5">
          <div class="flex flex-wrap items-center gap-2">
            <div class="relative">
              <Search class="pointer-events-none absolute left-2.5 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-slate-400" />
              <input
                v-model="searchFilter"
                type="text"
                class="input-field !w-56 !py-1.5 pl-8 text-xs"
                :placeholder="auth.isGlobalAdmin ? '搜索标题、所属租户、文件名...' : '搜索文档标题、分类、文件名...'"
              />
            </div>

            <!-- GLOBAL_ADMIN ONLY: Tenant Workspace Dropdown -->
            <select
              v-if="auth.isGlobalAdmin"
              v-model="workspaceFilter"
              class="input-field !w-52 !py-1.5 text-xs"
              data-testid="documents-workspace-filter"
            >
              <option value="">全部企业租户 ({{ tenantWorkspaces.length }})</option>
              <option v-for="ws in tenantWorkspaces" :key="ws.id" :value="ws.id">
                {{ ws.name }} ({{ ws.documentCount ?? 0 }})
              </option>
            </select>

            <select v-model="categoryFilter" class="input-field !w-44 !py-1.5 text-xs">
              <option value="">全部分类 ({{ provenance.uniqueCategories }})</option>
              <option v-for="cat in provenance.byCategory" :key="cat.category" :value="cat.category">
                {{ cat.label }} ({{ cat.documentCount }})
              </option>
            </select>

            <select v-model="accessFilter" class="input-field !w-36 !py-1.5 text-xs">
              <option value="">全部密级</option>
              <option value="ALL_EMPLOYEES">全员可见</option>
              <option value="FINANCE">仅财务 / 管理员</option>
              <option value="ADMIN_ONLY">仅管理员</option>
            </select>

            <select v-model="statusFilter" class="input-field !w-32 !py-1.5 text-xs">
              <option value="">全部状态</option>
              <option value="READY">READY 已就绪</option>
              <option value="PENDING">PENDING 排队中</option>
              <option value="PARSING">PARSING 解析中</option>
              <option value="CHUNKING">CHUNKING 分块中</option>
              <option value="EMBEDDING">EMBEDDING 向量化</option>
              <option value="FAILED">FAILED 失败</option>
            </select>

            <button
              v-if="hasActiveFilters"
              type="button"
              class="btn-ghost !px-2 !py-1.5 text-xs text-slate-500"
              @click="clearFilters"
            >
              <FilterX class="h-3.5 w-3.5" />
              重置
            </button>
          </div>

          <button
            type="button"
            class="btn-secondary !py-1.5 text-xs"
            :disabled="docsStore.loading"
            @click="refreshDocs"
          >
            <RefreshCw class="h-3.5 w-3.5" :class="{ 'animate-spin': docsStore.loading }" />
            刷新列表
          </button>
        </div>

        <!-- Category Quick Pills + Matching Summary -->
        <div class="flex flex-wrap items-center justify-between gap-2 pt-0.5 text-xs">
          <div v-if="provenance.byCategory.length > 1" class="flex flex-wrap items-center gap-1.5">
            <button
              type="button"
              class="rounded-full px-2.5 py-0.5 text-[11px] font-medium transition-colors"
              :class="
                !categoryFilter
                  ? 'bg-indigo-600 text-white dark:bg-indigo-500'
                  : 'bg-slate-100 text-slate-600 hover:bg-slate-200 dark:bg-slate-800 dark:text-slate-300'
              "
              @click="categoryFilter = ''"
            >
              全部
            </button>
            <button
              v-for="cat in provenance.byCategory.slice(0, 8)"
              :key="cat.category"
              type="button"
              class="rounded-full px-2.5 py-0.5 text-[11px] font-medium transition-colors"
              :class="
                categoryFilter === cat.category
                  ? 'bg-indigo-600 text-white dark:bg-indigo-500'
                  : 'bg-slate-100 text-slate-600 hover:bg-slate-200 dark:bg-slate-800 dark:text-slate-300'
              "
              @click="categoryFilter = categoryFilter === cat.category ? '' : cat.category"
            >
              {{ cat.label }} · {{ cat.documentCount }}
            </button>
          </div>

          <p class="font-mono text-[11px] text-slate-500 dark:text-slate-400">
            匹配
            <strong class="text-slate-900 dark:text-white">{{ filteredDocuments.length }}</strong>
            / {{ docsStore.documents.length }} 份文档 · 共
            <strong class="text-indigo-600 dark:text-indigo-400">{{ filteredChunkSum.toLocaleString() }}</strong>
            条知识切片
          </p>
        </div>
      </div>

      <div class="overflow-x-auto">
        <table class="w-full text-left text-xs">
          <thead
            class="border-b border-slate-200/80 bg-slate-50/80 text-[11px] font-semibold uppercase tracking-wider text-slate-500 dark:border-slate-800 dark:bg-[#141822]"
          >
            <tr>
              <th class="px-5 py-3">{{ auth.isGlobalAdmin ? '文档名称与所属企业租户' : '文档名称' }}</th>
              <th class="px-4 py-3">分类与密级</th>
              <th class="px-4 py-3">索引状态</th>
              <th class="px-4 py-3">切片数 / 大小</th>
              <th class="px-4 py-3">上传时间</th>
              <th class="px-5 py-3 text-right">操作</th>
            </tr>
          </thead>
          <tbody class="divide-y divide-slate-100 dark:divide-slate-800/80">
            <tr v-if="filteredDocuments.length === 0">
              <td colspan="6" class="px-5 py-12 text-center text-slate-400">
                暂无符合条件的知识库文档
              </td>
            </tr>
            <tr
              v-for="doc in filteredDocuments"
              :key="doc.id"
              class="hover:bg-slate-50/70 dark:hover:bg-slate-800/30"
            >
              <td class="px-5 py-3.5">
                <div class="flex items-start gap-2.5">
                  <FileText class="mt-0.5 h-4 w-4 shrink-0 text-indigo-500" />
                  <div class="min-w-0">
                    <div class="flex flex-wrap items-center gap-1.5">
                      <span
                        v-if="auth.isGlobalAdmin"
                        class="rounded bg-violet-50 px-1.5 py-0.5 text-[10px] font-semibold text-violet-700 dark:bg-violet-500/15 dark:text-violet-300"
                      >
                        {{ doc.workspaceName || extractCompanyName(doc) }}
                      </span>
                      <p class="font-semibold text-slate-900 dark:text-slate-100">{{ doc.title }}</p>
                    </div>
                    <p class="mt-0.5 font-mono text-[11px] text-slate-500">{{ doc.fileName }}</p>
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
              <td class="px-4 py-3.5">
                <div class="flex flex-col items-start gap-1">
                  <StatusBadge kind="access" :value="doc.accessLevel" />
                  <span v-if="doc.category" class="text-[11px] text-slate-500 dark:text-slate-400">
                    {{ categoryLabel(doc.category) }}
                  </span>
                </div>
              </td>
              <td class="px-4 py-3.5">
                <StatusBadge kind="document" :value="doc.status" />
              </td>
              <td class="px-4 py-3.5 font-mono text-slate-600 dark:text-slate-300">
                <div>{{ doc.chunkCount.toLocaleString() }} chunks</div>
                <div class="text-[11px] text-slate-400">{{ formatBytes(doc.fileSizeBytes) }}</div>
              </td>
              <td class="px-4 py-3.5 font-mono text-[11px] text-slate-500">
                <div>{{ formatDateTime(doc.createdAt) }}</div>
                <div v-if="doc.uploadedByName" class="font-sans text-slate-400">
                  {{ doc.uploadedByName }}
                </div>
              </td>
              <td class="px-5 py-3.5 text-right">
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
                    title="重新解析与索引"
                    :disabled="retryingId === doc.id"
                    @click="handleRetry(doc)"
                  >
                    <RotateCcw class="h-3.5 w-3.5" :class="{ 'animate-spin': retryingId === doc.id }" />
                    重试
                  </button>
                  <button
                    type="button"
                    class="btn-ghost !px-2 !py-1 text-xs text-rose-600 hover:bg-rose-50 dark:text-rose-400 dark:hover:bg-rose-950/50"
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

    <!-- View Chunks Modal -->
    <div
      v-if="docsStore.selectedDocument"
      class="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/50 p-4 backdrop-blur-xs"
      @click.self="docsStore.closeChunksModal()"
    >
      <div class="card flex max-h-[82vh] w-full max-w-3xl flex-col overflow-hidden">
        <div
          class="flex items-center justify-between border-b border-slate-200 px-5 py-3.5 dark:border-slate-800"
        >
          <div class="min-w-0">
            <h3 class="truncate text-sm font-semibold text-slate-900 dark:text-white">
              文档切片预览 · {{ docsStore.selectedDocument.title }}
            </h3>
            <p class="font-mono text-[11px] text-slate-500">
              {{ docsStore.selectedDocument.workspaceName || extractCompanyName(docsStore.selectedDocument) }} · {{ docsStore.selectedDocument.fileName }} · 共 {{ docsStore.chunks.length.toLocaleString() }} 个切片
            </p>
          </div>
          <button type="button" class="btn-ghost !p-1" @click="docsStore.closeChunksModal()">
            <X class="h-4 w-4" />
          </button>
        </div>

        <div class="flex-1 space-y-3 overflow-y-auto p-5">
          <div v-if="docsStore.chunksLoading" class="flex items-center justify-center py-12 text-xs text-slate-400">
            <Loader2 class="mr-2 h-4 w-4 animate-spin" />
            正在加载切片...
          </div>
          <div
            v-for="c in docsStore.chunks"
            :key="c.id"
            class="rounded-xl border border-slate-200/80 bg-slate-50/80 p-3.5 dark:border-slate-800 dark:bg-[#0b0d12]"
          >
            <div class="mb-2 flex flex-wrap items-center justify-between gap-2 text-[11px]">
              <div class="flex items-center gap-2">
                <span class="rounded bg-indigo-100 px-1.5 py-0.5 font-mono font-semibold text-indigo-700 dark:bg-indigo-500/20 dark:text-indigo-300">
                  #{{ c.chunkIndex }}
                </span>
                <span v-if="c.pageNumber != null" class="font-mono text-slate-500">P{{ c.pageNumber }}</span>
                <span v-if="c.sectionTitle" class="font-medium text-slate-700 dark:text-slate-200">
                  {{ c.sectionTitle }}
                </span>
              </div>
              <span v-if="c.tokenEstimate" class="font-mono text-slate-400">~{{ c.tokenEstimate }} tok</span>
            </div>
            <p class="whitespace-pre-wrap text-xs leading-relaxed text-slate-700 dark:text-slate-300">
              {{ c.content }}
            </p>
          </div>
        </div>
      </div>
    </div>

    <!-- Confirm Delete Dialog -->
    <div
      v-if="confirmDeleteDoc"
      class="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/50 p-4 backdrop-blur-xs"
      @click.self="confirmDeleteDoc = null"
    >
      <div class="card w-full max-w-sm p-5">
        <h3 class="text-sm font-semibold text-slate-900 dark:text-white">确认删除文档？</h3>
        <p class="mt-2 text-xs leading-relaxed text-slate-600 dark:text-slate-400">
          删除 <strong class="text-slate-900 dark:text-slate-100">{{ confirmDeleteDoc.title }}</strong> 将同时移除其所有已索引切片与向量数据，且无法撤销。
        </p>
        <div class="mt-4 flex justify-end gap-2">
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

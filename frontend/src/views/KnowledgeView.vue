<script setup lang="ts">
// 引入 Vue 的计算属性、挂载钩子、响应式对象和变量
import { computed, onMounted, reactive, ref } from 'vue'
// 引入搜索、滑块、切片、加载、时钟、闪光和书本图标
import {
  Search,
  SlidersHorizontal,
  Layers,
  Loader2,
  Clock,
  Sparkles,
  BookOpen
} from 'lucide-vue-next'
// 引入文档列表、切片和混合检索后端接口
import { documentsApi, knowledgeApi } from '@/api/endpoints'
// 引入用户身份和租户仓库
import { useAuthStore } from '@/stores/auth'
// 引入消息轻提示仓库
import { useToastStore } from '@/stores/toast'
// 引入统一状态徽章组件
import StatusBadge from '@/components/StatusBadge.vue'
// 引入检索请求、返回结果和切片类型
import type {
  AccessLevel,
  DocumentChunk,
  DocumentItem,
  RetrievalMode,
  SearchResponse
} from '@/types/api'
// 引入耗时和相关度分数格式化工具
import { formatLatency, formatScore } from '@/utils/format'
// 引入分类翻译、企业来源提取和汇总工具
import {
  categoryLabel,
  extractCompanyName,
  summarizeCorpusProvenance
} from '@/utils/corpusMeta'

// 拿到当前用户权限和租户列表
const auth = useAuthStore()
// 拿到提示气泡工具
const toast = useToastStore()

// 一次只专注一件事：在“混合检索测试”和“浏览文档切片”两个清晰页签间切换
const activeTab = ref<'search' | 'explorer'>('search')

// 混合检索测试表单数据
const form = reactive({
  query: '',
  mode: 'HYBRID' as RetrievalMode,
  topK: 5,
  category: '',
  accessLevel: '' as '' | AccessLevel,
  workspaceId: ''
})
// 检索请求进行中状态
const searching = ref(false)
// 后端返回的检索排序结果
const searchResult = ref<SearchResponse | null>(null)
// 记录每条结果卡片是否展开完整正文
const expandedChunks = ref<Record<string, boolean>>({})

// 全球管理员看到的 3 个简洁快捷示例查询
const GLOBAL_SAMPLE_QUERIES = [
  '一线城市出差酒店住宿报销标准是多少？',
  'GitLab 官方手册远程办公与差旅报销规范',
  'Google 商业行为准则与利益冲突规定'
]

// 独立企业租户看到的 3 个本公司快捷示例查询
const TENANT_SAMPLE_QUERIES = [
  '一线城市出差酒店住宿报销标准是多少？',
  '产品售后保修期和SLA响应时间是多少？',
  '员工年假、病假和考勤管理制度'
]

// 根据当前登录角色挑选对应示例查询
const sampleQueries = computed(() =>
  auth.isGlobalAdmin ? GLOBAL_SAMPLE_QUERIES : TENANT_SAMPLE_QUERIES
)

// 全球管理员租户下拉列表（按切片数排序）
const tenantWorkspaces = computed(() =>
  [...auth.workspaces].sort(
    (a, b) => (b.chunkCount ?? 0) - (a.chunkCount ?? 0) || a.name.localeCompare(b.name)
  )
)

// 文档切片浏览器状态：全部可访问文档、加载中、筛选词和选中文档
const docs = ref<DocumentItem[]>([])
const docsLoading = ref(false)
const docSearchFilter = ref('')
const docWorkspaceFilter = ref('')
const selectedDocId = ref<string>('')
const docChunks = ref<DocumentChunk[]>([])
const chunksLoading = ref(false)
const chunkFilter = ref('')

// 动态统计当前可见文档的企业与分类信息
const provenance = computed(() => summarizeCorpusProvenance(docs.value))

// 按搜索词和（全球管理员的）租户筛选出可选文档列表
const filteredExplorerDocs = computed(() => {
  const q = docSearchFilter.value.trim().toLowerCase()
  return docs.value.filter((doc) => {
    if (auth.isGlobalAdmin && docWorkspaceFilter.value && doc.workspaceId !== docWorkspaceFilter.value) {
      return false
    }
    if (!q) return true
    const tenant = doc.workspaceName || extractCompanyName(doc)
    return (
      (doc.title || '').toLowerCase().includes(q) ||
      doc.fileName.toLowerCase().includes(q) ||
      tenant.toLowerCase().includes(q) ||
      (doc.category || '').toLowerCase().includes(q) ||
      categoryLabel(doc.category).toLowerCase().includes(q)
    )
  })
})

// 按章节标题或正文关键词过滤当前文档的切片
const filteredChunks = computed(() => {
  const q = chunkFilter.value.trim().toLowerCase()
  if (!q) return docChunks.value
  return docChunks.value.filter(
    (c) =>
      c.content.toLowerCase().includes(q) ||
      (c.sectionTitle && c.sectionTitle.toLowerCase().includes(q))
  )
})

// 找出当前正在浏览的那份文档完整对象
const selectedDoc = computed(() => docs.value.find((d) => d.id === selectedDocId.value) || null)

// 向后端发一次真实的 Hybrid / Vector / Keyword 检索测试请求
async function runSearch(customQuery?: string) {
  const q = (customQuery ?? form.query).trim()
  if (!q) {
    toast.warning('请先输入想测试的查询语句')
    return
  }
  form.query = q
  searching.value = true
  try {
    // 只有全球管理员主动选中某个租户时才传 workspaceId，选全部租户时省略
    searchResult.value = await knowledgeApi.search({
      query: q,
      mode: form.mode,
      topK: form.topK,
      category: form.category || null,
      accessLevel: form.accessLevel || null,
      ...(auth.isGlobalAdmin && form.workspaceId ? { workspaceId: form.workspaceId } : {})
    })
  } catch (err) {
    toast.error('混合检索失败', err instanceof Error ? err.message : undefined)
  } finally {
    searching.value = false
  }
}

// 加载当前账号有权限查看的所有文档，并自动选中第一份就绪文档
async function loadDocuments() {
  docsLoading.value = true
  try {
    docs.value = await documentsApi.list()
    if (!selectedDocId.value && docs.value.length > 0) {
      const firstReady = docs.value.find((d) => d.status === 'READY') || docs.value[0]
      await selectDoc(firstReady.id)
    }
  } catch {
    docs.value = []
  } finally {
    docsLoading.value = false
  }
}

// 切换选中的文档并从后端读取它的全部知识切片
async function selectDoc(docId: string) {
  selectedDocId.value = docId
  if (!docId) {
    docChunks.value = []
    return
  }
  chunksLoading.value = true
  chunkFilter.value = ''
  try {
    docChunks.value = await documentsApi.getChunks(docId)
  } catch (err) {
    docChunks.value = []
    toast.error('加载文档切片失败', err instanceof Error ? err.message : undefined)
  } finally {
    chunksLoading.value = false
  }
}

// 展开或收起某条检索结果的长片段
function toggleChunkExpand(chunkId: string) {
  expandedChunks.value[chunkId] = !expandedChunks.value[chunkId]
}

// 页面打开时自动拉取租户选项和文档列表
onMounted(() => {
  if (auth.isGlobalAdmin) {
    void auth.fetchWorkspaces()
  }
  void loadDocuments()
})
</script>

<template>
  <!-- 安静单任务节奏的知识检索实验室 -->
  <div class="mx-auto max-w-5xl space-y-6 p-5 sm:p-8">
    <!-- 顶部 2 个清晰单任务页签 -->
    <div class="flex flex-wrap items-center justify-between gap-3">
      <div class="inline-flex rounded-xl bg-slate-200/65 p-1 dark:bg-slate-800/80">
        <!-- 页签 1：混合检索测试 -->
        <button
          type="button"
          class="flex items-center gap-1.5 rounded-lg px-3.5 py-1.5 text-xs font-medium transition-colors"
          :class="
            activeTab === 'search'
              ? 'bg-white text-slate-900 shadow-subtle dark:bg-[#171c28] dark:text-white'
              : 'text-slate-500 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white'
          "
          @click="activeTab = 'search'"
        >
          <Search class="h-3.5 w-3.5" />
          混合检索测试
        </button>
        <!-- 页签 2：浏览文档切片 -->
        <button
          type="button"
          class="flex items-center gap-1.5 rounded-lg px-3.5 py-1.5 text-xs font-medium transition-colors"
          :class="
            activeTab === 'explorer'
              ? 'bg-white text-slate-900 shadow-subtle dark:bg-[#171c28] dark:text-white'
              : 'text-slate-500 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white'
          "
          @click="activeTab = 'explorer'"
        >
          <Layers class="h-3.5 w-3.5" />
          浏览文档切片
        </button>
      </div>

      <!-- 一行安静的语料规模概要 -->
      <p
        v-if="provenance.totalDocuments > 0"
        class="font-mono text-xs text-slate-400"
      >
        {{ provenance.totalDocuments }} 份文档 · {{ provenance.totalChunks.toLocaleString() }} 条切片
      </p>
    </div>

    <!-- 页签 1：混合检索测试器；页签 2：单列专注切片浏览器 -->
    <template v-if="activeTab === 'search'">
      <div class="card p-5">
        <form class="space-y-4" @submit.prevent="runSearch()">
          <!-- 主搜索输入行 -->
          <div class="flex flex-col gap-2.5 sm:flex-row">
            <div class="relative flex-1">
              <Search
                class="pointer-events-none absolute left-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400"
              />
              <input
                v-model="form.query"
                type="text"
                class="input-field pl-10"
                placeholder="输入问题测试 Vector / Keyword / Hybrid RRF 融合排序…"
              />
            </div>
            <button type="submit" class="btn-primary shrink-0 px-5" :disabled="searching">
              <Loader2 v-if="searching" class="h-4 w-4 animate-spin" />
              <Sparkles v-else class="h-4 w-4" />
              执行检索
            </button>
          </div>

          <!-- 紧凑筛选参数行 -->
          <div
            class="grid gap-3 sm:grid-cols-2"
            :class="auth.isGlobalAdmin ? 'lg:grid-cols-5' : 'lg:grid-cols-4'"
          >
            <!-- 三种检索模式切换 -->
            <div>
              <label class="mb-1 block text-[11px] font-medium text-slate-500">检索模式</label>
              <div class="grid grid-cols-3 rounded-xl bg-slate-100 p-0.5 dark:bg-slate-800/80">
                <button
                  v-for="m in (['HYBRID', 'VECTOR', 'KEYWORD'] as RetrievalMode[])"
                  :key="m"
                  type="button"
                  class="rounded-lg py-1 font-mono text-[11px] font-medium transition-colors"
                  :class="
                    form.mode === m
                      ? 'bg-white text-indigo-700 shadow-subtle dark:bg-[#171c28] dark:text-indigo-300'
                      : 'text-slate-500 dark:text-slate-400'
                  "
                  @click="form.mode = m"
                >
                  {{ m }}
                </button>
              </div>
            </div>

            <!-- 仅全球管理员可见：租户范围下拉框 -->
            <div v-if="auth.isGlobalAdmin">
              <label class="mb-1 block text-[11px] font-medium text-slate-500">所属企业租户</label>
              <select
                v-model="form.workspaceId"
                class="input-field !py-1.5 text-xs"
                data-testid="knowledge-workspace-filter"
              >
                <option value="">全部企业租户</option>
                <option v-for="ws in tenantWorkspaces" :key="ws.id" :value="ws.id">
                  {{ ws.name }}
                </option>
              </select>
            </div>

            <!-- 分类过滤 -->
            <div>
              <label class="mb-1 block text-[11px] font-medium text-slate-500">业务分类</label>
              <select v-model="form.category" class="input-field !py-1.5 text-xs">
                <option value="">全部分类</option>
                <option
                  v-for="cat in provenance.byCategory"
                  :key="cat.category"
                  :value="cat.category"
                >
                  {{ cat.label }}
                </option>
              </select>
            </div>

            <!-- 密级过滤 -->
            <div>
              <label class="mb-1 block text-[11px] font-medium text-slate-500">密级过滤</label>
              <select v-model="form.accessLevel" class="input-field !py-1.5 text-xs">
                <option value="">按角色自动过滤</option>
                <option value="ALL_EMPLOYEES">全员可见</option>
                <option value="FINANCE">仅财务 / 管理员</option>
                <option value="ADMIN_ONLY">仅管理员</option>
              </select>
            </div>

            <!-- TopK 返回条数滑块 -->
            <div>
              <label class="mb-1 flex items-center justify-between text-[11px] font-medium text-slate-500">
                <span class="flex items-center gap-1">
                  <SlidersHorizontal class="h-3 w-3" />
                  TopK
                </span>
                <span class="font-mono font-semibold text-indigo-600 dark:text-indigo-400">
                  {{ form.topK }}
                </span>
              </label>
              <input
                v-model.number="form.topK"
                type="range"
                min="1"
                max="15"
                class="mt-1.5 w-full accent-indigo-600"
              />
            </div>
          </div>

          <!-- 3 个简洁的快捷示例词 -->
          <div class="flex flex-wrap items-center gap-2 pt-1">
            <span class="text-[11px] text-slate-400">快速试一试：</span>
            <button
              v-for="sq in sampleQueries"
              :key="sq"
              type="button"
              class="rounded-xl border border-slate-200/80 bg-[#fafbfc] px-2.5 py-1 text-[11px] text-slate-600 transition-colors hover:border-indigo-300 hover:text-indigo-700 dark:border-slate-700 dark:bg-[#0d1017] dark:text-slate-300"
              @click="runSearch(sq)"
            >
              {{ sq }}
            </button>
          </div>
        </form>
      </div>

      <!-- 检索命中结果区 -->
      <div v-if="searchResult" class="space-y-3.5">
        <div class="flex flex-wrap items-center justify-between gap-2 text-xs text-slate-500">
          <div class="flex items-center gap-2">
            <StatusBadge kind="mode" :value="searchResult.mode" />
            <span>命中 <strong class="text-slate-900 dark:text-white">{{ searchResult.totalHits }}</strong> 条授权切片</span>
          </div>
          <span class="flex items-center gap-1 font-mono">
            <Clock class="h-3.5 w-3.5" />
            {{ formatLatency(searchResult.latencyMs) }}
          </span>
        </div>

        <!-- 无命中空状态 -->
        <div
          v-if="searchResult.results.length === 0"
          class="card flex flex-col items-center justify-center py-12 text-center"
        >
          <BookOpen class="h-7 w-7 text-slate-300 dark:text-slate-600" />
          <p class="mt-2 text-sm font-medium text-slate-600 dark:text-slate-300">未检索到匹配的授权内容</p>
        </div>

        <!-- 逐条展示排序后的切片与透明得分 -->
        <div
          v-for="(item, idx) in searchResult.results"
          :key="item.chunkId"
          class="card p-5"
        >
          <div class="flex flex-wrap items-start justify-between gap-3">
            <div class="min-w-0 flex-1">
              <div class="flex flex-wrap items-center gap-2">
                <!-- 排名序号 -->
                <span
                  class="inline-flex h-5 min-w-[22px] items-center justify-center rounded-md bg-indigo-600 px-1.5 font-mono text-[11px] font-semibold text-white dark:bg-indigo-500"
                >
                  #{{ idx + 1 }}
                </span>
                <!-- 租户/企业出处小标 -->
                <span
                  v-if="auth.isGlobalAdmin || item.workspaceName"
                  class="rounded-md bg-slate-100 px-1.5 py-0.5 text-[10px] font-medium text-slate-600 dark:bg-slate-800 dark:text-slate-300"
                >
                  {{ item.workspaceName || extractCompanyName({ title: item.documentTitle, fileName: item.fileName }) }}
                </span>
                <p class="text-sm font-semibold text-slate-900 dark:text-white">
                  {{ item.documentTitle || item.fileName }}
                </p>
                <StatusBadge kind="access" :value="item.accessLevel" />
                <span
                  v-if="item.category"
                  class="text-[11px] text-slate-400"
                >
                  {{ categoryLabel(item.category) }}
                </span>
              </div>

              <!-- 原文位置定位 -->
              <p class="mt-1 font-mono text-[11px] text-slate-400">
                {{ item.fileName }}
                <span v-if="item.pageNumber != null"> · P{{ item.pageNumber }}</span>
                <span v-if="item.chunkIndex != null"> · #{{ item.chunkIndex }}</span>
                <span v-if="item.sectionTitle" class="font-sans text-slate-500 dark:text-slate-300">
                  · {{ item.sectionTitle }}
                </span>
              </p>
            </div>

            <!-- 透明的 Final / Vector / Keyword / RRF 四项评分 -->
            <div class="flex flex-wrap items-center gap-1.5 font-mono text-[11px]">
              <span
                class="rounded-lg bg-indigo-50 px-2 py-0.5 font-semibold text-indigo-700 dark:bg-indigo-500/15 dark:text-indigo-300"
              >
                Final {{ formatScore(item.finalScore) }}
              </span>
              <span
                v-if="item.vectorScore != null"
                class="rounded-lg bg-slate-100 px-2 py-0.5 text-slate-600 dark:bg-slate-800 dark:text-slate-300"
              >
                Vec {{ formatScore(item.vectorScore) }}
              </span>
              <span
                v-if="item.keywordScore != null"
                class="rounded-lg bg-slate-100 px-2 py-0.5 text-slate-600 dark:bg-slate-800 dark:text-slate-300"
              >
                Kw {{ formatScore(item.keywordScore) }}
              </span>
              <span
                v-if="item.rrfScore != null"
                class="rounded-lg bg-slate-100 px-2 py-0.5 text-slate-600 dark:bg-slate-800 dark:text-slate-300"
              >
                RRF {{ formatScore(item.rrfScore) }}
              </span>
            </div>
          </div>

          <!-- 切片正文预览区 -->
          <div
            class="mt-3.5 rounded-xl bg-[#fafbfc] p-3.5 text-xs leading-6 text-slate-700 dark:bg-[#0d1017] dark:text-slate-300"
          >
            <p class="whitespace-pre-wrap" :class="expandedChunks[item.chunkId] ? '' : 'line-clamp-4'">
              {{ expandedChunks[item.chunkId] ? item.content : item.snippet || item.content }}
            </p>
            <button
              v-if="item.content.length > 220"
              type="button"
              class="mt-2 text-[11px] font-medium text-indigo-600 hover:underline dark:text-indigo-400"
              @click="toggleChunkExpand(item.chunkId)"
            >
              {{ expandedChunks[item.chunkId] ? '收起正文' : '展开完整切片' }}
            </button>
          </div>
        </div>
      </div>
    </template>
    <template v-else>
      <!-- 单列专注的文档切片浏览器：顶部选文档，下方安安静静一路往下读切片 -->
      <div class="card p-5 space-y-4">
        <div class="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
          <!-- 仅全球管理员可见：按租户缩小文档范围 -->
          <div v-if="auth.isGlobalAdmin">
            <label class="mb-1 block text-[11px] font-medium text-slate-500">按企业租户筛选</label>
            <select v-model="docWorkspaceFilter" class="input-field !py-1.5 text-xs">
              <option value="">全部企业租户 ({{ tenantWorkspaces.length }})</option>
              <option v-for="ws in tenantWorkspaces" :key="ws.id" :value="ws.id">
                {{ ws.name }} ({{ ws.documentCount ?? 0 }})
              </option>
            </select>
          </div>

          <!-- 按标题或文件名快速筛选文档 -->
          <div>
            <label class="mb-1 block text-[11px] font-medium text-slate-500">搜索文档</label>
            <div class="relative">
              <Search class="pointer-events-none absolute left-2.5 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-slate-400" />
              <input
                v-model="docSearchFilter"
                type="text"
                class="input-field !py-1.5 pl-8 text-xs"
                placeholder="输入关键词快速缩小文档列表…"
              />
            </div>
          </div>

          <!-- 下拉选择要查看切片的目标文档 -->
          <div :class="auth.isGlobalAdmin ? '' : 'sm:col-span-2 lg:col-span-2'">
            <label class="mb-1 block text-[11px] font-medium text-slate-500">
              选择文档 ({{ filteredExplorerDocs.length }} 份可选)
            </label>
            <select
              :value="selectedDocId"
              class="input-field !py-1.5 text-xs"
              :disabled="docsLoading"
              @change="selectDoc(($event.target as HTMLSelectElement).value)"
            >
              <option v-if="filteredExplorerDocs.length === 0" value="">暂无匹配文档</option>
              <option v-for="doc in filteredExplorerDocs" :key="doc.id" :value="doc.id">
                {{ auth.isGlobalAdmin ? `[${doc.workspaceName || extractCompanyName(doc)}] ` : '' }}{{ doc.title || doc.fileName }} ({{ doc.chunkCount }} 条)
              </option>
            </select>
          </div>
        </div>
      </div>

      <!-- 当前文档切片单列阅读区 -->
      <div class="card overflow-hidden">
        <div
          class="flex flex-wrap items-center justify-between gap-2 border-b border-slate-200/70 px-5 py-3.5 dark:border-slate-800/80"
        >
          <div class="min-w-0">
            <h3 class="truncate text-sm font-semibold text-slate-900 dark:text-white">
              {{ selectedDoc?.title || '请先在上方选择一份文档' }}
            </h3>
            <p v-if="selectedDoc" class="mt-0.5 font-mono text-[11px] text-slate-400">
              共 {{ docChunks.length.toLocaleString() }} 条切片 · {{ selectedDoc.fileName }}
            </p>
          </div>
          <!-- 在当前文档的切片正文里按词筛选 -->
          <input
            v-model="chunkFilter"
            type="text"
            class="input-field !w-56 !py-1.5 text-xs"
            placeholder="在当前切片中筛选关键词…"
          />
        </div>

        <div class="space-y-3 p-5">
          <div v-if="chunksLoading" class="flex items-center justify-center py-12 text-xs text-slate-400">
            <Loader2 class="mr-1.5 h-4 w-4 animate-spin" />
            读取切片中…
          </div>
          <div
            v-else-if="filteredChunks.length === 0"
            class="py-12 text-center text-xs text-slate-400"
          >
            暂无切片数据
          </div>
          <div
            v-for="chunk in filteredChunks"
            v-else
            :key="chunk.id"
            class="rounded-2xl border border-slate-200/75 bg-[#fafbfc] p-4 dark:border-slate-800 dark:bg-[#0d1017]"
          >
            <div class="flex flex-wrap items-center justify-between gap-2 text-[11px]">
              <div class="flex flex-wrap items-center gap-2">
                <span
                  class="rounded-md bg-indigo-50 px-1.5 py-0.5 font-mono font-semibold text-indigo-700 dark:bg-indigo-500/20 dark:text-indigo-300"
                >
                  Chunk #{{ chunk.chunkIndex }}
                </span>
                <span v-if="chunk.pageNumber != null" class="font-mono text-slate-400">
                  P{{ chunk.pageNumber }}
                </span>
                <span v-if="chunk.sectionTitle" class="font-medium text-slate-700 dark:text-slate-200">
                  {{ chunk.sectionTitle }}
                </span>
              </div>
              <span v-if="chunk.tokenEstimate != null" class="font-mono text-slate-400">
                ~{{ chunk.tokenEstimate }} tokens
              </span>
            </div>
            <p class="mt-2.5 whitespace-pre-wrap text-xs leading-6 text-slate-700 dark:text-slate-300">
              {{ chunk.content }}
            </p>
          </div>
        </div>
      </div>
    </template>
  </div>
</template>

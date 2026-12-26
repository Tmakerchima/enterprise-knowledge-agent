<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import {
  Search,
  SlidersHorizontal,
  FileText,
  Layers,
  Loader2,
  Clock,
  Sparkles,
  BookOpen
} from 'lucide-vue-next'
import { documentsApi, knowledgeApi } from '@/api/endpoints'
import { useAuthStore } from '@/stores/auth'
import { useToastStore } from '@/stores/toast'
import StatusBadge from '@/components/StatusBadge.vue'
import type {
  AccessLevel,
  DocumentChunk,
  DocumentItem,
  RetrievalMode,
  SearchResponse
} from '@/types/api'
import { formatLatency, formatScore } from '@/utils/format'
import {
  categoryLabel,
  extractCompanyName,
  summarizeCorpusProvenance
} from '@/utils/corpusMeta'

const auth = useAuthStore()
const toast = useToastStore()

const activeTab = ref<'search' | 'explorer'>('search')

// Search tester state
const form = reactive({
  query: '',
  mode: 'HYBRID' as RetrievalMode,
  topK: 5,
  category: '',
  accessLevel: '' as '' | AccessLevel,
  workspaceId: ''
})
const searching = ref(false)
const searchResult = ref<SearchResponse | null>(null)
const expandedChunks = ref<Record<string, boolean>>({})

const GLOBAL_SAMPLE_QUERIES = [
  '一线城市出差酒店住宿报销标准是多少？',
  'GitLab 官方手册远程办公与差旅报销规范',
  'Google 商业行为准则与利益冲突规定',
  'Basecamp 员工手册休假与福利政策',
  'Netflix 企业文化核心原则与 Keeper Test'
]

const TENANT_SAMPLE_QUERIES = [
  '一线城市出差酒店住宿报销标准是多少？',
  '产品售后保修期和SLA响应时间是多少？',
  '员工年假、病假和考勤管理制度',
  '财务报销审批金额阈值与结算日期'
]

const sampleQueries = computed(() =>
  auth.isGlobalAdmin ? GLOBAL_SAMPLE_QUERIES : TENANT_SAMPLE_QUERIES
)

const tenantWorkspaces = computed(() =>
  [...auth.workspaces].sort(
    (a, b) => (b.chunkCount ?? 0) - (a.chunkCount ?? 0) || a.name.localeCompare(b.name)
  )
)

// Chunk explorer state
const docs = ref<DocumentItem[]>([])
const docsLoading = ref(false)
const docSearchFilter = ref('')
const docWorkspaceFilter = ref('')
const selectedDocId = ref<string | null>(null)
const docChunks = ref<DocumentChunk[]>([])
const chunksLoading = ref(false)
const chunkFilter = ref('')

const provenance = computed(() => summarizeCorpusProvenance(docs.value))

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

const filteredChunks = computed(() => {
  const q = chunkFilter.value.trim().toLowerCase()
  if (!q) return docChunks.value
  return docChunks.value.filter(
    (c) =>
      c.content.toLowerCase().includes(q) ||
      (c.sectionTitle && c.sectionTitle.toLowerCase().includes(q))
  )
})

const selectedDoc = computed(() => docs.value.find((d) => d.id === selectedDocId.value) || null)

async function runSearch(customQuery?: string) {
  const q = (customQuery ?? form.query).trim()
  if (!q) {
    toast.warning('请输入检索关键词或自然语言问题')
    return
  }
  form.query = q
  searching.value = true
  try {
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

async function selectDoc(docId: string) {
  selectedDocId.value = docId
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

function toggleChunkExpand(chunkId: string) {
  expandedChunks.value[chunkId] = !expandedChunks.value[chunkId]
}

onMounted(() => {
  if (auth.isGlobalAdmin) {
    void auth.fetchWorkspaces()
  }
  void loadDocuments()
})
</script>

<template>
  <div class="mx-auto max-w-7xl space-y-5 p-4 sm:p-6">
    <!-- Top Tabs -->
    <div class="flex flex-wrap items-center justify-between gap-3">
      <div class="inline-flex rounded-lg bg-slate-200/70 p-1 dark:bg-slate-800/80">
        <button
          type="button"
          class="flex items-center gap-1.5 rounded-md px-3 py-1.5 text-xs font-medium transition-all"
          :class="
            activeTab === 'search'
              ? 'bg-white text-slate-900 shadow-subtle dark:bg-[#161a24] dark:text-white'
              : 'text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white'
          "
          @click="activeTab = 'search'"
        >
          <Search class="h-3.5 w-3.5" />
          混合检索测试器 (Hybrid Search)
        </button>
        <button
          type="button"
          class="flex items-center gap-1.5 rounded-md px-3 py-1.5 text-xs font-medium transition-all"
          :class="
            activeTab === 'explorer'
              ? 'bg-white text-slate-900 shadow-subtle dark:bg-[#161a24] dark:text-white'
              : 'text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white'
          "
          @click="activeTab = 'explorer'"
        >
          <Layers class="h-3.5 w-3.5" />
          文档切片浏览器 (Chunk Explorer)
        </button>
      </div>

      <p
        v-if="provenance.totalDocuments > 0"
        class="font-mono text-xs text-slate-500 dark:text-slate-400"
      >
        <template v-if="auth.isGlobalAdmin">{{ tenantWorkspaces.length || provenance.uniqueCompanies }} 家企业租户 · </template>
        {{ provenance.totalDocuments }} 份文档 ·
        <strong class="text-indigo-600 dark:text-indigo-400">{{ provenance.totalChunks.toLocaleString() }}</strong>
        条切片可检索
      </p>
    </div>

    <!-- TAB 1: Hybrid Retrieval Tester -->
    <template v-if="activeTab === 'search'">
      <div class="card p-5">
        <form class="space-y-4" @submit.prevent="runSearch()">
          <div class="flex flex-col gap-2 sm:flex-row">
            <div class="relative flex-1">
              <Search
                class="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400"
              />
              <input
                v-model="form.query"
                type="text"
                class="input-field pl-9"
                placeholder="输入查询语句，观察 Vector / Keyword / RRF 融合排序结果与权限过滤..."
              />
            </div>
            <button type="submit" class="btn-primary shrink-0 px-5" :disabled="searching">
              <Loader2 v-if="searching" class="h-4 w-4 animate-spin" />
              <Sparkles v-else class="h-4 w-4" />
              执行检索
            </button>
          </div>

          <!-- Controls row -->
          <div
            class="grid gap-3 sm:grid-cols-2"
            :class="auth.isGlobalAdmin ? 'lg:grid-cols-5' : 'lg:grid-cols-4'"
          >
            <div>
              <label class="mb-1 block text-[11px] font-medium text-slate-500">检索模式</label>
              <div class="grid grid-cols-3 rounded-lg bg-slate-100 p-0.5 dark:bg-slate-800/80">
                <button
                  v-for="m in (['HYBRID', 'VECTOR', 'KEYWORD'] as RetrievalMode[])"
                  :key="m"
                  type="button"
                  class="rounded-md py-1 font-mono text-[11px] font-medium transition-colors"
                  :class="
                    form.mode === m
                      ? 'bg-white text-indigo-700 shadow-subtle dark:bg-[#161a24] dark:text-indigo-300'
                      : 'text-slate-600 dark:text-slate-400'
                  "
                  @click="form.mode = m"
                >
                  {{ m }}
                </button>
              </div>
            </div>

            <!-- GLOBAL_ADMIN ONLY: Tenant Workspace Scope Filter -->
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

            <div>
              <label class="mb-1 block text-[11px] font-medium text-slate-500">分类过滤 (Category)</label>
              <select v-model="form.category" class="input-field !py-1.5 text-xs">
                <option value="">全部分类</option>
                <option
                  v-for="cat in provenance.byCategory"
                  :key="cat.category"
                  :value="cat.category"
                >
                  {{ cat.label }} ({{ cat.category }})
                </option>
              </select>
            </div>

            <div>
              <label class="mb-1 block text-[11px] font-medium text-slate-500">密级过滤 (AccessLevel)</label>
              <select v-model="form.accessLevel" class="input-field !py-1.5 text-xs">
                <option value="">自动按当前角色权限过滤</option>
                <option value="ALL_EMPLOYEES">ALL_EMPLOYEES (全员可见)</option>
                <option value="FINANCE">FINANCE (仅财务 / 管理员)</option>
                <option value="ADMIN_ONLY">ADMIN_ONLY (仅管理员)</option>
              </select>
            </div>

            <div>
              <label class="mb-1 flex items-center justify-between text-[11px] font-medium text-slate-500">
                <span class="flex items-center gap-1">
                  <SlidersHorizontal class="h-3 w-3" />
                  TopK 返回条数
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

          <!-- Sample queries -->
          <div class="flex flex-wrap items-center gap-1.5 pt-1">
            <span class="text-[11px] text-slate-400">快速测试：</span>
            <button
              v-for="sq in sampleQueries"
              :key="sq"
              type="button"
              class="rounded-full border border-slate-200 bg-slate-50 px-2.5 py-0.5 text-[11px] text-slate-600 transition-colors hover:border-indigo-300 hover:bg-indigo-50 hover:text-indigo-700 dark:border-slate-700 dark:bg-[#141822] dark:text-slate-300 dark:hover:border-indigo-500/40"
              @click="runSearch(sq)"
            >
              {{ sq }}
            </button>
          </div>
        </form>
      </div>

      <!-- Search Results -->
      <div v-if="searchResult" class="space-y-3">
        <div class="flex flex-wrap items-center justify-between gap-2 text-xs text-slate-500 dark:text-slate-400">
          <div class="flex items-center gap-2">
            <StatusBadge kind="mode" :value="searchResult.mode" />
            <span>命中 <strong class="text-slate-900 dark:text-white">{{ searchResult.totalHits }}</strong> 个授权切片</span>
          </div>
          <span class="flex items-center gap-1 font-mono">
            <Clock class="h-3.5 w-3.5" />
            {{ formatLatency(searchResult.latencyMs) }}
          </span>
        </div>

        <div
          v-if="searchResult.results.length === 0"
          class="card flex flex-col items-center justify-center py-12 text-center"
        >
          <BookOpen class="h-8 w-8 text-slate-300 dark:text-slate-600" />
          <p class="mt-2 text-sm font-medium text-slate-700 dark:text-slate-300">未检索到匹配的授权内容</p>
          <p class="mt-1 text-xs text-slate-500">
            请尝试放宽分类筛选条件，或确认相关文档已解析为 READY 状态且您的账号有权限访问。
          </p>
        </div>

        <div
          v-for="(item, idx) in searchResult.results"
          :key="item.chunkId"
          class="card p-4 transition-colors hover:border-slate-300 dark:hover:border-slate-700"
        >
          <div class="flex flex-wrap items-start justify-between gap-3">
            <div class="min-w-0 flex-1">
              <div class="flex flex-wrap items-center gap-2">
                <span
                  class="inline-flex h-5 min-w-[22px] items-center justify-center rounded bg-indigo-600 px-1.5 font-mono text-[11px] font-semibold text-white dark:bg-indigo-500"
                >
                  #{{ idx + 1 }}
                </span>
                <span
                  v-if="auth.isGlobalAdmin || item.workspaceName"
                  class="rounded bg-violet-50 px-1.5 py-0.5 text-[10px] font-semibold text-violet-700 dark:bg-violet-500/15 dark:text-violet-300"
                >
                  {{ item.workspaceName || extractCompanyName({ title: item.documentTitle, fileName: item.fileName }) }}
                </span>
                <p class="text-sm font-semibold text-slate-900 dark:text-white">
                  {{ item.documentTitle || item.fileName }}
                </p>
                <StatusBadge kind="access" :value="item.accessLevel" />
                <span
                  v-if="item.category"
                  class="rounded bg-slate-100 px-1.5 py-0.5 text-[10px] font-medium text-slate-600 dark:bg-slate-800 dark:text-slate-300"
                >
                  {{ categoryLabel(item.category) }}
                </span>
              </div>

              <p class="mt-1 flex flex-wrap items-center gap-2 font-mono text-[11px] text-slate-500 dark:text-slate-400">
                <span>{{ item.fileName }}</span>
                <span v-if="item.pageNumber != null">· Page {{ item.pageNumber }}</span>
                <span v-if="item.chunkIndex != null">· Chunk #{{ item.chunkIndex }}</span>
                <span v-if="item.sectionTitle" class="font-sans text-slate-600 dark:text-slate-300">
                  · {{ item.sectionTitle }}
                </span>
              </p>
            </div>

            <!-- Transparent Scores -->
            <div class="flex flex-wrap items-center gap-1.5 font-mono text-[11px]">
              <span
                class="rounded-md bg-emerald-50 px-2 py-0.5 font-semibold text-emerald-700 ring-1 ring-inset ring-emerald-600/20 dark:bg-emerald-500/10 dark:text-emerald-300"
              >
                Final {{ formatScore(item.finalScore) }}
              </span>
              <span
                v-if="item.vectorScore != null"
                class="rounded-md bg-indigo-50 px-2 py-0.5 text-indigo-700 dark:bg-indigo-500/10 dark:text-indigo-300"
              >
                Vec {{ formatScore(item.vectorScore) }}
              </span>
              <span
                v-if="item.keywordScore != null"
                class="rounded-md bg-sky-50 px-2 py-0.5 text-sky-700 dark:bg-sky-500/10 dark:text-sky-300"
              >
                Kw {{ formatScore(item.keywordScore) }}
              </span>
              <span
                v-if="item.rrfScore != null"
                class="rounded-md bg-violet-50 px-2 py-0.5 text-violet-700 dark:bg-violet-500/10 dark:text-violet-300"
              >
                RRF {{ formatScore(item.rrfScore) }}
              </span>
            </div>
          </div>

          <div
            class="mt-3 rounded-lg bg-slate-50 p-3 text-xs leading-relaxed text-slate-700 dark:bg-[#0b0d12] dark:text-slate-300"
          >
            <p class="whitespace-pre-wrap" :class="expandedChunks[item.chunkId] ? '' : 'line-clamp-4'">
              {{ expandedChunks[item.chunkId] ? item.content : item.snippet || item.content }}
            </p>
            <button
              v-if="item.content.length > 220"
              type="button"
              class="mt-1.5 text-[11px] font-medium text-indigo-600 hover:underline dark:text-indigo-400"
              @click="toggleChunkExpand(item.chunkId)"
            >
              {{ expandedChunks[item.chunkId] ? '收起完整切片' : '展开完整切片正文' }}
            </button>
          </div>
        </div>
      </div>
    </template>

    <!-- TAB 2: Document Chunk Explorer -->
    <template v-else>
      <div class="grid gap-5 lg:grid-cols-12">
        <!-- Document selector list -->
        <div class="card flex flex-col lg:col-span-4">
          <div class="space-y-2 border-b border-slate-200/80 p-3.5 dark:border-slate-800/80">
            <div class="flex items-center justify-between">
              <h3 class="text-xs font-semibold uppercase tracking-wider text-slate-500">
                可访问文档 ({{ filteredExplorerDocs.length }} / {{ docs.length }})
              </h3>
            </div>
            <div class="relative">
              <Search class="pointer-events-none absolute left-2.5 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-slate-400" />
              <input
                v-model="docSearchFilter"
                type="text"
                class="input-field !py-1.5 pl-8 text-xs"
                :placeholder="auth.isGlobalAdmin ? '筛选企业租户、文档标题或分类...' : '筛选文档标题或分类...'"
              />
            </div>
            <select
              v-if="auth.isGlobalAdmin"
              v-model="docWorkspaceFilter"
              class="input-field !py-1.5 text-xs"
            >
              <option value="">全部企业租户 ({{ tenantWorkspaces.length }})</option>
              <option v-for="ws in tenantWorkspaces" :key="ws.id" :value="ws.id">
                {{ ws.name }} · {{ ws.documentCount ?? 0 }}篇 ({{ (ws.chunkCount ?? 0).toLocaleString() }}条)
              </option>
            </select>
          </div>

          <div class="max-h-[560px] divide-y divide-slate-100 overflow-y-auto dark:divide-slate-800/80">
            <div v-if="docsLoading" class="flex items-center justify-center py-10 text-xs text-slate-400">
              <Loader2 class="mr-1.5 h-4 w-4 animate-spin" />
              加载文档中...
            </div>
            <div
              v-else-if="filteredExplorerDocs.length === 0"
              class="px-4 py-10 text-center text-xs text-slate-400"
            >
              没有匹配的文档
            </div>
            <button
              v-for="doc in filteredExplorerDocs"
              :key="doc.id"
              type="button"
              class="flex w-full items-start gap-2.5 px-4 py-3 text-left transition-colors"
              :class="
                selectedDocId === doc.id
                  ? 'bg-indigo-50/80 dark:bg-indigo-500/15'
                  : 'hover:bg-slate-50 dark:hover:bg-slate-800/40'
              "
              @click="selectDoc(doc.id)"
            >
              <FileText class="mt-0.5 h-4 w-4 shrink-0 text-indigo-500" />
              <div class="min-w-0 flex-1">
                <div class="flex items-center gap-1.5">
                  <span
                    v-if="auth.isGlobalAdmin"
                    class="shrink-0 rounded bg-violet-50 px-1 py-0.5 text-[10px] font-semibold text-violet-700 dark:bg-violet-500/20 dark:text-violet-300"
                  >
                    {{ doc.workspaceName || extractCompanyName(doc) }}
                  </span>
                  <p class="truncate text-xs font-semibold text-slate-900 dark:text-white">
                    {{ doc.title || doc.fileName }}
                  </p>
                </div>
                <p class="mt-0.5 truncate font-mono text-[11px] text-slate-500">{{ doc.fileName }}</p>
                <div class="mt-1.5 flex flex-wrap items-center gap-1.5">
                  <StatusBadge kind="access" :value="doc.accessLevel" />
                  <span class="font-mono text-[10px] text-slate-500">
                    {{ doc.chunkCount.toLocaleString() }} chunks
                  </span>
                </div>
              </div>
            </button>
          </div>
        </div>

        <!-- Chunks list -->
        <div class="card flex flex-col lg:col-span-8">
          <div
            class="flex flex-wrap items-center justify-between gap-2 border-b border-slate-200/80 px-4 py-3 dark:border-slate-800/80"
          >
            <div class="min-w-0">
              <div class="flex flex-wrap items-center gap-2">
                <span
                  v-if="selectedDoc && auth.isGlobalAdmin"
                  class="rounded bg-violet-50 px-1.5 py-0.5 text-[10px] font-semibold text-violet-700 dark:bg-violet-500/15 dark:text-violet-300"
                >
                  {{ selectedDoc.workspaceName || extractCompanyName(selectedDoc) }}
                </span>
                <h3 class="truncate text-sm font-semibold text-slate-900 dark:text-white">
                  {{ selectedDoc?.title || '请选择左侧文档' }}
                </h3>
              </div>
              <p v-if="selectedDoc" class="mt-0.5 font-mono text-[11px] text-slate-500">
                共 {{ docChunks.length.toLocaleString() }} 个语义切片 · {{ selectedDoc.fileName }}
              </p>
            </div>
            <input
              v-model="chunkFilter"
              type="text"
              class="input-field !w-56 !py-1 text-xs"
              placeholder="筛选切片内容或章节标题..."
            />
          </div>

          <div class="max-h-[600px] space-y-3 overflow-y-auto p-4">
            <div v-if="chunksLoading" class="flex items-center justify-center py-12 text-xs text-slate-400">
              <Loader2 class="mr-1.5 h-4 w-4 animate-spin" />
              读取切片中...
            </div>
            <div
              v-else-if="filteredChunks.length === 0"
              class="py-12 text-center text-xs text-slate-400"
            >
              暂无切片数据
            </div>
            <div
              v-for="chunk in filteredChunks"
              :key="chunk.id"
              class="rounded-xl border border-slate-200/80 bg-slate-50/70 p-3.5 dark:border-slate-800 dark:bg-[#0b0d12]"
            >
              <div class="flex flex-wrap items-center justify-between gap-2 text-[11px]">
                <div class="flex flex-wrap items-center gap-2">
                  <span
                    class="rounded bg-indigo-100 px-1.5 py-0.5 font-mono font-semibold text-indigo-700 dark:bg-indigo-500/20 dark:text-indigo-300"
                  >
                    Chunk #{{ chunk.chunkIndex }}
                  </span>
                  <span v-if="chunk.pageNumber != null" class="font-mono text-slate-500">
                    Page {{ chunk.pageNumber }}
                  </span>
                  <span v-if="chunk.sectionTitle" class="font-medium text-slate-700 dark:text-slate-200">
                    {{ chunk.sectionTitle }}
                  </span>
                </div>
                <span v-if="chunk.tokenEstimate != null" class="font-mono text-slate-400">
                  ~{{ chunk.tokenEstimate }} tokens
                </span>
              </div>
              <p class="mt-2 whitespace-pre-wrap text-xs leading-relaxed text-slate-700 dark:text-slate-300">
                {{ chunk.content }}
              </p>
            </div>
          </div>
        </div>
      </div>
    </template>
  </div>
</template>

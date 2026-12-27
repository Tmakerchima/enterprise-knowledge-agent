// 引入 Pinia 仓库工具、Vue 响应式计算、文档接口、类型定义和幂等键生成器
import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { documentsApi } from '@/api/endpoints'
import type { AccessLevel, DocumentChunk, DocumentItem, DocumentStatus } from '@/types/api'
import { generateIdempotencyKey } from '@/utils/format'

// 这四个状态代表文档还在后端“流水线”里忙着处理，需要定时刷新进度
const PROCESSING_STATES: ReadonlySet<DocumentStatus> = new Set([
  'PENDING',
  'PARSING',
  'CHUNKING',
  'EMBEDDING'
])

// 定义“图书管理员”仓库：管企业文档列表、上传、自动盯进度、看切片和删除
export const useDocumentsStore = defineStore('documents', () => {
  // 当前拉下来的全部企业文档清单
  const documents = ref<DocumentItem[]>([])
  // 文档列表是不是正在加载中
  const loading = ref(false)
  // 当前是不是正在往后端上传新文件
  const uploading = ref(false)
  // 最近一次文档操作出错时的中文报错信息
  const error = ref<string | null>(null)

  // 当前点开查看切片详情的那篇文档
  const selectedDocument = ref<DocumentItem | null>(null)
  // 当前选中文档拆出来的知识卡片（切片）列表
  const chunks = ref<DocumentChunk[]>([])
  // 切片列表是不是正在加载中
  const chunksLoading = ref(false)
  // 记住当前筛选的是哪家公司，方便定时刷新时保持同一范围
  const activeWorkspaceId = ref<string | undefined>(undefined)

  // 定时刷新进度的“小闹钟”句柄（没在刷新时为 null）
  let pollTimer: ReturnType<typeof setInterval> | null = null

  // 自动判断：列表里还有没有正在解析、分块或向量化的文档
  const hasProcessingDocuments = computed(() =>
    documents.value.some((d) => PROCESSING_STATES.has(d.status))
  )

  // 自动统计文档总数、就绪数、处理中、失败数和总知识切片数
  const stats = computed(() => {
    // 初始化各项计数器
    let ready = 0
    let processing = 0
    let failed = 0
    let totalChunks = 0
    // 挨篇翻看文档，把数量加进对应的篮子里
    for (const doc of documents.value) {
      // 已就绪就记到 ready
      if (doc.status === 'READY') ready++
      // 失败就记到 failed
      else if (doc.status === 'FAILED') failed++
      // 其余都算正在流水线处理中
      else processing++
      // 累加每篇文档切出的知识卡片数
      totalChunks += doc.chunkCount || 0
    }
    // 把打包好的统计结果交给页面展示
    return {
      total: documents.value.length,
      ready,
      processing,
      failed,
      totalChunks
    }
  })

  // 聪明地开关自动刷新：有文档还在处理就每 2.5 秒查一次，全搞定就立刻关闹钟省电
  function syncPolling() {
    // 只要还有处理中的文档且闹钟没开，就启动定时静默刷新
    if (hasProcessingDocuments.value && !pollTimer) {
      // 每隔 2.5 秒悄悄拉一次文档最新状态
      pollTimer = setInterval(() => {
        // 静默拉取，不闪烁大加载动画
        void fetchDocuments({ silent: true, workspaceId: activeWorkspaceId.value })
      }, 2500)
    // 如果所有文档都处理完了，就把还在跑的闹钟关掉
    } else if (!hasProcessingDocuments.value && pollTimer) {
      // 停止轮询定时器
      stopPolling()
    }
  }

  // 彻底关闭文档状态轮询闹钟
  function stopPolling() {
    // 只有闹钟确实开着时才清理
    if (pollTimer) {
      // 取消定时任务
      clearInterval(pollTimer)
      // 清空句柄引用
      pollTimer = null
    }
  }

  // 从后端拉取文档列表（支持静默刷新和按公司筛选）
  async function fetchDocuments(options: { silent?: boolean; workspaceId?: string } = {}) {
    // 非静默刷新时显示加载中动画
    if (!options.silent) loading.value = true
    // 先清掉上一次的报错信息
    error.value = null
    // 记住这次拉取的公司范围，供后续自动轮询沿用
    activeWorkspaceId.value = options.workspaceId || undefined
    // 调用后端文档列表接口
    try {
      // 把拿到的文档列表装进响应式数组
      documents.value = await documentsApi.list(
        options.workspaceId ? { workspaceId: options.workspaceId } : undefined
      )
      // 根据最新文档状态决定要不要开或关轮询闹钟
      syncPolling()
      // 返回最新文档列表
      return documents.value
    } catch (err) {
      // 把错误原因记下来，方便页面提示用户
      error.value = err instanceof Error ? err.message : '加载文档列表失败'
      // 继续往外抛，让页面决定要不要弹错误气泡
      throw err
    } finally {
      // 非静默模式下最后关闭加载动画
      if (!options.silent) loading.value = false
    }
  }

  // 上传一份新文档到知识库，并自动带上防手抖重复提交的幂等键
  async function uploadDocument(params: {
    file: File
    title?: string
    category?: string
    accessLevel: AccessLevel
    targetWorkspaceId?: string
  }) {
    // 标记正在上传，防止重复点击
    uploading.value = true
    // 清空旧错误
    error.value = null
    // 发起文件上传请求
    try {
      // 附上随机幂等键后上传文件
      const created = await documentsApi.upload({
        ...params,
        idempotencyKey: generateIdempotencyKey('doc-upload')
      })
      // 看看列表里是不是已经有一模一样的文档（文件指纹去重命中）
      const existingIdx = documents.value.findIndex((d) => d.id === created.id)
      // 已经存在就直接原地更新，不存在就插到列表最前面
      if (existingIdx >= 0) {
        // 原地替换为最新记录
        documents.value[existingIdx] = created
      } else {
        // 放到最顶部让用户一眼看到
        documents.value.unshift(created)
      }
      // 刚上传的文档通常在处理中，启动自动轮询盯进度
      syncPolling()
      // 返回刚创建或复用的文档记录
      return created
    } catch (err) {
      // 记录上传失败的原因
      error.value = err instanceof Error ? err.message : '文档上传失败'
      // 把错误抛给页面弹提示
      throw err
    } finally {
      // 结束上传中状态
      uploading.value = false
    }
  }

  // 让解析失败的文档重新排队处理一遍
  async function retryDocument(id: string) {
    // 请求后端重启该文档的解析流水线
    const updated = await documentsApi.retry(id)
    // 在列表里找到这篇文档并替换成最新状态
    const idx = documents.value.findIndex((d) => d.id === id)
    // 找到就更新状态
    if (idx >= 0) {
      // 写回更新后的文档对象
      documents.value[idx] = updated
    }
    // 重新开始盯它的处理进度
    syncPolling()
    // 返回更新后的文档
    return updated
  }

  // 删除一篇文档，并顺手把页面列表和切片预览一起清理掉
  async function deleteDocument(id: string) {
    // 通知后端删掉这篇文档和所有向量切片
    await documentsApi.remove(id)
    // 从前端列表里把这篇文档踢出去
    documents.value = documents.value.filter((d) => d.id !== id)
    // 如果刚好正开着这篇文档的切片抽屉，也一并关掉清空
    if (selectedDocument.value?.id === id) {
      // 清空当前选中文档
      selectedDocument.value = null
      // 清空切片列表
      chunks.value = []
    }
    // 检查剩余文档是否还需要继续轮询
    syncPolling()
  }

  // 点开某篇文档，向后端拉取它切出来的所有知识卡片（切片）
  async function loadChunks(doc: DocumentItem) {
    // 记住正在查看哪篇文档
    selectedDocument.value = doc
    // 打开切片区域加载动画
    chunksLoading.value = true
    // 先把上一篇文档的切片清空，避免串台
    chunks.value = []
    // 拉取目标文档的切片列表
    try {
      // 写入拿到的切片数组
      chunks.value = await documentsApi.getChunks(doc.id)
      // 返回切片数组
      return chunks.value
    } finally {
      // 关闭切片加载动画
      chunksLoading.value = false
    }
  }

  // 关闭切片查看弹窗并清空临时切片数据
  function closeChunksModal() {
    // 取消选中文档
    selectedDocument.value = null
    // 清空切片数组释放内存
    chunks.value = []
  }

  // 退出登录或切换账号时彻底重置文档仓库，关掉闹钟并倒空所有旧数据
  function reset() {
    // 先停掉后台轮询，避免登出后还偷偷发请求
    stopPolling()
    // 清空文档列表
    documents.value = []
    // 清空选中的文档
    selectedDocument.value = null
    // 清空切片数据
    chunks.value = []
    // 清空筛选的公司编号
    activeWorkspaceId.value = undefined
    // 清空错误提示
    error.value = null
    // 重置所有加载标记
    loading.value = false
    uploading.value = false
    chunksLoading.value = false
  }

  // 把文档状态、统计数据和全部操作方法暴露给各个页面使用
  return {
    documents,
    loading,
    uploading,
    error,
    selectedDocument,
    chunks,
    chunksLoading,
    hasProcessingDocuments,
    stats,
    fetchDocuments,
    uploadDocument,
    retryDocument,
    deleteDocument,
    loadChunks,
    closeChunksModal,
    stopPolling,
    reset
  }
})

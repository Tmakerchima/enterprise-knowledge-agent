import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { documentsApi } from '@/api/endpoints'
import type { AccessLevel, DocumentChunk, DocumentItem, DocumentStatus } from '@/types/api'
import { generateIdempotencyKey } from '@/utils/format'

const PROCESSING_STATES: ReadonlySet<DocumentStatus> = new Set([
  'PENDING',
  'PARSING',
  'CHUNKING',
  'EMBEDDING'
])

export const useDocumentsStore = defineStore('documents', () => {
  const documents = ref<DocumentItem[]>([])
  const loading = ref(false)
  const uploading = ref(false)
  const error = ref<string | null>(null)

  const selectedDocument = ref<DocumentItem | null>(null)
  const chunks = ref<DocumentChunk[]>([])
  const chunksLoading = ref(false)
  const activeWorkspaceId = ref<string | undefined>(undefined)

  let pollTimer: ReturnType<typeof setInterval> | null = null

  const hasProcessingDocuments = computed(() =>
    documents.value.some((d) => PROCESSING_STATES.has(d.status))
  )

  const stats = computed(() => {
    let ready = 0
    let processing = 0
    let failed = 0
    let totalChunks = 0
    for (const doc of documents.value) {
      if (doc.status === 'READY') ready++
      else if (doc.status === 'FAILED') failed++
      else processing++
      totalChunks += doc.chunkCount || 0
    }
    return {
      total: documents.value.length,
      ready,
      processing,
      failed,
      totalChunks
    }
  })

  function syncPolling() {
    if (hasProcessingDocuments.value && !pollTimer) {
      pollTimer = setInterval(() => {
        void fetchDocuments({ silent: true, workspaceId: activeWorkspaceId.value })
      }, 2500)
    } else if (!hasProcessingDocuments.value && pollTimer) {
      stopPolling()
    }
  }

  function stopPolling() {
    if (pollTimer) {
      clearInterval(pollTimer)
      pollTimer = null
    }
  }

  async function fetchDocuments(options: { silent?: boolean; workspaceId?: string } = {}) {
    if (!options.silent) loading.value = true
    error.value = null
    activeWorkspaceId.value = options.workspaceId || undefined
    try {
      documents.value = await documentsApi.list(
        options.workspaceId ? { workspaceId: options.workspaceId } : undefined
      )
      syncPolling()
      return documents.value
    } catch (err) {
      error.value = err instanceof Error ? err.message : '加载文档列表失败'
      throw err
    } finally {
      if (!options.silent) loading.value = false
    }
  }

  async function uploadDocument(params: {
    file: File
    title?: string
    category?: string
    accessLevel: AccessLevel
    targetWorkspaceId?: string
  }) {
    uploading.value = true
    error.value = null
    try {
      const created = await documentsApi.upload({
        ...params,
        idempotencyKey: generateIdempotencyKey('doc-upload')
      })
      const existingIdx = documents.value.findIndex((d) => d.id === created.id)
      if (existingIdx >= 0) {
        documents.value[existingIdx] = created
      } else {
        documents.value.unshift(created)
      }
      syncPolling()
      return created
    } catch (err) {
      error.value = err instanceof Error ? err.message : '文档上传失败'
      throw err
    } finally {
      uploading.value = false
    }
  }

  async function retryDocument(id: string) {
    const updated = await documentsApi.retry(id)
    const idx = documents.value.findIndex((d) => d.id === id)
    if (idx >= 0) {
      documents.value[idx] = updated
    }
    syncPolling()
    return updated
  }

  async function deleteDocument(id: string) {
    await documentsApi.remove(id)
    documents.value = documents.value.filter((d) => d.id !== id)
    if (selectedDocument.value?.id === id) {
      selectedDocument.value = null
      chunks.value = []
    }
    syncPolling()
  }

  async function loadChunks(doc: DocumentItem) {
    selectedDocument.value = doc
    chunksLoading.value = true
    chunks.value = []
    try {
      chunks.value = await documentsApi.getChunks(doc.id)
      return chunks.value
    } finally {
      chunksLoading.value = false
    }
  }

  function closeChunksModal() {
    selectedDocument.value = null
    chunks.value = []
  }

  function reset() {
    stopPolling()
    documents.value = []
    selectedDocument.value = null
    chunks.value = []
    activeWorkspaceId.value = undefined
    error.value = null
    loading.value = false
    uploading.value = false
    chunksLoading.value = false
  }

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

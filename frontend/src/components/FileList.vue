<template>
  <div class="file-list">
    <div class="toolbar">
      <h2>文件列表</h2>
      <button class="btn-primary" @click="emit('upload')">+ 新增文件</button>
    </div>

    <div v-if="loading" class="status loading">
      <span class="spinner"></span> 加载中...
    </div>
    <div v-else-if="error" class="status error">{{ error }}</div>
    <div v-else-if="files.length === 0" class="empty">
      <div class="empty-icon">📂</div>
      <p>还没有上传文件</p>
      <p class="hint">点击「新增文件」开始使用</p>
    </div>
    <div v-else class="table-wrapper">
      <table>
        <thead>
          <tr>
            <th>文件名</th>
            <th>工作表</th>
            <th>数据规模</th>
            <th>上传时间</th>
            <th>操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="file in files" :key="file.fileId">
            <td class="name-cell" :title="file.originalName">{{ file.originalName }}</td>
            <td>{{ file.sheetName }}</td>
            <td>
              <span v-if="file.rowCount != null && file.colCount != null">
                {{ file.rowCount }} 行 × {{ file.colCount }} 列
                <span v-if="file.status === 'UPDATING'" class="tag-updating">更新中</span>
              </span>
              <span v-else class="indexing">索引中…</span>
            </td>
            <td class="time-cell">{{ file.createTime }}</td>
            <td class="action-cell">
              <button class="btn-icon" title="查看详情" @click="emit('detail', file.fileId)">🔍</button>
              <button class="btn-icon" title="对话沟通" @click="emit('chat', file.fileId)">💬</button>
              <button
                class="btn-icon btn-update"
                title="更新文件"
                :disabled="file.status === 'UPDATING' || updatingId === file.fileId"
                @click="onUpdate(file)"
              >↑</button>
              <button
                class="btn-icon btn-danger"
                title="删除"
                :disabled="deletingId === file.fileId"
                @click="onDelete(file)"
              >🗑️</button>
            </td>
          </tr>
        </tbody>
      </table>
    </div>

    <!-- Hidden file input for update — triggers OS file picker -->
    <input
      ref="updateInput"
      type="file"
      accept=".xlsx,.xls"
      hidden
      @change="onUpdateFileSelected"
    />
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { deleteFile, getFileStatus, listFiles, updateFile, type FileRecord } from '../api/tablerag'

const emit = defineEmits<{
  upload: []
  chat: [fileId: string]
  detail: [fileId: string]
}>()

const files = ref<FileRecord[]>([])
const loading = ref(false)
const error = ref('')
const deletingId = ref<string | null>(null)
const updatingId = ref<string | null>(null)
const pendingUpdateFileId = ref<string | null>(null)
const updateInput = ref<HTMLInputElement | null>(null)

async function loadFiles() {
  loading.value = true
  error.value = ''
  try {
    files.value = await listFiles()
  } catch (e: any) {
    error.value = e.message ?? '加载失败'
  } finally {
    loading.value = false
  }
}

async function onDelete(file: FileRecord) {
  if (!confirm(`确认删除「${file.originalName}」？此操作不可撤销。`)) {
    return
  }
  deletingId.value = file.fileId
  try {
    await deleteFile(file.fileId)
    await loadFiles()
  } catch (e: any) {
    alert(`删除失败：${e.message}`)
  } finally {
    deletingId.value = null
  }
}

function onUpdate(file: FileRecord) {
  pendingUpdateFileId.value = file.fileId
  updateInput.value?.click()
}

async function onUpdateFileSelected(e: Event) {
  const newFile = (e.target as HTMLInputElement).files?.[0]
  // Reset input so the same file can be selected again next time
  if (updateInput.value) updateInput.value.value = ''

  if (!newFile || !pendingUpdateFileId.value) return

  const extOk = /\.(xlsx|xls)$/i.test(newFile.name)
  const mimeOk = newFile.type === 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'
    || newFile.type === 'application/vnd.ms-excel'
    || newFile.type === ''   // some OS report empty MIME for xlsx
  if (!extOk || (!mimeOk && newFile.type !== '')) {
    alert('只支持 .xlsx 和 .xls 文件')
    pendingUpdateFileId.value = null
    return
  }

  const fileId = pendingUpdateFileId.value
  pendingUpdateFileId.value = null
  updatingId.value = fileId

  try {
    await updateFile(fileId, newFile)
    await loadFiles()
    pollStatus(fileId)
  } catch (e: any) {
    alert(`更新失败：${e.message}`)
    updatingId.value = null
  }
}

/** Polls every 2 s until status returns ACTIVE (update done or rolled back). */
function pollStatus(fileId: string) {
  const MAX_WAIT_MS = 5 * 60 * 1000
  const start = Date.now()

  const timer = setInterval(async () => {
    if (Date.now() - start > MAX_WAIT_MS) {
      clearInterval(timer)
      updatingId.value = null
      return
    }
    try {
      const status = await getFileStatus(fileId)
      if (status === 'ACTIVE') {
        // Update complete (or rolled back) — refresh list to show new version info
        clearInterval(timer)
        updatingId.value = null
        await loadFiles()
      }
      // Still UPDATING — keep polling
    } catch {
      // Transient network error — keep polling
    }
  }, 2000)
}

onMounted(loadFiles)
defineExpose({ loadFiles })
</script>

<style scoped>
.file-list {
  padding: 24px;
  background: #fff;
  border-radius: 12px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.08);
  height: 100%;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

h2 {
  font-size: 1.1rem;
  color: #333;
  margin: 0;
}

.btn-primary {
  background: #4f8ef7;
  color: #fff;
  border: none;
  padding: 8px 16px;
  border-radius: 8px;
  cursor: pointer;
  font-size: 0.9rem;
  font-weight: 500;
  transition: background 0.2s;
}

.btn-primary:hover {
  background: #3a7ae0;
}

.status {
  padding: 10px 14px;
  border-radius: 8px;
  font-size: 0.9rem;
}

.loading {
  background: #eff6ff;
  color: #3b82f6;
  display: flex;
  align-items: center;
  gap: 8px;
}

.error {
  background: #fef2f2;
  color: #ef4444;
}

.spinner {
  width: 16px;
  height: 16px;
  border: 2px solid #93c5fd;
  border-top-color: #3b82f6;
  border-radius: 50%;
  animation: spin 0.7s linear infinite;
}

@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}

.empty {
  text-align: center;
  padding: 60px 20px;
  color: #999;
}

.empty-icon {
  font-size: 3rem;
  margin-bottom: 12px;
}

.hint {
  font-size: 0.85rem;
  margin-top: 6px;
}

.table-wrapper {
  overflow-x: auto;
  flex: 1;
}

table {
  width: 100%;
  border-collapse: collapse;
  font-size: 0.9rem;
}

th {
  background: #f8f8f8;
  padding: 10px 12px;
  text-align: left;
  color: #555;
  font-weight: 500;
  white-space: nowrap;
}

td {
  padding: 10px 12px;
  border-top: 1px solid #f0f0f0;
  vertical-align: middle;
}

tr:hover td {
  background: #fafafa;
}

.name-cell {
  max-width: 240px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-weight: 500;
}

.time-cell {
  color: #777;
  font-size: 0.85rem;
  white-space: nowrap;
}

.indexing {
  color: #f59e0b;
  font-size: 0.82rem;
}

.tag-updating {
  display: inline-block;
  margin-left: 6px;
  padding: 1px 6px;
  background: #fef3c7;
  color: #92400e;
  border-radius: 4px;
  font-size: 0.75rem;
  font-weight: 500;
  vertical-align: middle;
}

.action-cell {
  white-space: nowrap;
  display: flex;
  gap: 4px;
}

.btn-icon {
  background: none;
  border: 1px solid #e5e7eb;
  border-radius: 6px;
  padding: 4px 8px;
  cursor: pointer;
  font-size: 1rem;
  transition: background 0.15s, border-color 0.15s;
}

.btn-icon:hover {
  background: #f3f4f6;
  border-color: #d1d5db;
}

.btn-icon.btn-update:hover {
  background: #eff6ff;
  border-color: #93c5fd;
}

.btn-icon.btn-danger:hover {
  background: #fef2f2;
  border-color: #fca5a5;
}

.btn-icon:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}
</style>

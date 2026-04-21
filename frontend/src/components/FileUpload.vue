<template>
  <div class="upload-panel">
    <h2>上传 Excel 文件</h2>

    <div
      class="drop-zone"
      :class="{ dragging, uploaded: !!fileInfo }"
      @dragover.prevent="dragging = true"
      @dragleave="dragging = false"
      @drop.prevent="onDrop"
      @click="fileInput?.click()"
    >
      <input
        ref="fileInput"
        type="file"
        accept=".xlsx,.xls"
        hidden
        @change="onFileChange"
      />
      <template v-if="!fileInfo">
        <div class="drop-icon">📊</div>
        <p>拖拽 Excel 文件到此处，或点击选择</p>
        <p class="hint">支持 .xlsx / .xls，最大 50MB</p>
      </template>
      <template v-else>
        <div class="drop-icon">✅</div>
        <p class="filename">{{ fileInfo.originalName }}</p>
        <p class="hint">{{ fileInfo.rowCount }} 行 × {{ fileInfo.colCount }} 列 | {{ fileInfo.sheetName }}</p>
      </template>
    </div>

    <div v-if="loading" class="status loading">
      <span class="spinner"></span> 正在解析并建立索引...
    </div>
    <div v-if="errorMsg" class="status error">{{ errorMsg }}</div>

    <!-- Column info table -->
    <div v-if="fileInfo && fileInfo.columns.length" class="columns-table">
      <h3>列信息</h3>
      <table>
        <thead>
          <tr>
            <th>列名</th>
            <th>类型</th>
            <th>样例 / 范围</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="col in fileInfo.columns" :key="col.name">
            <td>{{ col.name }}</td>
            <td><span :class="'badge badge-' + col.kind">{{ col.kind }}</span></td>
            <td class="sample">
              <template v-if="col.kind === 'numeric' || col.kind === 'datetime'">
                {{ col.min }} ~ {{ col.max }}
              </template>
              <template v-else-if="col.topValues">
                {{ col.topValues.join(' / ') }}
              </template>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { uploadFile, type UploadResponse } from '../api/tablerag'

const emit = defineEmits<{
  uploaded: [fileId: string]
}>()

const fileInput = ref<HTMLInputElement>()
const dragging = ref(false)
const loading = ref(false)
const errorMsg = ref('')
const fileInfo = ref<UploadResponse | null>(null)

const VALID_MIME_TYPES = [
  'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
  'application/vnd.ms-excel',
]

async function handleFile(file: File) {
  const extOk = /\.(xlsx|xls)$/i.test(file.name)
  const mimeOk = VALID_MIME_TYPES.includes(file.type) || file.type === ''
  if (!extOk || !mimeOk) {
    errorMsg.value = '只支持 .xlsx 和 .xls 文件'
    return
  }
  loading.value = true
  errorMsg.value = ''
  try {
    const result = await uploadFile(file)
    fileInfo.value = result
    emit('uploaded', result.fileId)
  } catch (e: any) {
    errorMsg.value = e.message ?? '上传失败'
  } finally {
    loading.value = false
  }
}

function onDrop(e: DragEvent) {
  dragging.value = false
  const file = e.dataTransfer?.files[0]
  if (file) handleFile(file)
}

function onFileChange(e: Event) {
  const file = (e.target as HTMLInputElement).files?.[0]
  if (file) handleFile(file)
}
</script>

<style scoped>
.upload-panel {
  padding: 24px;
  background: #fff;
  border-radius: 12px;
  box-shadow: 0 2px 8px rgba(0,0,0,.08);
}

h2 { font-size: 1.1rem; margin-bottom: 16px; color: #333; }
h3 { font-size: 0.95rem; margin-bottom: 10px; color: #555; }

.drop-zone {
  border: 2px dashed #d0d0d0;
  border-radius: 10px;
  padding: 32px 20px;
  text-align: center;
  cursor: pointer;
  transition: border-color .2s, background .2s;
  user-select: none;
}
.drop-zone:hover, .drop-zone.dragging {
  border-color: #4f8ef7;
  background: #f0f6ff;
}
.drop-zone.uploaded {
  border-color: #22c55e;
  background: #f0fdf4;
}

.drop-icon { font-size: 2.5rem; margin-bottom: 10px; }
.filename { font-weight: 600; color: #1a1a1a; }
.hint { font-size: 0.82rem; color: #999; margin-top: 4px; }

.status { margin-top: 12px; padding: 10px 14px; border-radius: 8px; font-size: 0.9rem; }
.loading { background: #eff6ff; color: #3b82f6; display: flex; align-items: center; gap: 8px; }
.error { background: #fef2f2; color: #ef4444; }

.spinner {
  width: 16px; height: 16px;
  border: 2px solid #93c5fd;
  border-top-color: #3b82f6;
  border-radius: 50%;
  animation: spin .7s linear infinite;
}
@keyframes spin { to { transform: rotate(360deg) } }

.columns-table { margin-top: 20px; }
table { width: 100%; border-collapse: collapse; font-size: 0.88rem; }
th { background: #f8f8f8; padding: 8px 10px; text-align: left; color: #666; font-weight: 500; }
td { padding: 7px 10px; border-top: 1px solid #f0f0f0; }
.sample { color: #777; font-size: 0.83rem; }

.badge {
  display: inline-block; padding: 2px 8px; border-radius: 4px;
  font-size: 0.75rem; font-weight: 600;
}
.badge-numeric  { background: #dbeafe; color: #1d4ed8; }
.badge-datetime { background: #fef9c3; color: #854d0e; }
.badge-categorical { background: #dcfce7; color: #166534; }
.badge-text     { background: #f1f5f9; color: #475569; }
</style>

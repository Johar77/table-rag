<template>
  <div class="file-detail">
    <div v-if="loading" class="status loading">
      <span class="spinner"></span> 加载中...
    </div>
    <div v-else-if="error" class="status error">{{ error }}</div>
    <template v-else-if="detail">
      <!-- File info -->
      <div class="info-card">
        <div class="info-item">
          <span class="label">文件名</span>
          <span class="value">{{ detail.originalName }}</span>
        </div>
        <div class="info-item">
          <span class="label">工作表</span>
          <span class="value">{{ detail.sheetName }}</span>
        </div>
        <div class="info-item">
          <span class="label">数据规模</span>
          <span class="value">{{ detail.rowCount }} 行 × {{ detail.colCount }} 列</span>
        </div>
      </div>

      <!-- Column info -->
      <section v-if="detail.columns.length" class="section">
        <h3>列信息</h3>
        <table class="col-table">
          <thead>
            <tr>
              <th>列名</th>
              <th>类型</th>
              <th>样例 / 范围</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="col in detail.columns" :key="col.name">
              <td>{{ col.name }}</td>
              <td><span :class="'badge badge-' + col.kind">{{ col.kind }}</span></td>
              <td class="sample">
                <template v-if="col.kind === 'numeric' || col.kind === 'datetime'">
                  {{ col.min }} ~ {{ col.max }}
                </template>
                <template v-else-if="col.topValues && col.topValues.length">
                  {{ col.topValues.join(' / ') }}
                </template>
              </td>
            </tr>
          </tbody>
        </table>
      </section>

      <!-- Data preview -->
      <section v-if="detail.rows.length" class="section">
        <h3>数据预览（前 {{ detail.rows.length }} 行）</h3>
        <div class="data-scroll">
          <table class="data-table">
            <thead>
              <tr>
                <th v-for="col in detail.columns" :key="col.name">{{ col.name }}</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="(row, i) in detail.rows" :key="i">
                <td v-for="col in detail.columns" :key="col.name">{{ row[col.name] }}</td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>
      <div v-else class="empty">暂无数据行</div>
    </template>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { getFileDetail, type FileDetailResponse } from '../api/tablerag'

const props = defineProps<{ fileId: string }>()

const detail = ref<FileDetailResponse | null>(null)
const loading = ref(false)
const error = ref('')

onMounted(async () => {
  loading.value = true
  error.value = ''
  try {
    detail.value = await getFileDetail(props.fileId)
  } catch (e: any) {
    error.value = e.message ?? '加载失败'
  } finally {
    loading.value = false
  }
})
</script>

<style scoped>
.file-detail {
  padding: 24px;
  display: flex;
  flex-direction: column;
  gap: 20px;
  height: 100%;
  overflow-y: auto;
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

.info-card {
  display: flex;
  gap: 24px;
  background: #f8fafc;
  border-radius: 10px;
  padding: 16px 20px;
  flex-wrap: wrap;
}

.info-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.label {
  font-size: 0.78rem;
  color: #888;
  text-transform: uppercase;
  letter-spacing: 0.5px;
}

.value {
  font-size: 0.95rem;
  font-weight: 500;
  color: #1a1a1a;
}

.section h3 {
  font-size: 0.95rem;
  color: #555;
  margin-bottom: 10px;
}

.col-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 0.88rem;
}

.col-table th {
  background: #f8f8f8;
  padding: 8px 10px;
  text-align: left;
  color: #666;
  font-weight: 500;
}

.col-table td {
  padding: 7px 10px;
  border-top: 1px solid #f0f0f0;
}

.sample {
  color: #777;
  font-size: 0.83rem;
}

.badge {
  display: inline-block;
  padding: 2px 8px;
  border-radius: 4px;
  font-size: 0.75rem;
  font-weight: 600;
}

.badge-numeric {
  background: #dbeafe;
  color: #1d4ed8;
}

.badge-datetime {
  background: #fef9c3;
  color: #854d0e;
}

.badge-categorical {
  background: #dcfce7;
  color: #166534;
}

.badge-text {
  background: #f1f5f9;
  color: #475569;
}

.data-scroll {
  overflow-x: auto;
  border: 1px solid #e5e7eb;
  border-radius: 8px;
}

.data-table {
  border-collapse: collapse;
  font-size: 0.83rem;
  min-width: 100%;
}

.data-table th {
  background: #f8f8f8;
  padding: 8px 12px;
  text-align: left;
  color: #555;
  font-weight: 500;
  white-space: nowrap;
  border-bottom: 1px solid #e5e7eb;
}

.data-table td {
  padding: 7px 12px;
  border-bottom: 1px solid #f0f0f0;
  white-space: nowrap;
  max-width: 200px;
  overflow: hidden;
  text-overflow: ellipsis;
}

.data-table tr:last-child td {
  border-bottom: none;
}

.empty {
  color: #aaa;
  text-align: center;
  padding: 20px;
}
</style>

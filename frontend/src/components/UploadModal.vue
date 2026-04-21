<template>
  <Teleport to="body">
    <div v-if="visible" class="modal-backdrop" @click.self="emit('close')">
      <div class="modal-card">
        <div class="modal-header">
          <span>上传 Excel 文件</span>
          <button class="close-btn" @click="emit('close')">✕</button>
        </div>
        <div class="modal-body">
          <FileUpload @uploaded="onUploaded" />
        </div>
      </div>
    </div>
  </Teleport>
</template>

<script setup lang="ts">
import FileUpload from './FileUpload.vue'

defineProps<{ visible: boolean }>()

const emit = defineEmits<{
  close: []
  uploaded: [fileId: string]
}>()

function onUploaded(fileId: string) {
  emit('uploaded', fileId)
  emit('close')
}
</script>

<style scoped>
.modal-backdrop {
  position: fixed;
  inset: 0;
  background: rgba(0, 0, 0, 0.45);
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 1000;
}

.modal-card {
  background: #fff;
  border-radius: 14px;
  width: 560px;
  max-width: calc(100vw - 32px);
  max-height: calc(100vh - 64px);
  overflow-y: auto;
  box-shadow: 0 8px 32px rgba(0, 0, 0, 0.18);
}

.modal-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 16px 20px;
  border-bottom: 1px solid #f0f0f0;
  font-weight: 600;
  font-size: 1rem;
  color: #333;
}

.close-btn {
  background: none;
  border: none;
  font-size: 1rem;
  color: #888;
  cursor: pointer;
  padding: 4px 8px;
  border-radius: 4px;
  transition: background 0.15s;
}

.close-btn:hover {
  background: #f3f4f6;
  color: #333;
}

.modal-body {
  padding: 0;
}

/* Remove the card shadow from FileUpload inside the modal */
.modal-body :deep(.upload-panel) {
  box-shadow: none;
  border-radius: 0 0 14px 14px;
}
</style>

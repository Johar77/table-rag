<template>
  <div class="app">
    <header class="header">
      <div class="header-left">
        <button v-if="currentView !== 'list'" class="back-btn" @click="goBack">← 返回</button>
        <div class="logo">TableRAG</div>
        <div class="subtitle">{{ viewTitle }}</div>
      </div>
    </header>

    <main class="main">
      <!-- File list (main page) -->
      <FileList
        v-if="currentView === 'list'"
        ref="fileListRef"
        @upload="showUploadModal = true"
        @chat="onChat"
        @detail="onDetail"
      />

      <!-- Chat view -->
      <div v-else-if="currentView === 'chat'" class="view-container">
        <ChatBox :file-id="selectedFileId" />
      </div>

      <!-- Detail view -->
      <div v-else-if="currentView === 'detail'" class="view-container">
        <FileDetail v-if="selectedFileId" :file-id="selectedFileId" />
      </div>
    </main>

    <!-- Upload modal -->
    <UploadModal
      :visible="showUploadModal"
      @close="showUploadModal = false"
      @uploaded="onUploaded"
    />
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import ChatBox from './components/ChatBox.vue'
import FileDetail from './components/FileDetail.vue'
import FileList from './components/FileList.vue'
import UploadModal from './components/UploadModal.vue'

type View = 'list' | 'chat' | 'detail'

const currentView = ref<View>('list')
const selectedFileId = ref<string | null>(null)
const showUploadModal = ref(false)
const fileListRef = ref<InstanceType<typeof FileList> | null>(null)

const viewTitle = computed(() => {
  if (currentView.value === 'chat') {
    return 'Excel 智能问答'
  }
  if (currentView.value === 'detail') {
    return '文件详情'
  }
  return 'Excel 智能问答'
})

function goBack() {
  currentView.value = 'list'
  selectedFileId.value = null
}

function onChat(fileId: string) {
  selectedFileId.value = fileId
  currentView.value = 'chat'
}

function onDetail(fileId: string) {
  selectedFileId.value = fileId
  currentView.value = 'detail'
}

function onUploaded(fileId: string) {
  showUploadModal.value = false
  // Refresh list so new file appears immediately
  fileListRef.value?.loadFiles()
  // Optionally jump to chat for the newly uploaded file
  selectedFileId.value = fileId
}
</script>

<style scoped>
.app {
  display: flex;
  flex-direction: column;
  min-height: 100vh;
}

.header {
  background: #1e293b;
  color: #fff;
  padding: 12px 24px;
  display: flex;
  align-items: center;
}

.header-left {
  display: flex;
  align-items: center;
  gap: 12px;
}

.back-btn {
  background: rgba(255, 255, 255, 0.12);
  border: none;
  color: #cbd5e1;
  padding: 5px 12px;
  border-radius: 6px;
  cursor: pointer;
  font-size: 0.85rem;
  transition: background 0.15s;
}

.back-btn:hover {
  background: rgba(255, 255, 255, 0.2);
  color: #fff;
}

.logo {
  font-size: 1.2rem;
  font-weight: 700;
  letter-spacing: 0.5px;
}

.subtitle {
  font-size: 0.85rem;
  color: #94a3b8;
}

.main {
  flex: 1;
  padding: 20px;
  max-height: calc(100vh - 52px);
  overflow: hidden;
  display: flex;
  flex-direction: column;
}

.view-container {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
</style>

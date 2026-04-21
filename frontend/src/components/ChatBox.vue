<template>
  <div class="chat-panel">
    <div ref="messagesEl" class="messages">
      <div v-if="!messages.length" class="empty-hint">
        上传文件后，在下方输入问题开始提问 ↓
      </div>

      <div v-for="(msg, i) in messages" :key="i" class="message" :class="msg.role">
        <div class="bubble">
          <div v-if="msg.role === 'user'" class="msg-text">{{ msg.text }}</div>
          <template v-else>
            <div class="msg-text" v-html="renderText(msg.text)"></div>
            <ReasoningSteps :steps="msg.steps ?? []" />
          </template>
        </div>
      </div>

      <!-- Streaming indicator -->
      <div v-if="streaming" class="message assistant">
        <div class="bubble">
          <span class="thinking">思考中<span class="dots">...</span></span>
        </div>
      </div>
    </div>

    <div class="input-row">
      <textarea
        ref="textareaEl"
        v-model="input"
        :disabled="!fileId || streaming"
        :placeholder="fileId ? '输入问题，按 Enter 发送（Shift+Enter 换行）' : '请先上传文件'"
        rows="1"
        @keydown.enter.exact.prevent="send"
        @input="autoResize"
      ></textarea>
      <button
        :disabled="!fileId || streaming || !input.trim()"
        class="send-btn"
        @click="send"
      >发送</button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, nextTick } from 'vue'
import { queryStream, type ReasoningStep } from '../api/tablerag'
import ReasoningSteps from './ReasoningSteps.vue'

const props = defineProps<{ fileId: string | null }>()

interface Message {
  role: 'user' | 'assistant'
  text: string
  steps?: ReasoningStep[]
}

const input = ref('')
const streaming = ref(false)
const messages = ref<Message[]>([])
const messagesEl = ref<HTMLElement>()
const textareaEl = ref<HTMLTextAreaElement>()

function send() {
  const query = input.value.trim()
  if (!query || !props.fileId || streaming.value) return

  input.value = ''
  resetTextarea()

  messages.value.push({ role: 'user', text: query })
  streaming.value = true

  const steps: ReasoningStep[] = []
  const assistantMsg: Message = { role: 'assistant', text: '', steps }
  messages.value.push(assistantMsg)

  scrollToBottom()

  queryStream(props.fileId, query, {
    onStep(step) {
      steps.push(step)
      scrollToBottom()
    },
    onAnswer(answer, _stepCount, _success) {
      assistantMsg.text = answer
      streaming.value = false
      scrollToBottom()
    },
    onError(message) {
      assistantMsg.text = `错误: ${message}`
      streaming.value = false
      scrollToBottom()
    }
  })
}

function renderText(text: string): string {
  // Basic markdown: bold, newlines
  return text
    .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
    .replace(/\*\*(.*?)\*\*/g, '<strong>$1</strong>')
    .replace(/\n/g, '<br>')
}

async function scrollToBottom() {
  await nextTick()
  if (messagesEl.value) {
    messagesEl.value.scrollTop = messagesEl.value.scrollHeight
  }
}

function autoResize(e: Event) {
  const el = e.target as HTMLTextAreaElement
  el.style.height = 'auto'
  el.style.height = Math.min(el.scrollHeight, 120) + 'px'
}

function resetTextarea() {
  if (textareaEl.value) {
    textareaEl.value.style.height = 'auto'
  }
}
</script>

<style scoped>
.chat-panel {
  display: flex;
  flex-direction: column;
  height: 100%;
  background: #fff;
  border-radius: 12px;
  box-shadow: 0 2px 8px rgba(0,0,0,.08);
  overflow: hidden;
}

.messages {
  flex: 1;
  overflow-y: auto;
  padding: 20px 16px;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.empty-hint {
  text-align: center;
  color: #aaa;
  font-size: 0.9rem;
  margin-top: 60px;
}

.message { display: flex; }
.message.user { justify-content: flex-end; }
.message.assistant { justify-content: flex-start; }

.bubble {
  max-width: 80%;
  padding: 10px 14px;
  border-radius: 12px;
  font-size: 0.92rem;
  line-height: 1.6;
}

.message.user .bubble {
  background: #4f8ef7;
  color: #fff;
  border-bottom-right-radius: 4px;
}
.message.assistant .bubble {
  background: #f4f4f5;
  color: #1a1a1a;
  border-bottom-left-radius: 4px;
  max-width: 90%;
}

.thinking { color: #888; font-style: italic; }
.dots { animation: blink 1.2s step-end infinite; }
@keyframes blink { 0%,100% { opacity:1 } 50% { opacity:0 } }

.input-row {
  display: flex;
  gap: 10px;
  padding: 12px 16px;
  border-top: 1px solid #f0f0f0;
  background: #fafafa;
}

textarea {
  flex: 1;
  padding: 9px 12px;
  border: 1px solid #e0e0e0;
  border-radius: 8px;
  resize: none;
  font-size: 0.92rem;
  font-family: inherit;
  outline: none;
  transition: border-color .2s;
  background: #fff;
}
textarea:focus { border-color: #4f8ef7; }
textarea:disabled { background: #f8f8f8; cursor: not-allowed; }

.send-btn {
  padding: 0 20px;
  background: #4f8ef7;
  color: #fff;
  border: none;
  border-radius: 8px;
  font-size: 0.92rem;
  cursor: pointer;
  transition: background .2s;
  white-space: nowrap;
}
.send-btn:hover:not(:disabled) { background: #2563eb; }
.send-btn:disabled { background: #c7d8fd; cursor: not-allowed; }
</style>

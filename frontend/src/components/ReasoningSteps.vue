<template>
  <div v-if="steps.length" class="steps-panel">
    <button class="toggle-btn" @click="expanded = !expanded">
      {{ expanded ? '▲' : '▼' }} 推理过程 ({{ steps.length }} 步)
    </button>

    <div v-if="expanded" class="steps-list">
      <div v-for="(step, i) in steps" :key="i" class="step">
        <div class="step-header" @click="toggleStep(i)">
          <span class="step-num">步骤 {{ i + 1 }}</span>
          <span class="step-toggle">{{ openSteps.has(i) ? '▲' : '▼' }}</span>
        </div>

        <div v-if="openSteps.has(i)" class="step-body">
          <div class="thought-action">
            <pre>{{ step.thoughtAction }}</pre>
          </div>
          <div class="observation">
            <div class="obs-label">执行结果</div>
            <pre>{{ step.observation }}</pre>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, watch } from 'vue'
import type { ReasoningStep } from '../api/tablerag'

const props = defineProps<{ steps: ReasoningStep[] }>()

const expanded = ref(false)
const openSteps = ref<Set<number>>(new Set())

// Auto-expand when new steps arrive
watch(() => props.steps.length, (len) => {
  if (len > 0) expanded.value = true
  openSteps.value.add(len - 1)
})

function toggleStep(i: number) {
  if (openSteps.value.has(i)) openSteps.value.delete(i)
  else openSteps.value.add(i)
}
</script>

<style scoped>
.steps-panel {
  margin-top: 12px;
}

.toggle-btn {
  background: none;
  border: 1px solid #e0e0e0;
  border-radius: 6px;
  padding: 5px 12px;
  font-size: 0.84rem;
  color: #666;
  cursor: pointer;
  width: 100%;
  text-align: left;
}
.toggle-btn:hover { background: #f8f8f8; }

.steps-list { margin-top: 8px; display: flex; flex-direction: column; gap: 6px; }

.step {
  border: 1px solid #e8e8e8;
  border-radius: 8px;
  overflow: hidden;
}

.step-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 8px 12px;
  background: #fafafa;
  cursor: pointer;
  font-size: 0.85rem;
  font-weight: 500;
  color: #444;
  user-select: none;
}
.step-header:hover { background: #f0f0f0; }
.step-num { color: #4f8ef7; }
.step-toggle { color: #999; font-size: 0.75rem; }

.step-body { padding: 10px 12px; }

.thought-action pre {
  white-space: pre-wrap;
  font-size: 0.82rem;
  color: #333;
  background: #f8faff;
  border-left: 3px solid #4f8ef7;
  padding: 8px 10px;
  border-radius: 0 6px 6px 0;
  margin-bottom: 8px;
}

.obs-label {
  font-size: 0.78rem;
  font-weight: 600;
  color: #888;
  margin-bottom: 4px;
}

.observation pre {
  white-space: pre-wrap;
  font-size: 0.82rem;
  color: #333;
  background: #f0fdf4;
  border-left: 3px solid #22c55e;
  padding: 8px 10px;
  border-radius: 0 6px 6px 0;
}
</style>

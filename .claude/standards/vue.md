# Vue 3 编码规范

参考：Vue 3 官方 Style Guide（Priority A/B）、阿里巴巴 Vue 编码规范
自动检查：`npm run lint`（eslint-plugin-vue）
TypeScript 规范见：`typescript.md`

---

## 组件命名

- 组件名始终**多词**：`FileUpload` 不写 `Upload`（防止与原生 HTML 标签冲突）
- 文件名用 **PascalCase**：`FileUpload.vue`、`ChatBox.vue`
- template 中使用 **PascalCase** 自闭合标签：`<FileUpload />`
- 特殊前缀约定：
  | 前缀 | 含义 | 示例 |
  |------|------|------|
  | `The` | 全局唯一，每页只出现一次 | `TheHeader.vue` |
  | `Base` / `App` | 通用基础组件，无业务逻辑 | `BaseButton.vue` |
  | 父组件名 | 紧密耦合的子组件 | `FileUploadPreview.vue` |

---

## 单文件组件结构（SFC）

固定顺序：`<script setup>` → `<template>` → `<style scoped>`

```vue
<script setup lang="ts">
// 1. imports
// 2. props / emits
// 3. composables / inject
// 4. reactive state
// 5. computed
// 6. methods
// 7. lifecycle hooks
// 8. watchers
</script>

<template>
  <!-- 模板内容 -->
</template>

<style scoped>
/* 样式 */
</style>
```

---

## Props 规范

- 必须指定类型，非必须 props 提供默认值：
  ```ts
  const props = withDefaults(
    defineProps<{
      fileId: string
      disabled?: boolean
      maxSize?: number
    }>(),
    { disabled: false, maxSize: 50 }
  )
  ```
- **定义**时用 camelCase：`fileId`
- **template 中传递**时用 kebab-case：`:file-id="id"`
- 不要直接修改 props（用 emit 通知父组件）

---

## Emits 规范

- 必须显式声明 emits，使用 TypeScript 泛型：
  ```ts
  const emit = defineEmits<{
    uploaded: [file: UploadResponse]
    error: [message: string]
  }>()
  ```
- 事件名用 camelCase 定义，template 监听用 kebab-case：`@file-uploaded`
- 避免过多 emit；深层通信考虑 provide/inject 或状态管理

---

## 指令使用规范

**v-for**
- 必须加 `:key`，用稳定唯一 ID，不用 index（排序/过滤后 index 会错位）：
  ```html
  <div v-for="col in columns" :key="col.name">
  ```

**v-if / v-show**
- **禁止** `v-if` 和 `v-for` 在同一元素，用 `<template>` 包裹：
  ```html
  <!-- ✗ -->
  <li v-for="item in list" v-if="item.active">

  <!-- ✓ -->
  <template v-for="item in list" :key="item.id">
    <li v-if="item.active">{{ item.name }}</li>
  </template>
  ```
- `v-show` 用于频繁切换显示/隐藏（保留 DOM）；`v-if` 用于条件渲染（销毁 DOM）

---

## Computed vs Methods

- 有缓存需求（依赖不变就不重算）→ `computed`
- 需要接收参数 → `method`
- 模板中复杂表达式必须提取为 `computed`：
  ```ts
  // ✗ 模板中写
  // {{ columns.filter(c => c.kind === 'numeric').length }}

  // ✓ computed
  const numericCount = computed(
    () => columns.value.filter(c => c.kind === 'numeric').length
  )
  ```

---

## 响应式：ref vs reactive

| 场景 | 推荐 |
|------|------|
| 基本类型、单个值 | `ref` |
| 对象/数组，需要整体替换 | `ref` |
| 复杂对象，不需要整体替换 | `reactive` |
| template 中访问 | `ref`（自动解包，更直观）|

统一优先使用 `ref`，保持一致性。

---

## 组件通信

按复杂度递进选择：
1. **父子**：props down / emit up
2. **跨层级**：`provide` / `inject`（避免 prop drilling）
3. **全局共享**：Pinia store

不要跨层级用 `$parent` / `$refs` 直接操作组件。

---

## Style 规范

- 组件样式必须加 `scoped`，防止污染全局：`<style scoped>`
- 全局样式放 `src/styles/` 目录，组件内不写全局选择器
- 深度选择器用 `:deep()`：`:deep(.el-input__inner)`
- CSS 类名用 kebab-case：`.file-upload-area`
- 避免在组件内写内联 style（动态样式除外）

---

## 性能规范

- 大列表用虚拟滚动（`vue-virtual-scroller`），不渲染全量 DOM
- 纯展示组件加 `defineOptions({ inheritAttrs: false })` + `v-bind="$attrs"`
- 避免在模板中调用高开销函数（每次渲染都会执行），改用 computed
- 异步组件用 `defineAsyncComponent` 懒加载：
  ```ts
  const ReasoningSteps = defineAsyncComponent(
    () => import('./ReasoningSteps.vue')
  )
  ```

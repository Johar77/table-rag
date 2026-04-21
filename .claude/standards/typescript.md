# TypeScript 编码规范

参考：Google TypeScript Style Guide、Airbnb JavaScript Style Guide
自动检查：`npm run lint`（ESLint）、`npm run format`（Prettier）
Vue 规范见：`vue.md`；React 规范见：`react.md`

---

## 命名规范

| 类型 | 风格 | 示例 |
|------|------|------|
| 变量、函数 | lowerCamelCase | `fileId`, `uploadFile()` |
| 常量 | UPPER_SNAKE_CASE | `MAX_FILE_SIZE` |
| 类型、接口、枚举 | UpperCamelCase | `ColumnInfo`, `UploadResponse` |
| 私有属性 | `_` 前缀（类中）| `_cache` |
| CSS 类名 | kebab-case | `.file-upload-area` |

- 事件处理函数用 `handle` 前缀：`handleDrop`, `handleSubmit`
- 布尔变量用 `is/has/can` 前缀：`isLoading`, `hasError`
- 不用缩写（除公认缩写如 `id`, `url`, `api`）

---

## 类型系统

- **禁止** `any`；迫不得已时加注释说明原因并用 `// eslint-disable-next-line`
- 优先用 `interface` 定义对象结构（可扩展、可合并），`type` 用于联合类型 / 工具类型
- public 函数必须显式声明返回类型：`function parse(): ColumnInfo[]`
- 用 `readonly` 修饰不会修改的属性：`readonly fileId: string`
- 非空断言 `!` 谨慎使用；优先用可选链 `?.` 和空值合并 `??`
- 用 `const enum` 定义枚举（避免运行时对象）：
  ```ts
  const enum ColumnKind {
    NUMERIC = 'numeric',
    TEXT = 'text',
  }
  ```
- 类型导入用 `import type`，与值导入分开：
  ```ts
  import type { ColumnInfo } from './tablerag'
  import { uploadFile } from './tablerag'
  ```
- 使用 `unknown` 代替 `any` 作为外部输入的类型，强制做类型收窄后使用

---

## 导入规范

顺序（每组之间空一行）：
1. Node 内置模块
2. 第三方库
3. 项目内绝对路径
4. 相对路径

```ts
import fs from 'fs'

import { ref, computed } from 'vue'

import type { ColumnInfo } from '@/types'

import { uploadFile } from './tablerag'
```

- 禁止 `import * as xxx`（难以 tree-shake）
- 禁止循环依赖

---

## 异步规范

- 统一用 `async/await`，不混用 `.then()` 链式调用
- fetch 响应：先 `res.text()` 再 `JSON.parse()`，并 try/catch 解析错误：
  ```ts
  const text = await res.text()
  let data: unknown
  try {
    data = JSON.parse(text)
  } catch {
    throw new Error(`Server error (${res.status}): ${text.slice(0, 200)}`)
  }
  ```
- SSE / 长连接必须有 `AbortController` + `setTimeout` 超时保护
- loading 状态在 `finally` 中重置，避免永久 loading：
  ```ts
  isLoading.value = true
  try {
    await doSomething()
  } finally {
    isLoading.value = false
  }
  ```

---

## 错误处理

- 不吞错误：catch 后必须 log 或 rethrow 或展示给用户
- 自定义错误继承 `Error`，携带 `code` 字段便于区分：
  ```ts
  class ApiError extends Error {
    constructor(public code: string, message: string) {
      super(message)
      this.name = 'ApiError'
    }
  }
  ```

---

## 格式规范（由 Prettier 自动处理）

- 缩进：2 空格
- 字符串：单引号
- 行长：100 字符
- 语句末分号：省略
- 尾随逗号：`all`（多行对象/数组最后一项加逗号）
- 箭头函数单参数不加括号：`x => x + 1`

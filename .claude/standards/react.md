# React 编码规范

参考：Airbnb React/JSX Style Guide、React 官方最佳实践（React 18）
自动检查：`eslint-plugin-react` + `eslint-plugin-react-hooks` + `prettier`

---

## 组件命名与文件组织

- 组件名用 **PascalCase**：`FileUpload`、`ChatBox`
- 文件名与组件名一致：`FileUpload.tsx`
- 每个文件只导出一个主组件（可有辅助子组件，但不单独导出）
- 组件目录结构：
  ```
  components/
  └── FileUpload/
      ├── index.tsx          ← 主组件 + 默认导出
      ├── FileUpload.tsx     ← 组件实现
      └── FileUpload.test.tsx
  ```
- 通用/基础组件放 `components/`，页面级组件放 `pages/`

---

## 函数组件（优先）

- **始终用函数组件**，不用 class component（Hooks 无法在 class 中使用）
- 用具名函数，不用匿名箭头函数（便于调试时显示组件名）：
  ```tsx
  // ✗
  const FileUpload = () => { ... }

  // ✓
  function FileUpload() { ... }
  export default FileUpload
  ```

---

## JSX 规范

- 属性超过 2 个时换行，每行一个属性，结束 `>` 另起一行：
  ```tsx
  // ✗
  <Button disabled={isLoading} onClick={handleClick} className="btn-primary">

  // ✓
  <Button
    disabled={isLoading}
    onClick={handleClick}
    className="btn-primary"
  >
  ```
- 无子节点的组件用自闭合标签：`<Button />` 不写 `<Button></Button>`
- JSX 用 `className` 不用 `class`，用 `htmlFor` 不用 `for`
- 布尔 prop 为 true 时省略值：`<Button disabled />` 等同于 `<Button disabled={true} />`
- JSX 中不写注释用 `{/* comment */}`

---

## Props 规范

- 用 TypeScript interface 定义 props 类型：
  ```tsx
  interface FileUploadProps {
    onUploaded: (file: UploadResponse) => void
    disabled?: boolean
    maxSize?: number
  }

  function FileUpload({ onUploaded, disabled = false, maxSize = 50 }: FileUploadProps) {
    ...
  }
  ```
- 解构赋值 + 默认值，不在函数体内访问 `props.xxx`
- 回调 prop 用 `on` 前缀：`onUploaded`、`onError`
- 不要透传所有 props（`{...props}`），除非是封装原生元素的基础组件

---

## Hooks 规范

**使用规则（必须遵守）：**
- 只在函数组件或自定义 Hook 顶层调用，不在条件/循环/嵌套函数中调用
- 自定义 Hook 用 `use` 前缀：`useFileUpload`、`useQueryStream`

**useState：**
```tsx
// 相关状态放在一起，或用 useReducer 管理复杂状态
const [isLoading, setIsLoading] = useState(false)
const [error, setError] = useState<string | null>(null)
```

**useEffect：**
- 依赖项必须完整声明（eslint-plugin-react-hooks 会报警）
- 有副作用必须返回清理函数：
  ```tsx
  useEffect(() => {
    const controller = new AbortController()
    fetchData(controller.signal)
    return () => controller.abort()   // 清理：取消请求
  }, [fileId])
  ```
- 不要用 `[]` 空依赖模拟 componentDidMount（除非真的没有依赖）

**useMemo / useCallback：**
- 不要过度使用（有额外内存开销）
- `useMemo`：计算开销大，且依赖不频繁变化的派生数据
- `useCallback`：传给子组件的回调函数（防止子组件不必要的重渲染）

---

## 状态管理

按复杂度递进选择：

| 场景 | 方案 |
|------|------|
| 组件内部状态 | `useState` / `useReducer` |
| 跨层级传递（主题、用户信息） | `Context` + `useContext` |
| 全局共享、频繁更新 | Zustand / Redux Toolkit |

- 避免把所有状态放全局（只有真正需要共享的才放）
- Context 变化会重渲染所有消费者，高频更新的数据不适合放 Context

---

## 列表渲染

- `key` 必须稳定唯一，不用 `index`（排序/过滤后 index 变化导致 diff 错误）：
  ```tsx
  // ✗
  {columns.map((col, i) => <ColumnBadge key={i} col={col} />)}

  // ✓
  {columns.map(col => <ColumnBadge key={col.name} col={col} />)}
  ```

---

## 事件处理

- 处理函数用 `handle` 前缀：`handleClick`、`handleFileChange`
- 避免在 JSX 中内联定义函数（每次渲染创建新函数，影响子组件 memo 效果）：
  ```tsx
  // ✗
  <Button onClick={() => setCount(c => c + 1)} />

  // ✓
  const handleClick = useCallback(() => setCount(c => c + 1), [])
  <Button onClick={handleClick} />
  ```

---

## 条件渲染

```tsx
// 简单条件：短路运算符
{isLoading && <Spinner />}

// 二选一：三元运算符
{isLoading ? <Spinner /> : <Content />}

// 复杂条件：提取变量或函数
const content = (() => {
  if (isLoading) return <Spinner />
  if (error) return <ErrorMessage message={error} />
  return <Content data={data} />
})()
```

---

## 格式规范（由 Prettier 自动处理）

- 缩进：2 空格
- 字符串：单引号（JSX 属性值双引号）
- 行长：100 字符
- 语句末分号：省略

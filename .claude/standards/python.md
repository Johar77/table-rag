# Python 编码规范

参考：PEP 8、Google Python Style Guide
自动检查：`ruff check` + `ruff format`（格式+lint 二合一）、`mypy`（类型检查）

---

## 命名规范

| 类型 | 风格 | 示例 |
|------|------|------|
| 变量、函数、方法 | snake_case | `file_id`, `parse_excel()` |
| 类 | PascalCase | `ExcelParser`, `ColumnProfile` |
| 常量（模块级） | UPPER_SNAKE_CASE | `MAX_FILE_SIZE = 50 * 1024 * 1024` |
| 私有属性/方法 | `_` 单下划线前缀 | `_cache`, `_parse_row()` |
| 特殊方法（dunder） | 双下划线包裹 | `__init__`, `__repr__` |
| 模块、包 | snake_case | `excel_parser.py` |

- 不用缩写（除 `id`、`url`、`df`（DataFrame）等公认缩写）
- 布尔变量用 `is_/has_/can_` 前缀：`is_valid`, `has_error`

---

## 格式规范（由 ruff format 自动处理）

- 缩进：**4 空格**，不用 Tab
- 行长：**88 字符**（black/ruff 默认）
- 空行：
  - 顶级函数/类之间：2 个空行
  - 类内方法之间：1 个空行
  - 函数内逻辑分组：1 个空行
- 字符串：双引号优先（ruff 默认）
- 尾随逗号：多行集合最后一项加逗号（便于 diff）

---

## 导入规范

顺序（每组之间空一行，ruff 自动排序）：
1. 标准库（`os`, `sys`, `pathlib`）
2. 第三方库（`pandas`, `fastapi`）
3. 本地模块（`from .parser import ExcelParser`）

```python
import os
from pathlib import Path

import pandas as pd
from fastapi import FastAPI

from .parser import ExcelParser
```

- 禁止 `from module import *`（污染命名空间，难以追踪来源）
- 每个 import 只导入一个模块（不写 `import os, sys`）

---

## 类型注解

- 所有函数的参数和返回值**必须**加类型注解：
  ```python
  def parse_excel(file_path: str, sheet_index: int = 0) -> list[dict[str, str]]:
      ...
  ```
- 使用 `Optional[X]` 或 `X | None`（Python 3.10+ 推荐后者）
- 复杂类型定义用 `TypeAlias`：
  ```python
  from typing import TypeAlias
  Row: TypeAlias = dict[str, str]
  ```
- 泛型容器用小写（Python 3.9+）：`list[str]` 不用 `List[str]`
- 运行时不需要的类型导入用 `TYPE_CHECKING` 保护：
  ```python
  from __future__ import annotations
  from typing import TYPE_CHECKING
  if TYPE_CHECKING:
      from .model import ColumnProfile
  ```

---

## Docstring 规范（Google Style）

公开模块、类、函数必须有 docstring：

```python
def search_schema(
    file_id: str,
    query_embeddings: list[list[float]],
    top_k: int = 5,
) -> list[SearchHit]:
    """Search schema vectors for the given file.

    Args:
        file_id: Target file identifier (16-char hex).
        query_embeddings: One embedding vector per expanded query.
        top_k: Maximum number of results to return.

    Returns:
        List of SearchHit sorted by ascending distance (closest first).

    Raises:
        DatabaseError: If the vector store query fails.
    """
```

- 单行 docstring：首字母大写，句号结尾，不换行
- 多行 docstring：首行摘要，空行，详细说明

---

## 异常处理

- 捕获具体异常，不裸 `except:`（会捕获 `KeyboardInterrupt` 等系统异常）：
  ```python
  # ✗
  try:
      parse()
  except:
      pass

  # ✓
  try:
      parse()
  except (ValueError, KeyError) as e:
      logger.error("Parse failed: %s", e)
      raise
  ```
- 不吞异常：catch 后必须 log 或 rethrow
- 自定义异常继承具体基类（不继承裸 `Exception`）：
  ```python
  class ParseError(ValueError):
      """Raised when Excel file cannot be parsed."""
  ```
- 使用 `raise ... from e` 保留原始异常链：
  ```python
  except OSError as e:
      raise FileNotFoundError(f"File {path} not found") from e
  ```

---

## 推荐写法

```python
# f-string 优先（可读性最好）
msg = f"Indexed {row_count} rows for file {file_id}"

# 上下文管理器处理资源
with open(file_path, "rb") as f:
    data = f.read()

# 列表推导式（简单逻辑，单行）
numeric_cols = [c for c in columns if c.kind == "numeric"]

# 生成器（大数据量，惰性求值）
embeddings = (embed(text) for text in texts)

# 海象运算符（Python 3.8+，避免重复调用）
if chunk := file.read(8192):
    process(chunk)
```

---

## 工具配置（pyproject.toml）

```toml
[tool.ruff]
line-length = 88
target-version = "py311"

[tool.ruff.lint]
select = [
    "E",   # pycodestyle errors
    "W",   # pycodestyle warnings
    "F",   # pyflakes
    "I",   # isort
    "B",   # flake8-bugbear
    "UP",  # pyupgrade
]
ignore = ["E501"]  # line length handled by formatter

[tool.ruff.format]
quote-style = "double"
indent-style = "space"

[tool.mypy]
python_version = "3.11"
strict = true
ignore_missing_imports = true
```

常用命令：
```bash
ruff check src/          # lint 检查
ruff format src/         # 格式化
mypy src/                # 类型检查
```

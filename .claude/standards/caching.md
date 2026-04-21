# 缓存规范

参考：阿里巴巴 Java 开发手册（泰山版）第三章 · 缓存处理

> 本项目当前为 MVP（1-10 用户本地部署），**不引入 Redis**。
> 以下规范在引入缓存时适用，当前只需关注"本地内存缓存"部分。

---

## 缓存适用场景

| 数据 | 是否适合缓存 | 原因 |
|------|------------|------|
| 列信息（ColumnProfile） | ✓ | 上传后不变 |
| Embedding 向量 | ✓ | 同文本同模型结果固定，节省 API 费用 |
| 用户查询结果 | ✗ | 每次可能不同 |
| 文件元数据（FilePO） | ✓ | 上传后基本不变 |

---

## 缓存 Key 设计

- 格式：`{业务前缀}:{唯一标识}[:{版本/维度}]`
- 示例：
  - `columns:715c40dd0c4cf915`
  - `embedding:text-embedding-v2:{textHash}`
- 不在 Key 中包含用户输入的原始文本（防止 Key 爆炸）
- 不同业务用不同前缀（便于批量清除）

---

## 缓存失效策略

- 文件重新上传（同 fileId）时：清除该文件的所有缓存
- Embedding 缓存：模型名称变更时全量清除
- 避免"缓存雪崩"：大量缓存同时失效时，加随机 TTL 抖动

---

## 本地内存缓存（当前可用）

使用 Guava Cache（`com.google.guava:guava`）：
```java
@Bean
public Cache<String, List<ColumnProfile>> columnCache() {
    return CacheBuilder.newBuilder()
        .maximumSize(100)               // 最多缓存 100 个文件的列信息
        .expireAfterWrite(1, TimeUnit.HOURS)
        .recordStats()                  // 开启统计（监控命中率）
        .build();
}
```

---

## Redis 规范（引入时遵守）

**Key 规范：**
- 项目前缀隔离：`tablerag:{业务}:{id}`
- Key 长度不超过 128 字节
- 禁止 `KEYS *`（阻塞生产）；用 `SCAN` 代替

**Value 规范：**
- 存 JSON 字符串（可读性 > 性能的场景）或 MessagePack（高性能场景）
- 单个 Value 不超过 10KB；超过考虑拆分或压缩

**命令规范：**
- 禁止用 `HGETALL` 操作大 Hash（全量加载阻塞）
- 禁止用 `SMEMBERS` 操作大 Set
- 批量操作用 Pipeline 或 Lua 脚本保证原子性

**TTL 规范：**
- 所有缓存 Key 必须设置 TTL，不允许永不过期（防内存泄漏）
- 热数据：1 小时；冷数据：10 分钟

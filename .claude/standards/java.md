# Java 编码规范

参考：阿里巴巴 Java 开发手册（泰山版）、Google Java Style Guide
自动检查：`mvn checkstyle:check`（格式）、`mvn spotbugs:check`（Bug）

---

## 命名规范（Naming）

| 类型 | 风格 | 示例 |
|------|------|------|
| 类、接口、枚举 | UpperCamelCase | `FileStorageService` |
| 方法、变量 | lowerCamelCase | `fileId`, `parseColumn()` |
| 常量 | UPPER_SNAKE_CASE | `MAX_RETRY_COUNT` |
| 包名 | 全小写，点分隔 | `com.tablerag.ingestion` |
| 测试类 | 被测类名 + `Test` | `ExcelParserTest` |

- 禁止拼音命名、a/b/tmp 等无意义名称
- 布尔变量不加 `is` 前缀（POJO setter/getter 会冲突）；方法返回 boolean 用 `is` / `has` 前缀
- 接口中方法不加 `public abstract`，常量不加 `public static final`
- 缩写词当普通单词处理：`getUrl()` 不写 `getURL()`

---

## 格式规范（Formatting）—— 由 Checkstyle 自动检查

- 缩进：**4 空格**（不用 Tab）→ Java 用 4 空格，与项目全局 EditorConfig 一致
- 行长：最大 **120 字符**
- 大括号：K&R 风格，`{` 不另起一行
- 运算符、逗号后有空格；方法名与 `(` 之间无空格
- 每行只声明一个变量：`int a; int b;` 不写 `int a, b;`
- 类内成员顺序：静态变量 → 实例变量 → 构造方法 → 公有方法 → 私有方法

---

## 分层架构规范

### Controller 层（web/）
- Controller **只做三件事**：参数校验、调用 Service、返回 ResponseEntity
- **禁止**在 Controller 中出现：业务逻辑、数据库调用、文件操作、多步骤编排
- 超过 3 行的业务代码必须抽取到 Service 层
- 典型结构：

  ```java
  @PostMapping("/upload")
  public ResponseEntity<?> upload(@RequestParam MultipartFile file) {
      // 1. 参数校验
      if (file.isEmpty()) return ResponseEntity.badRequest().body(...);
      // 2. 调用 Service
      UploadResponse resp = uploadService.process(file);
      // 3. 返回结果
      return ResponseEntity.ok(resp);
  }
  ```

### Service 层（service/）
- 业务编排、事务控制均在 Service 中
- 调用多个 Repository/Mapper 的流程必须在 Service 中协调
- `@Transactional` 注解只加在 Service 方法上，不加在 Controller 或 Repository

### Repository / Mapper 层
- 只做单表 CRUD 和简单查询；跨表关联由 Service 组装结果
- 优先使用 MyBatis-Plus，**禁止**在业务代码中直接使用 `JdbcTemplate` 操作业务表
  - 例外：DDL 操作（动态建表）、PRAGMA 设置、向量扩展等底层操作可用 JdbcTemplate

---

## ORM 规范（MyBatis-Plus）

本项目 ORM 使用 **MyBatis-Plus 3.5+**，不手写 SQL CRUD。

### 实体类
```java
@Data
@TableName("files")
public class FilePO extends BasePO {
    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("file_id")
    private String fileId;

    // is_deleted 由 MyBatis-Plus 逻辑删除自动处理
    @TableLogic
    private Integer isDeleted;
}
```

### Mapper 接口
```java
@Mapper
public interface FileMapper extends BaseMapper<FilePO> {
    // 简单 CRUD 直接继承，无需写任何方法
}
```

### 查询方式
- 简单条件：`LambdaQueryWrapper`（类型安全，禁止字符串列名）
  ```java
  fileMapper.selectOne(new LambdaQueryWrapper<FilePO>()
      .eq(FilePO::getFileId, fileId)
      .eq(FilePO::getIsDeleted, 0));
  ```
- 复杂 SQL：在 Mapper XML 中写，方法名见名知意
- **禁止** `QueryWrapper` 传字符串列名（`eq("file_id", ...)` → 改用 Lambda）
- **禁止** 在 Service 中拼接 SQL 字符串

### 逻辑删除
- 在 `application.properties` 中全局配置：
  ```properties
  mybatis-plus.global-config.db-config.logic-delete-field=isDeleted
  mybatis-plus.global-config.db-config.logic-delete-value=1
  mybatis-plus.global-config.db-config.logic-not-delete-value=0
  ```
- 配置后，`selectList` 等方法自动追加 `AND is_deleted = 0`

---

## OOP 规范

- 所有覆写方法必须加 `@Override`
- 工具类（无实例方法）构造器加 `private`
- 浮点数比较用 `Math.abs(a - b) < 1e-6`，不用 `==`
- String 比较用 `"constant".equals(var)`，不用 `var.equals("constant")`（防 NPE）
- 慎用 `instanceof`；多态优先于类型判断
- POJO 类用 Lombok `@Data`，但注意 `@Data` 生成的 `equals/hashCode` 以所有字段为准

---

## 集合规范

- 创建集合时指定初始容量：`new ArrayList<>(16)`、`new HashMap<>(16)`
- 返回空集合用 `Collections.emptyList()`，不返回 `null`
- 遍历时删除元素用 `Iterator`，不用 for-each（`ConcurrentModificationException`）
- `Map.getOrDefault()`、`Map.computeIfAbsent()` 优先于 null 判断 + put

---

## 并发规范

- **禁止** `Executors.newCachedThreadPool()`（无界）和 `newFixedThreadPool()` 使用默认工厂
- 自定义线程池，指定有意义的线程名（便于排查）：
  ```java
  new ThreadPoolExecutor(4, 4, 0L, TimeUnit.MILLISECONDS,
      new LinkedBlockingQueue<>(200),
      new ThreadFactoryBuilder().setNameFormat("query-pool-%d").build());
  ```
- `ExecutorService` 字段必须配 `@PreDestroy shutdown()`
- 共享变量用 `volatile` 或 `AtomicXxx`；复合操作用 `synchronized` 或 `Lock`
- 不在循环里创建新线程

---

## 异常处理

- 捕获具体异常，不写 `catch (Exception e)`（除非顶层兜底）
- 不用异常控制正常流程（性能差、可读性差）
- catch 后必须处理：`log.error("context", e)` 或 rethrow，不允许空 catch
- 对外 HTTP 接口：`log.error("...", e)` + 返回通用错误消息，不暴露 `e.getMessage()`
- 自定义业务异常继承 `RuntimeException`，包含错误码

---

## 其他

- 魔法值必须定义为常量：`private static final int MAX_ROWS = 50`
- 字符串拼接在循环内用 `StringBuilder`
- `try-with-resources` 代替手动 `finally close()`
- 方法参数不超过 5 个；超过用 DTO 封装
- 不允许在接口中定义常量（接口污染，用独立常量类）

<div align="center">

<h1>🦁 Lion LangChain4j Agent · 智能体服务平台</h1>

<p><strong>基于 LangChain4j 1.20.0 的智能体服务平台 —— 覆盖对话、知识库 RAG、智能问数、MCP 工具市场与全链路可观测的完整闭环</strong></p>

<p>
  <img src="https://img.shields.io/badge/Java-17%2B-007396?logo=openjdk&logoColor=white" alt="Java 17+">
  <img src="https://img.shields.io/badge/Spring%20Boot-3.5.13-6DB33F?logo=springboot&logoColor=white" alt="Spring Boot 3.5.13">
  <img src="https://img.shields.io/badge/LangChain4j-1.20.0-4B32C3" alt="LangChain4j 1.20.0">
  <img src="https://img.shields.io/badge/MySQL-8.0-4479A1?logo=mysql&logoColor=white" alt="MySQL 8.0">
  <img src="https://img.shields.io/badge/Redis-7-DC382D?logo=redis&logoColor=white" alt="Redis 7">
  <img src="https://img.shields.io/badge/Milvus-2.4-00BFA5" alt="Milvus 2.4">
  <img src="https://img.shields.io/badge/MCP-Streamable%20HTTP%20%2F%20stdio-5B5BD6" alt="MCP">
  <img src="https://img.shields.io/badge/Vue-3.5-42B883?logo=vuedotjs&logoColor=white" alt="Vue 3.5">
</p>

<p>
  <a href="#核心功能">功能总览</a> ·
  <a href="#项目亮点">项目亮点</a> ·
  <a href="#技术栈">技术栈</a> ·
  <a href="#mcp-服务治理实战从零上手">核心设计</a> ·
  <a href="#快速启动">快速启动</a> ·
  <a href="#环境变量配置">环境变量</a> ·
  <a href="#常见问题">常见问题</a>
</p>

</div>

---

基于 **LangChain4j 1.20.0（Spring Boot 3.5 / JDK 21 构建 / 千问 DashScope OpenAI 兼容协议）** 的智能体服务平台：多轮流式对话与会话记忆持久化、知识库 RAG（结构化解析→混合检索→RRF→精排→图片检索）、智能问数 Text2SQL（只读数据源 + SQL 安全护栏 + 图表推断）、页面化 MCP 服务市场（动态工具接入 / 工具调试 / AI 生成测试数据 / 双级健康巡检）、模型配置热切换与全链路 LLM 调用审计；配套 Vue 3 后台（首页 + 标签页导航 + 用户设置）。所有外部服务、模型与工具均可在页面上维护，启停即时生效，无需重启应用。

---

## 核心功能

### 1. 对话与会话

- SSE 流式输出、逐 token 打字机效果，AI 回复按 Markdown 渲染（`marked` + `DOMPurify` 防 XSS）
- 会话列表 / 新建 / 删除 / 按首句自动命名，历史消息回放；`chat:{userId}:{conversationId}` 隔离的 20 条窗口记忆落 MySQL，重启可恢复
- 双形态助手：声明式 `AnnotatedAssistant`（`@AiService`）与编程式 `ManualAssistant`（护栏、RAG 检索器、Skills、动态 MCP 工具）
- 内置工具与自定义 Skill、结构化输出（JSON Schema / JSON Mode / Prompt 三策略）、情感分类、文生图工具

### 2. 知识库 RAG

- PDF（表格转 Markdown）/ DOCX / XLSX / PPT / MD / TXT 上传、批量与 ZIP、同名覆盖归档历史版本、预览与导出、异步解析进度
- 7 种切分策略（递归 / 段落 / 句子 / 行 / 词 / 字符 / 正则），结构化元素保留章节路径与表格原子
- 混合检索：向量 Top20 + BM25 Top10 → RRF 融合 → DashScope `gte-rerank` 精排，回答带引用来源；精排失败自动降级为融合排序
- 图片可被检索：千问 VL 生成中文描述回写 `rag_image.caption`，以 `elementType=image` 入向量库；原始文件支持本地 / MinIO 双存储

### 3. MCP 服务市场

- 页面注册任意外部 MCP Server（http / stdio / websocket），CRUD、分类导航、启停、连通测试，请求头 AES 加密落库、前端只回显脱敏形态
- 工具列表含完整 JSON Schema；调试调用支持「生成参数模板」与「AI 生成测试数据」（大模型按 Schema 产出语义合理的示例值）
- 结果可视化面板：自动脱壳 MCP `{type:"text", text:"{...}"}` 包装、展开 `longblob` 这类嵌套 JSON 字符串，提供概览卡片 / 可折叠树 / 表格 / 原始 JSON 四种视图与字段搜索
- 双级健康巡检：快巡检 ping 缓存连接、慢巡检临时握手，状态机 `ok → down → persistent-down → 恢复`，失败自动重连自愈，页面实时显示巡检时间与失败原因

### 4. 智能问数（Text2SQL）

- 自然语言 → SQL → 只读执行 → 结果图表推断，SSE 事件流推送步骤进度（`progress/sql/result/error`），前端预渲染步骤条
- 主链路含 Redisson 每用户限流、结果缓存、Schema 多路召回（RRF 融合）、LLM 字段增强、澄清追问、错误自愈重试
- 安全六层：独立只读数据源（`SET SESSION TRANSACTION READ ONLY`）、jsqlparser AST 校验（仅 SELECT、关键字黑名单、表列白名单、JOIN 上限）、脱敏改写、EXPLAIN 预检、行数上限
- 运营闭环：术语口径、Few-shot、6 类脱敏规则、查询日志、踩+纠错 SQL 反馈 → 根因分析 → 提升为 fewshot / 更新术语

### 5. 模型与权限治理

- 页面化模型配置（Chat / Embedding / 图像 / VL / rerank），API Key AES 加密存储、明文不回传，配置变更 invalidate 缓存后运行时热切换
- Sa-Token + Redisson 登录态（重启不失效），`admin` / `user` 双角色，注册、用户管理与管理端页面按角色鉴权
- 默认账号 `admin / 123456`，启动时自动把明文密码升级为 BCrypt

### 6. 全链路可观测

- `ChatModelListener` 自动记录每次 LLM 调用的 request / response / error、TokenUsage 与耗时，异步落 `llm_call_log`
- `LlmCallContext` 用 ThreadLocal + 活跃表跨 reactor 线程透传 `userId / memoryId / bizId`，Web 拦截器收尾
- 前端可观测页面按会话查看调用链、Token 消耗与失败明细；护栏（输入 / 输出、fatal 短路、输出自动重答）与工具熔断一并留痕

---

## 项目亮点

- **动态 MCP 工具提供者**：`DynamicMcpToolProvider.isDynamic() = true`，每次对话从 DB 现读启用服务并临时组装 `McpToolProvider`，页面启停下一轮对话立即生效，单点失败只跳过该服务
- **双级健康巡检**：ping 缓存连接（60s）发现僵尸连接并自愈重连，临时握手（300s）兜底从未连接过的服务；只写健康列，与用户编辑配置零冲突，且全程零 Token 消耗
- **只读数据源 + AST 六层防护**：LLM 生成的 SQL 只能走独立只读账号执行，配套语法树白名单、脱敏改写与 EXPLAIN 预检，从根上杜绝写操作与拖库
- **混合检索 RRF + 精排**：向量与 BM25 双路召回后 RRF 融合，再用交叉编码器精排，失败可降级，兼顾召回率、精度与可用性
- **多模态图片可检索**：VLM 看图说话生成中文描述并入库，把「图片」变成可召回的文本片段
- **密钥全链路加密**：模型 API Key 与 MCP 请求头均 AES 加密落库，VO / 日志只出现脱敏形态
- **全链路 LLM 审计**：自建 `llm_call_log`（未依赖外部可观测平台），属性按 OTel GenAI 语义约定组织，含流式链路与手工构建模型的统一埋点
- **结构化解析与 7 种切分**：表格原子、章节路径、段落聚合，切分策略前后端同源可切换

---

## 技术栈

| 端 | 技术 | 版本 / 说明 |
| --- | --- | --- |
| 后端 | Java + Spring Boot | `java.version=17`（用 JDK 21 构建）、Spring Boot 3.5.13 |
| AI 框架 | LangChain4j | 1.20.0-beta30（核心 1.20.0），OpenAI 兼容 Starter 接千问 DashScope |
| 存储 | MySQL 8 / Redis 7 / Milvus 2.4 / MinIO | 业务与记忆 / 登录态与限流 / 向量库 / RAG 原始文件 |
| 其他 | MyBatis-Plus 3.5.7、Sa-Token 1.46.0、Redisson 3.38.1、MapStruct 1.6.3 | ORM / 鉴权 / 分布式锁 / 对象转换 |
| 前端 | Vue 3.5 + Vite 6 + Pinia + Vue Router + Element Plus | 另用 ECharts、marked、DOMPurify、xlsx、docx/pptx-preview |

---

## MCP 服务治理实战（从零上手）

> 这一节既是动态 MCP 接入的入门讲解，也是本项目的核心设计说明：每个知识点都配了项目里的真实代码。

### 1. 心智模型：配置在数据库，工具在对话时现取

一句话概括：**MCP 服务是一行数据库配置，工具集是每次对话临时算出来的**。

| 组成 | 是什么 | 类比 |
| --- | --- | --- |
| `t_mcp_service` | 一条服务配置（地址 / 命令 / 加密请求头 / 启停 / 健康状态） | 插件清单 |
| `McpClientRegistry` | 按 id 懒加载并缓存活的 `McpClient`，配置变更即 `invalidate` | 连接池 |
| `DynamicMcpToolProvider` | 每次对话按 DB 当前启用服务组装工具集 | 每次点菜现看菜单 |
| `McpHealthPatrolService` | 定时 ping / 握手，维护健康状态并自愈重连 | 定时体检 |

关键心智转变：传统写法在 yml 里写死一个客户端、启动时握手、换服务要重启；本项目把配置放进 DB，工具集在对话时动态聚合，因此启停、改地址、换密钥都能即时生效。

### 2. 核心类速查

| 类 | 作用 | 本项目中的用法 |
| --- | --- | --- |
| `McpClientRegistry` | 配置 → 客户端 | `getOrCreate` 懒加载缓存、`test` 临时握手、`pingCached` 协议层 ping、`rebuild` 自愈重连 |
| `DynamicMcpToolProvider` | 动态工具集 | 实现 `ToolProvider`，`isDynamic()` 返回 `true` |
| `McpServiceServiceImpl` | 服务编排 | CRUD / 连通测试 / 工具发现 / 直调 / AI 生成示例参数 / 立即巡检 |
| `McpHealthPatrolService` | 健康状态机 | 快 / 慢双定时器 + `markOk` / `markFail` 只写健康列 |
| `McpPatrolProperties` | 巡检参数 | `lion.mcp.patrol.*` 的间隔、并发、失败阈值、探测超时上限 |

### 3. 注册即生效

`AiServices` 每次对话会调用 `ToolProvider.provideTools(request)`，所以只要在这里现查 DB，页面上的启停就能立刻反映到下一轮对话：

```java
// src/main/java/com/lion/agent/mcp/registry/DynamicMcpToolProvider.java
@Override
public boolean isDynamic() { return true; }

@Override
public ToolProviderResult provideTools(ToolProviderRequest request) {
    List<McpClient> clients = new ArrayList<>();
    McpClient legacy = legacyClient.getIfAvailable();  // 兼容 yml 静态单例
    if (legacy != null) clients.add(legacy);
    List<McpServiceEntity> enabled = mapper.selectList(
            new LambdaQueryWrapper<McpServiceEntity>().eq(McpServiceEntity::getEnabled, 1));
    clients.addAll(registry.enabledClients(enabled));
    if (clients.isEmpty()) return new ToolProviderResult(Map.of());
    return McpToolProvider.builder()
            .mcpClients(clients)
            .failIfOneServerFails(false)  // 单点失败不拖垮对话
            .build()
            .provideTools(request);
    // ... 异常时降级为空工具集
}
```

多服务并存时，各客户端以服务编码为 key 自动给工具名加前缀消歧。

### 4. 三种传输与密钥加密

`buildTransport` 按 `transport` 分流，http 走 `StreamableHttpMcpTransport`（兼容 SSE 通道）、stdio 拉起本地子进程、websocket 走 `WebSocketMcpTransport`；请求头在落库前用 `ModelKeyCipher` 加密，构建客户端时才解密：

```java
// src/main/java/com/lion/agent/mcp/registry/McpClientRegistry.java（骨架示意, 省略 builder 参数）
private McpTransport buildTransport(McpServiceEntity e, Integer timeoutOverride) {
    int timeout = timeoutOverride != null && timeoutOverride > 0
            ? timeoutOverride : (e.getTimeoutSeconds() == null ? 60 : e.getTimeoutSeconds());
    Map<String, String> headers = decryptHeaders(e.getHeadersCipher());
    switch (e.getTransport()) {
        case "http"       -> { /* StreamableHttpMcpTransport.builder()... */ }
        case "websocket"  -> { /* WebSocketMcpTransport.builder()... */ }
        case "stdio"      -> { /* StdioMcpTransport.Builder().command(...).environment(...) */ }
        default -> throw new IllegalArgumentException("不支持的传输方式");
    }
    // ...
}
```

### 5. 双级健康巡检与状态机

快巡检（60s）只对**已缓存**的连接发协议 `ping`（`McpClient.checkHealth()`），零 Token、不建新连接；慢巡检（300s）对全部启用服务做临时握手 + `listTools()`，短超时、测完即关。失败先重建自愈一次，仍失败才落异常状态：

```java
// src/main/java/com/lion/agent/mcp/patrol/McpHealthPatrolService.java（probe 主干）
McpClientRegistry.PingResult r = registry.pingCached(e.getId());
switch (r.status()) {
    case OK:        return markOk(e, null);
    case NO_HANDLE: return fullHandshake ? tempProbe(e) : null;  // 快巡检跳过无连接的服务
    default:
        registry.rebuild(e);                                      // 断开僵尸连接, 按配置重建
        McpClientRegistry.PingResult r2 = registry.pingCached(e.getId());
        if (r2.status() == McpClientRegistry.PingResult.Status.OK) return markOk(e, null);
        return markFail(e, r2.error());
}
```

`markFail` 累加 `consecutive_failures`，达到阈值（默认 3）把状态从 `down` 升级为 `persistent-down`；任一环节成功即清零并回到 `ok`。参数全部可配：

```yaml
lion:
  mcp:
    patrol:
      enabled: true               # 关闭后整套巡检不装配, 行为完全回退
      fast-interval-seconds: 60
      slow-interval-seconds: 300
      concurrency: 3
      failure-threshold: 3
      probe-timeout-cap-seconds: 15
```

### 6. 一次完整时序

```
① 页面注册服务 → 写 t_mcp_service, status=untested
② 用户对话 → DynamicMcpToolProvider 读启用服务 → registry.getOrCreate 建连接并缓存 → 工具注入 LLM
③ 每 60s 快巡检 → pingCached：OK 记 ok；FAIL 重建自愈；无缓存直接跳过
④ 每 300s 慢巡检 → 无缓存服务临时握手 + listTools → 刷新 toolCount 与状态
⑤ 连续失败达阈值 → persistent-down，页面显示红色与失败原因
⑥ 服务恢复 → 下一轮探测成功 → ok，计数清零，对话工具集自动恢复
```

### 7. 踩坑清单

1. **`Unknown column 'patrol_enabled'`**：存量库未加巡检三列，执行 `docs/sql/init.sql` 末尾的增量 ALTER 段即可，无需重启。
2. **stdio 服务被慢巡检反复拉起子进程**：对这类服务把 `patrol_enabled` 设为 `0`，或调大 `slow-interval-seconds`。
3. **ping 成功不等于服务可连**：ping 走已有连接，地址 / 鉴权变更必须靠慢巡检的临时握手才能发现，两级不能合并成一个。
4. **手动测试与巡检状态分轨**：`last_test_time` 记用户手动测试、`last_patrol_time` 记系统巡检，共用 `status` 但时间各自独立，别混用。

---

## 快速启动

### 前置条件

- JDK 17+（推荐 21，`build-backend.bat` 固定使用 JDK 21）、Maven 3.8+
- Node.js 18+、npm
- Docker（MySQL / Redis / Milvus / MinIO 一键启动）
- 千问 DashScope API Key（**必填**，否则对话不可用）

### 1. 启动中间件

```bash
docker compose up -d
```

首次启动会自动执行 `docs/sql/init.sql`：建库 `lion_agent_4j`、建表并插入默认账号 `admin / 123456`。端口：MySQL `3308`、Redis `6379`、Milvus `19530`、MinIO `9000`（控制台 `9001`）。

### 2. 配置环境变量

```bash
copy .env.example .env
```

最小必填（与 compose 默认值对齐）：

```properties
DB_PORT=3308
DB_NAME=lion_agent_4j
DB_PASSWORD=123456
QWEN_API_KEY=sk-你的DashScope密钥
MINIO_SECRET_KEY=lionminio123
```

> 敏感信息只放 `.env`，不写入任何 yml。若不想用 MinIO，可设 `RAG_STORAGE_TYPE=local`。

### 3. 启动后端

```bash
mvn spring-boot:run
```

监听 `http://localhost:8080`；也可用 `build-backend.bat` 打包后运行 `target\lion-langchain4j-agent-0.0.1-SNAPSHOT.jar`。

### 4. 启动前端

```bash
cd frontend
npm install
npm run dev
```

访问 `http://localhost:5173`，用 `admin / 123456` 登录（Windows 下也可直接运行 `frontend\start.bat`）。

---

## 环境变量配置

.env 由 Spring Boot 启动时加载，敏感项仅以 `${...}` 被 `application.yml` 引用。

| 环境变量 | 说明 | 默认值 |
| --- | --- | --- |
| `SERVER_PORT` | 后端端口 | `8080` |
| `DB_HOST` / `DB_PORT` / `DB_NAME` | MySQL 连接（compose 下须为 `3308` / `lion_agent_4j`，与 `.env.example` 示例值不同） | `127.0.0.1` / `3306` / `lion_agent_4j` |
| `DB_USERNAME` / `DB_PASSWORD` | MySQL 账号密码 | `root` / 空 |
| `DB_QUERY_RO_USERNAME` / `DB_QUERY_RO_PASSWORD` | 问数只读账号（生产必配，不配则回退主库账号） | 回退主库账号 |
| `REDIS_HOST` / `REDIS_PORT` / `REDIS_PASSWORD` / `REDIS_DATABASE` | Redis（登录态 / 限流 / 缓存） | `127.0.0.1` / `6379` / 空 / `0` |
| `QWEN_API_KEY` | 千问 DashScope 密钥（**必填**） | 空 |
| `QWEN_BASE_URL` | OpenAI 兼容地址 | `https://dashscope.aliyuncs.com/compatible-mode/v1` |
| `QWEN_MODEL_NAME` | 对话模型 | `qwen-plus` |
| `QWEN_EMBEDDING_MODEL` | 向量化模型（1024 维） | `text-embedding-v3` |
| `QWEN_IMAGE_MODEL` | 文生图模型 | `wanx2.1-t2i-turbo` |
| `RAG_STORAGE_TYPE` | 原始文件存储 `local` / `minio` | `minio` |
| `MINIO_ENDPOINT` / `MINIO_ACCESS_KEY` / `MINIO_SECRET_KEY` / `MINIO_BUCKET` | MinIO 对象存储 | `http://127.0.0.1:9000` / `lionminio` / 空 / `lion-rag` |

非敏感开关在 `application.yml` 的 `lion.*` 下：`lion.mcp.patrol.*`（巡检）、`lion.rag.*`（切分 / VLM / rerank）、`lion.text2sql.*`（限流 / 缓存 / 行数上限）、`lion.mcp.*`（静态单例调试客户端）。

---

## 常见问题

- **启动后定时任务报 `Unknown column 'patrol_enabled'`**：原因：存量库表结构未升级；解决：执行 `docs/sql/init.sql` 末尾的增量 ALTER 段（加 `patrol_enabled` / `consecutive_failures` / `last_patrol_time` 三列）。
- **对话报 401 或模型调用失败**：原因：`QWEN_API_KEY` 未填或失效；解决：填写后重启后端，确认百炼已开通对应模型。
- **连不上数据库**：原因：compose 把 MySQL 映射到宿主机 `3308`，且库名是 `lion_agent_4j`，而 `.env.example` 的示例值是 `3306` / `lion_agent`；解决：按「快速启动第 2 步」改 `.env`。
- **上传成功但问答检索不到**：原因：Milvus 维度与向量模型不一致（须 1024）或同名集合是旧维度；解决：确认 `text-embedding-v3` 并重建 collection；刚入库片段依赖 STRONG 一致性，配置保持默认即可。
- **MinIO 相关报错**：原因：未填 `MINIO_SECRET_KEY` 或容器未起；解决：填 `lionminio123`，或设 `RAG_STORAGE_TYPE=local` 走本地 `upload` 目录（零依赖）。
- **前端 Markdown 显示为 `###` 原文**：原因：新增 npm 依赖后未重启 Vite；解决：重新 `npm install` 后重启 dev server。

<template>
  <div class="mcp-page">
    <!-- 页面标题区 -->
    <header class="page-head">
      <div class="head-left">
        <div class="head-line">
          <h1>MCP 服务</h1>
          <span class="head-badge"><i></i>动态生效</span>
        </div>
        <p>统一接入与管理外部 MCP 服务，注册 / 启停后即时加入对话工具集，无需重启应用</p>
      </div>
      <div class="head-actions">
        <el-input
          v-model="keyword"
          class="search-input"
          placeholder="搜索名称 / 编码 / 提供方"
          :prefix-icon="Search"
          clearable
          size="large"
          @input="onKeywordInput"
        />
        <div class="view-seg" title="切换视图">
          <button :class="{ active: viewMode === 'grid' }" @click="viewMode = 'grid'"><el-icon><Grid /></el-icon></button>
          <button :class="{ active: viewMode === 'list' }" @click="viewMode = 'list'"><el-icon><List /></el-icon></button>
        </div>
        <el-button v-if="isAdmin" type="primary" size="large" :icon="Plus" class="primary-btn" @click="openForm()">
          注册服务
        </el-button>
      </div>
    </header>

    <!-- 指标条 -->
    <section class="stat-row">
      <div class="stat-card">
        <div class="stat-icon indigo"><el-icon><Box /></el-icon></div>
        <div class="stat-info"><span>服务总数</span><b>{{ stats.total }}</b></div>
      </div>
      <div class="stat-card">
        <div class="stat-icon green"><el-icon><CircleCheck /></el-icon></div>
        <div class="stat-info"><span>已启用</span><b>{{ stats.enabled }}</b></div>
      </div>
      <div class="stat-card">
        <div class="stat-icon blue"><el-icon><Tools /></el-icon></div>
        <div class="stat-info"><span>可用工具</span><b>{{ stats.tools }}</b></div>
      </div>
      <div class="stat-card">
        <div class="stat-icon orange"><el-icon><Warning /></el-icon></div>
        <div class="stat-info"><span>连接异常</span><b>{{ stats.failed }}</b></div>
      </div>
    </section>

    <!-- 工作区: 左分类 + 右内容, 两栏等高 -->
    <div class="workspace">
      <aside class="side-panel">
        <div class="side-head">
          <span>服务分类</span>
          <button v-if="activeCategory" class="side-reset" @click="clearFilter('category')">重置</button>
        </div>
        <ul class="cat-list">
          <li
            v-for="c in categories"
            :key="c.name"
            :class="{ active: activeCategory === (c.name === '全部' ? '' : c.name) }"
            @click="selectCategory(c)"
          >
            <el-icon class="cat-icon"><component :is="c.name === '全部' ? Box : catIcon(c.name)" /></el-icon>
            <span class="cat-name">{{ c.name }}</span>
            <span class="cat-count">{{ c.count }}</span>
          </li>
        </ul>

        <div class="side-divider"></div>

        <div class="side-head">
          <span>连接状态</span>
          <button v-if="statusFilter" class="side-reset" @click="clearFilter('status')">重置</button>
        </div>

        <!-- 主状态: 带语义色点与实时计数, 与上方分类栏保持一致的选中样式 -->
        <div class="status-list">
          <button
            v-for="o in primaryStatusOptions"
            :key="o.value"
            :class="['status-item', { active: statusFilter === o.value, empty: statusCount(o.value) === 0 && o.value !== '' }]"
            :title="o.hint || o.label"
            @click="setStatus(o.value)"
          >
            <span class="status-dot" :class="o.dot"></span>
            <span class="status-name">{{ o.label }}</span>
            <span class="status-count">{{ statusCount(o.value) }}</span>
          </button>
        </div>

        <!-- 异常细分: 三个来源不同的异常收敛成一组, 避免平铺时语义混淆 -->
        <div class="status-group-head">
          <span>异常细分</span><span class="group-hint">巡检自动判定</span>
        </div>
        <div class="status-list">
          <button
            v-for="o in problemStatusOptions"
            :key="o.value"
            :class="['status-item', { active: statusFilter === o.value, empty: statusCount(o.value) === 0 }]"
            :title="o.hint || o.label"
            @click="setStatus(o.value)"
          >
            <span class="status-dot" :class="o.dot"></span>
            <span class="status-name">{{ o.label }}</span>
            <span class="status-count">{{ statusCount(o.value) }}</span>
          </button>
        </div>

        <div class="side-note">
          <el-icon><Connection /></el-icon>
          <span>启停服务实时生效，无需重启应用</span>
        </div>
      </aside>

      <main class="content-panel">
        <div class="toolbar">
          <div class="toolbar-left">
            <span class="toolbar-title">全部服务</span>
            <span class="count-badge">{{ total }}</span>
            <button v-if="activeCategory" class="active-filter" @click="clearFilter('category')">
              {{ activeCategory }} <i>×</i>
            </button>
            <button v-if="keyword" class="active-filter" @click="clearFilter('keyword')">
              搜索: {{ keyword }} <i>×</i>
            </button>
            <button v-if="statusFilter" class="active-filter" @click="clearFilter('status')">
              {{ statusLabel }} <i>×</i>
            </button>
          </div>
          <div class="toolbar-right">
            <el-button size="small" text :icon="Refresh" @click="load">刷新</el-button>
            <el-button size="small" text :icon="Tools" @click="goDebug">调试台</el-button>
          </div>
        </div>

        <div v-loading="loading" class="panel-body">
          <!-- 空状态: 有筛选 -> 无结果; 无筛选 -> 引导注册 -->
          <div v-if="!loading && services.length === 0" class="empty-wrap">
            <template v-if="hasFilter">
              <div class="empty-art muted"><el-icon :size="34"><Search /></el-icon></div>
              <h3>没有匹配的服务</h3>
              <p>换个关键词，或清除当前筛选条件后再试</p>
              <el-button :icon="Refresh" @click="clearAllFilters">清除全部筛选</el-button>
            </template>
            <template v-else>
              <div class="empty-art">
                <span class="orbit one"></span><span class="orbit two"></span>
                <el-icon :size="38"><Connection /></el-icon>
              </div>
              <h3>还没有注册 MCP 服务</h3>
              <p>接入外部任意 MCP Server，注册并完成连通测试后即可在对话中使用它的工具</p>
              <div class="proto-chips">
                <span>Streamable HTTP</span><span>stdio</span><span>WebSocket</span>
              </div>
              <div class="empty-actions" v-if="isAdmin">
                <el-button type="primary" size="large" :icon="Plus" class="primary-btn" @click="openForm()">注册第一个服务</el-button>
                <el-button size="large" :icon="Document" @click="openExample">查看接入示例</el-button>
              </div>
              <div v-else class="empty-hint">请联系管理员注册 MCP 服务</div>
            </template>
          </div>

          <!-- 服务卡片 -->
          <div v-else :class="viewMode === 'grid' ? 'card-grid' : 'card-list'">
            <article v-for="s in services" :key="s.id" class="service-card" @click="openDetail(s)">
              <div class="card-top">
                <div class="svc-icon" :style="iconStyle(s)">{{ s.icon || (s.name || 'M').charAt(0) }}</div>
                <div class="svc-head">
                  <div class="svc-name">{{ s.name }}</div>
                  <div class="svc-sub"><span class="svc-code">{{ s.code }}</span> {{ s.provider || '自建服务' }}</div>
                </div>
                <el-dropdown v-if="isAdmin" trigger="click" @command="(cmd) => handleCommand(cmd, s)">
                  <el-button class="more-btn" text :icon="MoreFilled" @click.stop />
                  <template #dropdown>
                    <el-dropdown-menu>
                      <el-dropdown-item command="test" :icon="Connection">连通测试</el-dropdown-item>
                      <el-dropdown-item command="patrol" :icon="Warning">立即巡检</el-dropdown-item>
                      <el-dropdown-item command="edit" :icon="EditPen">编辑</el-dropdown-item>
                      <el-dropdown-item command="toggle" :icon="SwitchButton">{{ s.enabled === 1 ? '停用' : '启用' }}</el-dropdown-item>
                      <el-dropdown-item command="delete" :icon="Delete" divided>删除</el-dropdown-item>
                    </el-dropdown-menu>
                  </template>
                </el-dropdown>
              </div>

              <p class="svc-desc">{{ s.description || '暂无描述' }}</p>

              <div class="svc-tags">
                <span class="tag">{{ s.category || '其他' }}</span>
                <span class="tag ghost">{{ transportLabel(s.transport) }}</span>
                <span v-if="s.consecutiveFailures > 0" class="fail-count">失败 {{ s.consecutiveFailures }} 次</span>
                <span class="status-pill" :class="statusClass(s)" :title="s.lastError || ''"><i></i>{{ statusText(s) }}</span>
              </div>

              <div class="card-foot">
                <span><el-icon><Tools /></el-icon> {{ s.toolCount ?? 0 }} 个工具</span>
                <span>{{ s.lastPatrolTime ? `巡检 ${formatTime(s.lastPatrolTime)}` : (s.lastTestTime ? `测试 ${formatTime(s.lastTestTime)}` : '尚未测试') }}</span>
              </div>
            </article>
          </div>
        </div>

        <div v-if="total > size" class="pager">
          <el-pagination
            v-model:current-page="page"
            :page-size="size"
            :total="total"
            layout="prev, pager, next"
            background
            @current-change="load"
          />
        </div>
      </main>
    </div>

    <!-- 注册 / 编辑抽屉 -->
    <el-drawer v-model="formVisible" :title="form.id ? '编辑 MCP 服务' : '注册 MCP 服务'" size="580px" destroy-on-close class="mcp-drawer">
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top" class="svc-form">
        <div class="form-section">基础信息</div>
        <div class="form-row">
          <el-form-item label="服务名称" prop="name">
            <el-input v-model="form.name" placeholder="如: 企业信息查询" maxlength="64" />
          </el-form-item>
          <el-form-item label="服务编码" prop="code">
            <el-input v-model="form.code" :disabled="!!form.id" placeholder="如: enterprise-search" />
          </el-form-item>
        </div>
        <div class="form-row">
          <el-form-item label="分类" prop="category">
            <el-select v-model="form.category" filterable allow-create default-first-option placeholder="选择或输入分类" style="width: 100%">
              <el-option v-for="c in categoryOptions" :key="c" :label="c" :value="c" />
            </el-select>
          </el-form-item>
          <el-form-item label="提供方">
            <el-input v-model="form.provider" placeholder="如: 云市场 / 自建" />
          </el-form-item>
        </div>
        <el-form-item label="简介">
          <el-input v-model="form.description" type="textarea" :rows="2" maxlength="500" show-word-limit placeholder="这个 MCP 能做什么" />
        </el-form-item>
        <el-form-item label="服务图标">
          <div class="icon-picker-row">
            <div class="icon-preview" :style="iconPreviewStyle">
              <img v-if="isImageIcon" :src="form.icon" alt="icon" />
              <span v-else>{{ form.icon || (form.name || 'M').charAt(0) }}</span>
            </div>
            <div class="icon-picker-main">
              <div class="icon-picker-actions">
                <el-popover v-model:visible="emojiPopVisible" placement="bottom-start" :width="330" trigger="click">
                  <template #reference>
                    <el-button :icon="Grid">从预设图标选择</el-button>
                  </template>
                  <div class="emoji-panel">
                    <div v-for="g in EMOJI_GROUPS" :key="g.label" class="emoji-group">
                      <div class="emoji-group-title">{{ g.label }}</div>
                      <div class="emoji-grid">
                        <button v-for="e in g.items" :key="e" type="button" class="emoji-item" @click="pickEmoji(e)">{{ e }}</button>
                      </div>
                    </div>
                  </div>
                </el-popover>
                <el-button text @click="form.icon = ''">清除</el-button>
              </div>
              <el-input v-model="form.icon" placeholder="也可直接填 emoji 或图片 URL" />
              <div class="form-hint">留空自动取服务名称首字；支持 emoji 或 http(s) 图片地址，左侧为卡片上的实际效果</div>
            </div>
          </div>
        </el-form-item>

        <el-form-item label="图标底色">
          <div class="color-picker-row">
            <el-color-picker v-model="form.iconColor" :predefine="PRESET_COLORS" />
            <el-input v-model="form.iconColor" placeholder="#4f46e5" style="width: 130px" />
            <div class="color-swatches">
              <button
                v-for="c in PRESET_COLORS" :key="c" type="button" class="swatch"
                :style="{ background: c }" :title="c" @click="form.iconColor = c"
              />
            </div>
          </div>
          <div class="form-hint">留空则按服务编码自动生成渐变底色</div>
        </el-form-item>

        <div class="form-section">连接配置</div>
        <el-form-item label="传输方式" prop="transport">
          <el-radio-group v-model="form.transport">
            <el-radio-button value="http">Streamable HTTP</el-radio-button>
            <el-radio-button value="stdio">stdio</el-radio-button>
            <el-radio-button value="websocket">WebSocket</el-radio-button>
          </el-radio-group>
          <div class="form-hint">HTTP 兼容 SSE 通道；stdio 由服务端 fork 子进程运行本地 MCP Server</div>
        </el-form-item>
        <el-form-item v-if="form.transport !== 'stdio'" label="服务地址" prop="url">
          <el-input v-model="form.url" placeholder="https://mcp.example.com/mcp" />
        </el-form-item>
        <template v-else>
          <el-form-item label="启动命令 (JSON 数组)">
            <el-input v-model="form.commandText" type="textarea" :rows="3" placeholder='["npx.cmd", "-y", "@modelcontextprotocol/server-filesystem", "/data"]' />
          </el-form-item>
          <el-form-item label="环境变量 (JSON 对象)">
            <el-input v-model="form.envText" type="textarea" :rows="2" placeholder='{"API_TOKEN": "xxx"}' />
          </el-form-item>
        </template>
        <el-form-item label="自定义请求头 (JSON 对象)">
          <el-input v-model="form.headersText" type="textarea" :rows="2" placeholder='{"Authorization": "Bearer sk-xxx"}' />
          <div class="form-hint">
            文档里的 ${DASHSCOPE_API_KEY} 是占位符，必须替换成真实密钥；返回 401 通常就是这里没配或没替换。敏感值加密落库，列表只显示脱敏形态
          </div>
        </el-form-item>

        <div class="form-section">高级</div>
        <div class="form-row">
          <el-form-item label="MCP 协议版本">
            <el-input v-model="form.protocolVersion" placeholder="留空用客户端默认" />
            <div class="form-hint">部分云市场 MCP 不容忍协议自动探测，若报 "answered neither ... protocol"，请填 2025-11-25</div>
          </el-form-item>
          <el-form-item label="超时 (秒)">
            <el-input-number v-model="form.timeoutSeconds" :min="5" :max="600" style="width: 100%" />
          </el-form-item>
        </div>
        <el-form-item label="备注">
          <el-input v-model="form.remark" placeholder="可选" />
        </el-form-item>
        <el-form-item label="启用状态">
          <el-switch v-model="form.enabledOn" active-text="启用 (加入对话工具集)" inactive-text="停用" />
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" class="primary-btn" @click="saveForm">保存并测试</el-button>
      </template>
    </el-drawer>

    <!-- 详情 / 调试抽屉 -->
    <el-drawer v-model="detailVisible" title="服务详情" size="min(1040px, 92vw)" destroy-on-close class="mcp-drawer">
      <template v-if="current">
        <div class="detail-head">
          <div class="svc-icon large" :style="iconStyle(current)">{{ current.icon || current.name.charAt(0) }}</div>
          <div class="detail-title">
            <h3>{{ current.name }} <span class="svc-code">{{ current.code }}</span></h3>
            <p>{{ current.description || '暂无描述' }}</p>
          </div>
          <span class="status-pill" :class="statusClass(current)"><i></i>{{ statusText(current) }}</span>
        </div>
        <div class="detail-actions">
          <el-button size="small" :icon="Connection" :loading="testing" @click="testOne(current)">连通测试</el-button>
          <el-button v-if="isAdmin" size="small" :icon="Warning" :loading="patrolling" @click="patrolOne(current)">立即巡检</el-button>
          <el-button v-if="isAdmin" size="small" :icon="EditPen" @click="openForm(current)">编辑</el-button>
          <el-button v-if="isAdmin" size="small" :icon="SwitchButton" @click="toggleOne(current)">
            {{ current.enabled === 1 ? '停用' : '启用' }}
          </el-button>
        </div>

        <el-tabs v-model="detailTab" class="detail-tabs">
          <el-tab-pane label="概览" name="overview">
            <el-descriptions :column="2" border size="small">
              <el-descriptions-item label="分类">{{ current.category || '其他' }}</el-descriptions-item>
              <el-descriptions-item label="提供方">{{ current.provider || '自建服务' }}</el-descriptions-item>
              <el-descriptions-item label="传输方式">{{ transportLabel(current.transport) }}</el-descriptions-item>
              <el-descriptions-item label="地址/命令">{{ current.transport === 'stdio' ? (current.command || []).join(' ') : (current.url || '-') }}</el-descriptions-item>
              <el-descriptions-item label="工具数">{{ current.toolCount ?? 0 }}</el-descriptions-item>
              <el-descriptions-item label="最近测试">{{ current.lastTestTime ? formatTime(current.lastTestTime) : '尚未测试' }}</el-descriptions-item>
              <el-descriptions-item label="巡检开关">{{ current.patrolEnabled === 0 ? '已关闭' : '开启中' }}</el-descriptions-item>
              <el-descriptions-item label="最近巡检">{{ current.lastPatrolTime ? formatTime(current.lastPatrolTime) : '尚未巡检' }}</el-descriptions-item>
              <el-descriptions-item label="连续失败">{{ current.consecutiveFailures ?? 0 }} 次</el-descriptions-item>
              <el-descriptions-item label="请求头" :span="2">
                <span v-if="!current.headers || !Object.keys(current.headers).length">无</span>
                <el-tag v-for="(v, k) in current.headers" :key="k" size="small" effect="plain" class="head-tag">{{ k }}: {{ v }}</el-tag>
              </el-descriptions-item>
              <el-descriptions-item v-if="current.lastError" label="最近错误" :span="2">
                <span class="err-text">{{ current.lastError }}</span>
              </el-descriptions-item>
            </el-descriptions>
          </el-tab-pane>

          <el-tab-pane :label="`工具 (${tools.length})`" name="tools">
            <div v-loading="toolsLoading" class="tool-split">
              <div class="tool-list-pane">
                <div class="tool-list-head">
                  <span>工具列表 <b>{{ tools.length }}</b></span>
                  <span class="tool-list-hint">点击查看参数定义</span>
                </div>
                <div class="tool-list">
                  <div
                    v-for="(t, i) in tools" :key="t.name"
                    :class="['tool-item', { active: selectedTool && selectedTool.name === t.name }]"
                    role="button" tabindex="0"
                    @click="selectedTool = t"
                    @keydown.enter.prevent="selectedTool = t"
                    @keydown.space.prevent="selectedTool = t"
                  >
                    <div class="tool-item-top">
                      <span class="tool-index">{{ String(i + 1).padStart(2, '0') }}</span>
                      <b :title="t.name">{{ t.name }}</b>
                      <el-icon v-if="selectedTool && selectedTool.name === t.name" class="tool-chevron"><ArrowRight /></el-icon>
                    </div>
                    <span class="tool-desc" :title="t.description || '无描述'">{{ t.description || '无描述' }}</span>
                  </div>
                  <div v-if="!toolsLoading && !tools.length" class="tool-empty">暂无工具，请先做连通测试</div>
                </div>
              </div>
              <div class="tool-schema">
                <div class="schema-head">
                  <div class="schema-title">
                    <b>{{ selectedTool ? selectedTool.name : '参数 Schema' }}</b>
                    <span>{{ selectedTool ? (selectedTool.description || '该工具未返回描述') : '从左侧选择一个工具查看参数定义' }}</span>
                  </div>
                  <el-button v-if="selectedTool" size="small" text :icon="DocumentCopy" @click="copySchema">复制 JSON</el-button>
                </div>
                <pre>{{ selectedTool ? JSON.stringify(selectedTool.parameters || {}, null, 2) : '请先在左侧选择一个工具。\n工具的参数 Schema 会显示在这里，可直接用于调试调用。' }}</pre>
              </div>
            </div>
          </el-tab-pane>

          <el-tab-pane label="调试调用" name="debug">
            <div class="debug-pane">
              <el-form label-position="top">
                <el-form-item label="选择工具">
                  <el-select v-model="debugTool" placeholder="选择工具" style="width: 100%" filterable @change="onDebugToolChange">
                    <el-option v-for="t in tools" :key="t.name" :label="t.name" :value="t.name" />
                  </el-select>
                </el-form-item>
                <el-form-item label="参数 (JSON)">
                  <el-input v-model="debugArgs" type="textarea" :rows="5" placeholder='{"cp_name": "鸡蛋"}' />
                  <div class="arg-hint">
                    <span>需为 JSON 对象：key 取自工具 Schema 的 properties，required 为必填；纯文本不是合法 JSON</span>
                    <div class="arg-actions">
                      <el-button size="small" text type="primary" @click="onDebugToolChange">生成参数模板</el-button>
                      <el-button
                        size="small" text type="primary" :icon="MagicStick"
                        :loading="generating" :disabled="!debugTool || !isAdmin" @click="generateArgs"
                      >AI 生成测试数据</el-button>
                    </div>
                  </div>
                </el-form-item>
              </el-form>
              <el-button type="primary" :icon="Connection" :loading="calling" :disabled="!debugTool || !isAdmin" class="primary-btn" @click="runTool">执行</el-button>

              <!-- 执行结果: 通用动态可视化面板(任意 MCP 返回结构自适应) -->
              <div v-if="debugResult !== null || resultError" class="result-panel">
                <div class="result-head">
                  <div class="result-head-left">
                    <span class="result-status" :class="resultError ? 'fail' : 'ok'">
                      <i></i>{{ resultError ? '调用失败' : '执行成功' }}
                    </span>
                    <span class="result-meta">{{ resultMeta }}</span>
                  </div>
                  <div class="result-actions">
                    <div v-if="parsedResult" class="view-switch">
                      <button
                        v-for="v in resultViews" :key="v.key"
                        :class="['view-btn', { active: effectiveView === v.key }]"
                        :disabled="v.disabled" @click="resultView = v.key"
                      >{{ v.label }}</button>
                    </div>
                    <el-button size="small" text :icon="DocumentCopy" @click="copyText(resultError || debugResult, '结果已复制')">复制</el-button>
                  </div>
                </div>

                <div v-if="resultError" class="result-error">{{ resultError }}</div>

                <template v-else-if="!parsedResult">
                  <pre class="result-raw">{{ debugResult }}</pre>
                  <div class="form-hint" style="padding: 0 14px 12px">结果不是 JSON，已按原始文本展示</div>
                </template>

                <template v-else>
                  <div v-if="summaryCards.length && effectiveView === 'visual'" class="result-cards">
                    <div v-for="c in summaryCards" :key="c.label" class="result-card">
                      <span>{{ c.label }}</span>
                      <b :title="String(c.raw)">{{ c.value }}</b>
                    </div>
                  </div>

                  <div v-if="effectiveView === 'visual'" class="result-toolbar">
                    <el-input v-model="resultSearch" size="small" clearable placeholder="搜索字段名或值" :prefix-icon="Search" style="width: 220px" />
                    <span class="result-count">{{ treeRows.length }} 个节点 · 点击分组可折叠</span>
                    <el-button size="small" text @click="setAllCollapsed(false)">全部展开</el-button>
                    <el-button size="small" text @click="setAllCollapsed(true)">全部折叠</el-button>
                  </div>

                  <div v-if="effectiveView === 'visual'" class="result-tree">
                    <div v-for="row in treeRows" :key="row.path" class="tree-row" :style="{ paddingLeft: (row.depth * 16 + 10) + 'px' }">
                      <button v-if="row.kind === 'group'" class="tree-toggle" @click="togglePath(row.path)">
                        {{ collapsedPaths.has(row.path) ? '▸' : '▾' }}
                      </button>
                      <span v-else class="tree-toggle placeholder"></span>
                      <span class="tree-key">{{ row.key || '$' }}</span>
                      <span v-if="row.kind === 'group'" class="tree-type">{{ row.type }}</span>
                      <template v-else>
                        <span class="tree-value" :class="'v-' + row.type" :title="cellText(row.value)">
                          <img v-if="isImageUrl(row.value)" :src="row.value" alt="" class="tree-thumb" />
                          <a v-else-if="isUrl(row.value)" :href="row.value" target="_blank" rel="noopener">{{ cellText(row.value) }}</a>
                          <template v-else>{{ cellText(row.value) }}</template>
                        </span>
                        <span class="tree-type">{{ row.type }}</span>
                      </template>
                    </div>
                    <div v-if="!treeRows.length" class="result-empty">没有匹配的字段</div>
                  </div>

                  <div v-else-if="effectiveView === 'table'" class="result-table-wrap">
                    <table class="result-table">
                      <thead><tr><th>#</th><th v-for="c in tableData.cols" :key="c">{{ c }}</th></tr></thead>
                      <tbody>
                        <tr v-for="(r, i) in tableData.rows" :key="i">
                          <td>{{ i + 1 }}</td>
                          <td v-for="c in tableData.cols" :key="c" :title="cellText(r?.[c])">{{ cellText(r?.[c]) }}</td>
                        </tr>
                      </tbody>
                    </table>
                    <div class="form-hint">共 {{ tableData.rows.length }} 行，最多展示 50 行 / 12 列；复杂嵌套请切到树视图</div>
                  </div>

                  <pre v-else class="result-raw">{{ parsedResult.pretty }}</pre>
                </template>
              </div>
            </div>
          </el-tab-pane>
        </el-tabs>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  Search, Plus, Grid, List, MoreFilled, Refresh, Connection, Tools, Box,
  Delete, EditPen, SwitchButton, DocumentCopy, Document, Link, Operation,
  MagicStick, Coin, DataLine, SetUp, Cpu, CircleCheck, Warning, ArrowRight, Compass
} from '@element-plus/icons-vue'
import { useAuthStore } from '@/stores/auth'
import {
  listMcpServices, listMcpCategories, createMcpService, updateMcpService,
  deleteMcpService, toggleMcpService, testMcpService,
  listMcpServiceTools, callMcpServiceTool, generateSampleArgs, patrolMcpService
} from '@/api/mcp'

const auth = useAuthStore()
const router = useRouter()
const isAdmin = computed(() => auth.isAdmin)

const services = ref([])
const categories = ref([{ name: '全部', count: 0 }])
const total = ref(0)
const page = ref(1)
const size = 50
const keyword = ref('')
const activeCategory = ref('')
const statusFilter = ref('')
const viewMode = ref('grid')
const loading = ref(false)
let searchTimer = null

/** 主状态: 全部 / 正常 / 未测试 */
const primaryStatusOptions = [
  { value: '', label: '全部状态', dot: 'all' },
  { value: 'ok', label: '正常', dot: 'ok', hint: '连通测试或定时巡检通过' },
  { value: 'untested', label: '未测试', dot: 'idle', hint: '尚未做过连通测试' }
]
/** 异常细分: 来源不同, 收敛成一组展示 */
const problemStatusOptions = [
  { value: 'fail', label: '连接异常', dot: 'fail', hint: '手动连通测试失败' },
  { value: 'down', label: '巡检异常', dot: 'down', hint: '定时 ping 失败或临时握手失败' },
  { value: 'persistent-down', label: '持续异常', dot: 'persistent', hint: '巡检连续失败达到阈值' }
]
const statusOptions = [...primaryStatusOptions, ...problemStatusOptions]
const statusCounts = ref({})
const allTotal = ref(0)
/** 各状态计数基于不带筛选的全量快照, 切换筛选时数字保持稳定 */
function statusCount(v) {
  return v ? (statusCounts.value[v] || 0) : allTotal.value
}
const hasFilter = computed(() => !!(keyword.value || activeCategory.value || statusFilter.value))
const statusLabel = computed(() => statusOptions.find((o) => o.value === statusFilter.value)?.label || '')
const stats = computed(() => ({
  total: total.value,
  enabled: services.value.filter((s) => s.enabled === 1).length,
  tools: services.value.reduce((n, s) => n + (s.toolCount || 0), 0),
  failed: services.value.filter((s) => ['fail', 'down', 'persistent-down'].includes(s.status)).length
}))

const categoryOptions = ['信息检索', '内容生成', '金融服务', '信息核验', '物流交通', '生活消费', '开发工具', '其他']
const CAT_ICONS = {
  '信息检索': Compass, '内容生成': MagicStick, '金融服务': Coin, '信息核验': Operation,
  '物流交通': Link, '生活消费': DataLine, '开发工具': Cpu, '其他': SetUp
}
const catIcon = (name) => CAT_ICONS[name] || Tools

// ==================== 列表 ====================

async function load() {
  loading.value = true
  try {
    const [listRes, catRes, allRes] = await Promise.all([
      listMcpServices({
        keyword: keyword.value || undefined,
        category: activeCategory.value || undefined,
        status: statusFilter.value || undefined,
        page: page.value,
        size
      }),
      listMcpCategories(),
      // 全量快照: 只用于左侧状态栏计数, 不受当前筛选影响
      listMcpServices({ page: 1, size: 200 })
    ])
    services.value = listRes.records || []
    total.value = listRes.total || 0
    categories.value = catRes || [{ name: '全部', count: 0 }]
    const counts = {}
    for (const s of (allRes.records || [])) {
      const k = s.status || 'untested'
      counts[k] = (counts[k] || 0) + 1
    }
    statusCounts.value = counts
    allTotal.value = allRes.total || (allRes.records || []).length
  } catch (e) {
    ElMessage.error('加载 MCP 服务失败: ' + (e.message || '未知错误'))
  } finally {
    loading.value = false
  }
}

function onKeywordInput() {
  clearTimeout(searchTimer)
  searchTimer = setTimeout(() => { page.value = 1; load() }, 300)
}

function selectCategory(c) {
  activeCategory.value = c.name === '全部' ? '' : c.name
  page.value = 1
  load()
}

function setStatus(v) {
  statusFilter.value = v
  page.value = 1
  load()
}

function clearFilter(type) {
  if (type === 'category') activeCategory.value = ''
  else if (type === 'keyword') keyword.value = ''
  else if (type === 'status') statusFilter.value = ''
  page.value = 1
  load()
}

function clearAllFilters() {
  keyword.value = ''
  activeCategory.value = ''
  statusFilter.value = ''
  page.value = 1
  load()
}

const transportLabel = (t) => ({ http: 'Streamable HTTP', stdio: 'stdio', websocket: 'WebSocket' }[t] || t || '-')

function statusText(s) {
  if (s.enabled !== 1) return '已停用'
  return {
    ok: '连接正常', fail: '连接异常', down: '巡检异常',
    'persistent-down': '持续异常', untested: '未测试'
  }[s.status] || '未测试'
}
function statusClass(s) {
  if (s.enabled !== 1) return 'off'
  if (s.status === 'persistent-down') return 'persistent'
  return { ok: 'ok', fail: 'fail', down: 'fail' }[s.status] || 'untested'
}
function iconStyle(s) {
  return { background: s.iconColor || gradientOf(s.code || s.name || '') }
}
function gradientOf(seed) {
  const palettes = [
    'linear-gradient(135deg,#5b8cff,#7f6bff)', 'linear-gradient(135deg,#22c1a6,#0f9b8e)',
    'linear-gradient(135deg,#ff9a5a,#ff6a88)', 'linear-gradient(135deg,#7f7cf7,#4f46e5)',
    'linear-gradient(135deg,#38bdf8,#2563eb)', 'linear-gradient(135deg,#f59e0b,#ef4444)'
  ]
  let h = 0
  for (const ch of seed) h = (h * 31 + ch.charCodeAt(0)) >>> 0
  return palettes[h % palettes.length]
}
function formatTime(v) {
  if (!v) return '-'
  return String(v).replace('T', ' ').slice(0, 16)
}

// ==================== 表单 ====================

const formVisible = ref(false)
const saving = ref(false)
const formRef = ref()
const form = reactive(blankForm())

/** 注册表单的图标/底色预设: 点选为主, 手输为辅 */
const EMOJI_GROUPS = [
  { label: '通用', items: ['🤖', '🧩', '⚙️', '🔗', '🌐', '📦', '⭐', '🚀', '💬', '📊', '🛠️', '🔖'] },
  { label: '信息检索', items: ['🔎', '🔍', '📚', '🗂️', '📰', '🗺️', '📄', '🧭'] },
  { label: '内容 / 音视频', items: ['🎵', '🎧', '🎬', '🎨', '✍️', '📝', '🖼️', '🖊️'] },
  { label: '金融 / 数据', items: ['💰', '📈', '💳', '🏦', '🧮', '📅', '🗃️', '📡'] },
  { label: '生活 / 出行', items: ['🍜', '🎫', '🚗', '✈️', '🏨', '🌤️', '🛒', '☕'] },
  { label: '开发工具', items: ['💻', '🐳', '🔧', '🧪', '📱', '🗄️', '🧠', '📇'] }
]
const PRESET_COLORS = [
  '#4f46e5', '#5b8cff', '#2563eb', '#7f7cf7', '#8b5cf6',
  '#0f9b6c', '#22c1a6', '#f59e0b', '#ef4444', '#ff6a88'
]
const emojiPopVisible = ref(false)
const isImageIcon = computed(() => /^(https?:\/\/|data:image\/)/i.test(form.icon || ''))
const iconPreviewStyle = computed(() => ({
  background: form.iconColor || gradientOf(form.code || form.name || '')
}))
function pickEmoji(e) {
  form.icon = e
  emojiPopVisible.value = false
}

function blankForm() {
  return {
    id: null, name: '', code: '', category: '开发工具', provider: '', description: '',
    icon: '', iconColor: '', transport: 'http', url: '', commandText: '[]', envText: '{}',
    headersText: '{}', protocolVersion: '', timeoutSeconds: 60, remark: '', enabledOn: true
  }
}

const rules = {
  name: [{ required: true, message: '请输入服务名称', trigger: 'blur' }],
  code: [
    { required: true, message: '请输入服务编码', trigger: 'blur' },
    { pattern: /^[a-z][a-z0-9_-]{1,31}$/, message: '小写字母开头，仅含小写字母/数字/_-，长度 2~32', trigger: 'blur' }
  ],
  category: [{ required: true, message: '请选择分类', trigger: 'change' }],
  transport: [{ required: true, message: '请选择传输方式', trigger: 'change' }],
  url: [{ required: true, message: '请输入服务地址', trigger: 'blur' }]
}

function openForm(s) {
  Object.assign(form, blankForm())
  if (s) {
    Object.assign(form, {
      id: s.id, name: s.name, code: s.code, category: s.category || '其他',
      provider: s.provider || '', description: s.description || '', icon: s.icon || '',
      iconColor: s.iconColor || '', transport: s.transport || 'http', url: s.url || '',
      commandText: JSON.stringify(s.command || [], null, 2),
      envText: JSON.stringify(s.env || {}, null, 2),
      headersText: JSON.stringify(s.headers || {}, null, 2),
      protocolVersion: s.protocolVersion || '', timeoutSeconds: s.timeoutSeconds || 60,
      remark: s.remark || '', enabledOn: s.enabled === 1
    })
  }
  formVisible.value = true
}

/** 接入示例: 预填一份可直接改的 Streamable HTTP 配置(不保存) */
function openExample() {
  openForm()
  Object.assign(form, {
    name: '示例 · 企业信息查询', code: 'demo-enterprise',
    category: '信息检索', provider: '示例配置(请替换)',
    description: '演示如何接入一个 Streamable HTTP MCP 服务，请替换成你自己的地址与请求头后再保存',
    icon: '🔎', transport: 'http', url: 'https://mcp.example.com/mcp',
    headersText: JSON.stringify({ Authorization: 'Bearer <your-token>' }, null, 2),
    enabledOn: false
  })
}

function parseJson(text, fallback, label, expectArray) {
  if (!text || !text.trim()) return fallback
  let v
  try { v = JSON.parse(text) } catch (e) { throw new Error(`${label} 不是合法 JSON: ${e.message}`) }
  if (expectArray && !Array.isArray(v)) throw new Error(`${label} 必须是 JSON 数组`)
  if (!expectArray && (Array.isArray(v) || typeof v !== 'object' || v === null)) throw new Error(`${label} 必须是 JSON 对象`)
  return v
}

async function saveForm() {
  await formRef.value.validate()
  let dto
  try {
    dto = {
      name: form.name, code: form.code, category: form.category, provider: form.provider,
      description: form.description, icon: form.icon, iconColor: form.iconColor,
      transport: form.transport, url: form.transport === 'stdio' ? '' : form.url,
      command: form.transport === 'stdio' ? parseJson(form.commandText, [], '启动命令', true) : [],
      env: form.transport === 'stdio' ? parseJson(form.envText, {}, '环境变量') : {},
      headers: parseJson(form.headersText, {}, '请求头'),
      protocolVersion: form.protocolVersion || null, timeoutSeconds: form.timeoutSeconds,
      remark: form.remark, enabled: form.enabledOn ? 1 : 0
    }
  } catch (e) {
    ElMessage.error(e.message)
    return
  }
  saving.value = true
  try {
    const id = form.id ? (await updateMcpService(form.id, dto), form.id) : await createMcpService(dto)
    formVisible.value = false
    await load()
    ElMessage.success(form.id ? '服务已更新，正在连通测试…' : '服务已注册，正在连通测试…')
    const res = await testMcpService(id)
    if (res && res.success) ElMessage.success(`连接成功 · 发现 ${res.toolCount} 个工具 (${res.durationMs}ms)`)
    else ElMessage.warning('连接失败: ' + (res?.error || '未知原因'))
    await load()
  } catch (e) {
    ElMessage.error('保存失败: ' + (e.message || '未知错误'))
  } finally {
    saving.value = false
  }
}

// ==================== 操作 ====================

const testing = ref(false)
async function testOne(s) {
  testing.value = true
  try {
    const res = await testMcpService(s.id)
    if (res && res.success) ElMessage.success(`连接成功 · 发现 ${res.toolCount} 个工具 (${res.durationMs}ms)`)
    else ElMessage.error('连接失败: ' + (res?.error || '未知原因'))
    await load()
    if (current.value && current.value.id === s.id) await loadTools()
  } catch (e) {
    ElMessage.error('测试失败: ' + (e.message || '未知错误'))
  } finally {
    testing.value = false
  }
}

async function toggleOne(s) {
  try {
    await toggleMcpService(s.id)
    ElMessage.success(s.enabled === 1 ? '已停用，工具已从对话中摘除' : '已启用，下次对话生效')
    await load()
  } catch (e) {
    ElMessage.error('操作失败: ' + (e.message || '未知错误'))
  }
}

async function deleteOne(s) {
  try {
    await ElMessageBox.confirm(
      `确认删除「${s.name}」？将同时断开该服务的连接，且不可恢复。`,
      '删除 MCP 服务', { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }
    )
  } catch { return }
  try {
    await deleteMcpService(s.id)
    ElMessage.success('已删除')
    if (detailVisible.value && current.value?.id === s.id) detailVisible.value = false
    await load()
  } catch (e) {
    ElMessage.error('删除失败: ' + (e.message || '未知错误'))
  }
}

const patrolling = ref(false)

/** 立即巡检: 同步探测一次并刷新列表与详情 */
async function patrolOne(s) {
  patrolling.value = true
  try {
    const r = await patrolMcpService(s.id)
    if (current.value && current.value.id === s.id) Object.assign(current.value, r)
    await load()
    ElMessage.success(r.status === 'ok' ? '巡检通过，服务健康' : `巡检异常：${r.error || '未知原因'}`)
  } catch (e) {
    ElMessage.error('巡检失败: ' + (e.message || '未知错误'))
  } finally {
    patrolling.value = false
  }
}

function handleCommand(cmd, s) {
  if (cmd === 'test') testOne(s)
  else if (cmd === 'patrol') patrolOne(s)
  else if (cmd === 'edit') openForm(s)
  else if (cmd === 'toggle') toggleOne(s)
  else if (cmd === 'delete') deleteOne(s)
}

// ==================== 详情 / 工具 / 调试 ====================

const detailVisible = ref(false)
const detailTab = ref('overview')
const current = ref(null)
const tools = ref([])
const toolsLoading = ref(false)
const selectedTool = ref(null)
const debugTool = ref('')
const debugArgs = ref('{}')
const debugResult = ref(null)
const resultError = ref('')
const resultDuration = ref(0)
const resultView = ref('visual')
const resultSearch = ref('')
const collapsedPaths = ref(new Set())
const calling = ref(false)
const generating = ref(false)

async function openDetail(s) {
  current.value = s
  detailTab.value = 'overview'
  tools.value = []
  selectedTool.value = null
  debugTool.value = ''
  debugResult.value = null
  resultError.value = ''
  resultView.value = 'visual'
  resultSearch.value = ''
  collapsedPaths.value = new Set()
  detailVisible.value = true
  await loadTools()
}

/** 按工具 Schema 生成参数模板: properties 的每个字段一个 key, 按类型给空值 */
function schemaTemplate(t) {
  let schema = t?.parameters
  if (typeof schema === 'string') {
    try { schema = JSON.parse(schema) } catch { schema = {} }
  }
  const props = schema?.properties || {}
  const keys = Object.keys(props)
  if (!keys.length) return '{}'
  const obj = {}
  keys.forEach((k) => {
    const type = props[k]?.type
    obj[k] = type === 'number' || type === 'integer' ? 0
      : type === 'boolean' ? false
      : type === 'array' ? []
      : type === 'object' ? {}
      : ''
  })
  return JSON.stringify(obj, null, 2)
}

function onDebugToolChange() {
  const t = tools.value.find((x) => x.name === debugTool.value)
  debugArgs.value = t ? schemaTemplate(t) : '{}'
}

async function loadTools() {
  if (!current.value) return
  toolsLoading.value = true
  try {
    tools.value = (await listMcpServiceTools(current.value.id)) || []
    if (tools.value.length && !selectedTool.value) {
      selectedTool.value = tools.value[0]
      debugTool.value = tools.value[0].name
      debugArgs.value = schemaTemplate(tools.value[0])
    }
  } catch (e) {
    ElMessage.warning('工具列表加载失败: ' + (e.message || '未知错误'))
  } finally {
    toolsLoading.value = false
  }
}

function copySchema() {
  if (!selectedTool.value) return
  navigator.clipboard.writeText(JSON.stringify(selectedTool.value.parameters || {}, null, 2))
    .then(() => ElMessage.success('Schema 已复制'))
    .catch(() => ElMessage.warning('复制失败'))
}

/** 让大模型按工具 Schema 生成一组可直接调试的示例参数 */
async function generateArgs() {
  const t = tools.value.find((x) => x.name === debugTool.value)
  if (!t) {
    ElMessage.warning('请先选择一个工具')
    return
  }
  generating.value = true
  try {
    const args = await generateSampleArgs({
      toolName: t.name,
      description: t.description || '',
      parameters: t.parameters || {}
    })
    debugArgs.value = JSON.stringify(args || {}, null, 2)
    debugResult.value = null
    resultError.value = ''
    ElMessage.success('已生成示例参数，可直接执行或按需修改')
  } catch (e) {
    ElMessage.error('AI 生成失败: ' + (e.message || '未知错误'))
  } finally {
    generating.value = false
  }
}

// ==================== 调试结果可视化(通用, 不依赖具体 MCP 结构) ====================

/** 从任意文本中提取一个完整的 JSON 片段(跳过字符串内的括号, 支持 markdown 围栏) */
function extractJsonCandidate(text) {
  let t = String(text ?? '').trim()
  const fence = t.match(/```(?:json)?\s*([\s\S]*?)```/i)
  if (fence) t = fence[1].trim()
  const starts = [t.indexOf('{'), t.indexOf('[')].filter((i) => i >= 0)
  if (!starts.length) return null
  const start = Math.min(...starts)
  const stack = []
  let inStr = false
  let esc = false
  for (let i = start; i < t.length; i++) {
    const ch = t[i]
    if (inStr) {
      if (esc) esc = false
      else if (ch === '\\') esc = true
      else if (ch === '"') inStr = false
      continue
    }
    if (ch === '"') { inStr = true; continue }
    if (ch === '{' || ch === '[') stack.push(ch === '{' ? '}' : ']')
    else if (ch === '}' || ch === ']') {
      if (ch !== stack.pop()) return null
      if (!stack.length) return t.slice(start, i + 1)
    }
  }
  return null
}

/** 字符串值是 JSON 时解析出来(用于展开 longblob 这类「JSON 字符串」字段) */
function tryParseNested(v) {
  if (typeof v !== 'string') return null
  const t = v.trim()
  if (t.length < 2 || (t[0] !== '{' && t[0] !== '[')) return null
  try { return JSON.parse(t) } catch { return null }
}

function kindOf(v) {
  if (Array.isArray(v)) return `数组 (${v.length} 项)`
  if (v && typeof v === 'object') return `对象 (${Object.keys(v).length} 字段)`
  return typeof v
}

/** MCP 常把业务 JSON 包在 {type:'text', text:'{...}'} 里, 这里自动脱壳 */
function unwrapMcp(data, depth = 0) {
  if (depth > 3) return data
  const items = []
  if (Array.isArray(data)) items.push(...data)
  else if (data && typeof data === 'object') {
    items.push(data)
    const extra = ['content', 'result', 'data']
    extra.forEach((k) => { if (Array.isArray(data[k])) items.push(...data[k]) })
  }
  const texts = items
    .filter((x) => x && typeof x === 'object' && typeof x.text === 'string')
    .map((x) => x.text)
  if (!texts.length && data && typeof data === 'object' && typeof data.text === 'string') {
    texts.push(data.text)
  }
  if (texts.length) {
    const inner = smartParse(texts.join('\n'), depth + 1)
    if (inner) return inner.data
  }
  return data
}

function smartParse(text, depth = 0) {
  if (text === null || text === undefined) return null
  if (typeof text !== 'string') {
    return { data: text, pretty: JSON.stringify(text, null, 2), kind: kindOf(text) }
  }
  const s = text.trim()
  if (!s) return null
  let data
  let ok = false
  try { data = JSON.parse(s); ok = true } catch { /* 尝试从文本中截取 */ }
  if (!ok) {
    const candidate = extractJsonCandidate(s)
    if (!candidate) return null
    try { data = JSON.parse(candidate); ok = true } catch { return null }
  }
  if (!ok) return null
  const unwrapped = unwrapMcp(data, depth)
  return { data: unwrapped, pretty: JSON.stringify(unwrapped, null, 2), kind: kindOf(unwrapped) }
}

const parsedResult = computed(() =>
  (resultError.value || debugResult.value === null) ? null : smartParse(debugResult.value))

const resultMeta = computed(() => {
  const size = String(debugResult.value ?? '').length
  const kind = resultError.value ? '执行异常' : (parsedResult.value?.kind || '纯文本')
  return `${kind} · ${size} 字符 · ${resultDuration.value}ms`
})

function isUrl(v) { return typeof v === 'string' && /^https?:\/\//i.test(v) }
function isImageUrl(v) { return isUrl(v) && /\.(png|jpe?g|gif|webp|svg)(\?|$)/i.test(v) }

function cellText(v) {
  if (v === null) return 'null'
  if (v === undefined) return ''
  const s = typeof v === 'object' ? JSON.stringify(v) : String(v)
  return s.length > 160 ? s.slice(0, 160) + '…' : s
}

/** 把任意 JSON 树扁平成可折叠的行(容器 + 叶子), 无需递归组件 */
function buildTreeRows(data) {
  const rows = []
  const MAX = 800
  const groupType = (v) => Array.isArray(v) ? `array[${v.length}]`
    : (v && typeof v === 'object') ? `object{${Object.keys(v).length}}` : typeof v
  function walk(v, key, depth, parent) {
    if (rows.length >= MAX) return
    const path = parent ? `${parent}.${key}` : (key || '$')
    const nested = tryParseNested(v)
    if (nested !== null) {
      rows.push({ path, key, depth, kind: 'group', type: `${groupType(nested)} · 已展开` })
      pushChildren(nested, depth + 1, path)
      return
    }
    if (Array.isArray(v)) {
      rows.push({ path, key, depth, kind: 'group', type: groupType(v) })
      v.forEach((item, i) => walk(item, `[${i}]`, depth + 1, path))
      return
    }
    if (v && typeof v === 'object') {
      rows.push({ path, key, depth, kind: 'group', type: groupType(v) })
      Object.keys(v).forEach((k) => walk(v[k], k, depth + 1, path))
      return
    }
    rows.push({ path, key, depth, kind: 'leaf', type: v === null ? 'null' : typeof v, value: v })
  }
  function pushChildren(v, depth, parent) {
    if (Array.isArray(v)) v.forEach((item, i) => walk(item, `[${i}]`, depth, parent))
    else if (v && typeof v === 'object') Object.keys(v).forEach((k) => walk(v[k], k, depth, parent))
  }
  walk(data, '', 0, '')
  return rows
}

const treeRows = computed(() => {
  if (!parsedResult.value) return []
  const rows = buildTreeRows(parsedResult.value.data)
  const q = resultSearch.value.trim().toLowerCase()
  if (q) {
    const keep = new Set()
    rows.forEach((r) => {
      const hay = `${r.key} ${r.kind === 'leaf' ? cellText(r.value) : r.type}`.toLowerCase()
      if (!hay.includes(q)) return
      const parts = r.path.split('.')
      for (let i = 1; i <= parts.length; i++) keep.add(parts.slice(0, i).join('.'))
      // 命中的是分组时连同子节点一起展示, 避免只看到一个空壳分组
      if (r.kind === 'group') {
        rows.forEach((child) => {
          if (child.path.startsWith(r.path + '.')) keep.add(child.path)
        })
      }
    })
    return rows.filter((r) => keep.has(r.path))
  }
  const visible = []
  let skip = null
  for (const row of rows) {
    if (skip && (row.path === skip || row.path.startsWith(skip + '.'))) continue
    skip = null
    visible.push(row)
    if (row.kind === 'group' && collapsedPaths.value.has(row.path)) skip = row.path
  }
  return visible
})

/** 顶层标量字段概览; 若只有一个字段且是嵌套 JSON, 用展开后的对象生成卡片 */
const summaryCards = computed(() => {
  let src = parsedResult.value?.data
  if (!src) return []
  if (Array.isArray(src)) src = src[0] || {}
  else if (src && typeof src === 'object') {
    const entries = Object.entries(src)
    if (entries.length === 1) {
      const nested = tryParseNested(entries[0][1])
      if (nested && typeof nested === 'object') src = Array.isArray(nested) ? (nested[0] || {}) : nested
    }
  }
  if (!src || typeof src !== 'object') return []
  return Object.entries(src)
    .filter(([, v]) => v === null || ['number', 'boolean'].includes(typeof v)
      || (typeof v === 'string' && v.length <= 60))
    .slice(0, 8)
    .map(([label, raw]) => ({ label, raw, value: cellText(raw) }))
})

/** 找结果里「最像主数据」的数组, 生成通用表格 */
const tableData = computed(() => {
  const data = parsedResult.value?.data
  if (!data) return null
  function findArray(v, depth) {
    if (depth > 3 || !v || typeof v !== 'object') return null
    if (Array.isArray(v)) return v
    for (const k of Object.keys(v)) {
      const found = findArray(v[k], depth + 1)
      if (found) return found
    }
    return null
  }
  const arr = findArray(data, 0)
  if (!arr || !arr.length) return null
  const cols = [...new Set(arr.flatMap((x) =>
    x && typeof x === 'object' && !Array.isArray(x) ? Object.keys(x) : []))].slice(0, 12)
  if (!cols.length) return null
  return { rows: arr.slice(0, 50), cols }
})

const resultViews = computed(() => [
  { key: 'visual', label: '可视化', disabled: false },
  { key: 'table', label: '表格', disabled: !tableData.value },
  { key: 'raw', label: '原始 JSON', disabled: false }
])
const effectiveView = computed(() =>
  (resultView.value === 'table' && !tableData.value) ? 'raw' : resultView.value)

function togglePath(p) {
  const next = new Set(collapsedPaths.value)
  next.has(p) ? next.delete(p) : next.add(p)
  collapsedPaths.value = next
}
function setAllCollapsed(collapse) {
  collapsedPaths.value = collapse
    ? new Set(buildTreeRows(parsedResult.value?.data).filter((r) => r.kind === 'group').map((r) => r.path))
    : new Set()
}
function copyText(text, msg) {
  navigator.clipboard.writeText(String(text ?? ''))
    .then(() => ElMessage.success(msg || '已复制'))
    .catch(() => ElMessage.warning('复制失败'))
}

async function runTool() {
  calling.value = true
  debugResult.value = null
  resultError.value = ''
  resultSearch.value = ''
  resultView.value = 'visual'
  collapsedPaths.value = new Set()
  const started = performance.now()
  try {
    let args
    try { args = JSON.parse(debugArgs.value || '{}') } catch (e) { throw new Error('参数不是合法 JSON: ' + e.message) }
    const res = await callMcpServiceTool(current.value.id, debugTool.value, args)
    debugResult.value = typeof res === 'string' ? res : JSON.stringify(res, null, 2)
  } catch (e) {
    resultError.value = e.message || '未知错误'
  } finally {
    resultDuration.value = Math.round(performance.now() - started)
    calling.value = false
  }
}

const goDebug = () => router.push('/mcp/debug')

onMounted(load)
</script>

<style scoped>
.mcp-page {
  --ink: #1f2937;
  --muted: #6b7280;
  --sub: #9ca3af;
  --line: #e9edf5;
  --brand: #4f46e5;
  --panel-shadow: 0 1px 2px rgba(16, 24, 40, .03), 0 8px 24px rgba(31, 45, 80, .04);
  min-height: 100%;
  padding: 20px 24px 32px;
  background: #f5f7fb;
  color: var(--ink);
  box-sizing: border-box;
}

/* ---------- 头部 ---------- */
.page-head {
  display: flex; align-items: center; justify-content: space-between;
  gap: 24px; flex-wrap: wrap; margin-bottom: 20px;
}
.head-line { display: flex; align-items: center; gap: 10px; }
.page-head h1 { margin: 0; font-size: 24px; line-height: 1.3; font-weight: 700; letter-spacing: -.4px; }
.head-badge {
  display: inline-flex; align-items: center; gap: 5px;
  padding: 3px 9px; border-radius: 20px; font-size: 11.5px; font-weight: 600;
  color: #0f9b6c; background: #e9f9f2; border: 1px solid #d3f1e4;
}
.head-badge i { width: 6px; height: 6px; border-radius: 50%; background: #10b981; }
.page-head p { margin: 7px 0 0; font-size: 13px; color: var(--muted); }
.head-actions { display: flex; align-items: center; gap: 10px; }
.search-input { width: 264px; }
.search-input :deep(.el-input__wrapper) { border-radius: 9px; }
.view-seg {
  display: inline-flex; padding: 3px; gap: 2px; border-radius: 9px;
  background: #eef1f7; border: 1px solid var(--line);
}
.view-seg button {
  width: 34px; height: 30px; border: 0; border-radius: 7px; cursor: pointer;
  background: transparent; color: #8a93a6; font-size: 15px;
  display: inline-flex; align-items: center; justify-content: center; transition: all .15s;
}
.view-seg button:hover { color: var(--brand); }
.view-seg button.active { background: #fff; color: var(--brand); box-shadow: 0 1px 4px rgba(31, 45, 80, .12); }
.primary-btn :deep(.el-icon), .primary-btn { font-weight: 600; }

/* ---------- 指标条 ---------- */
.stat-row {
  display: grid; grid-template-columns: repeat(4, 1fr); gap: 14px; margin-bottom: 18px;
}
.stat-card {
  display: flex; align-items: center; gap: 14px;
  background: #fff; border: 1px solid var(--line); border-radius: 13px;
  padding: 16px 18px; box-shadow: var(--panel-shadow);
}
.stat-icon {
  width: 42px; height: 42px; flex: none; border-radius: 11px; color: #fff;
  display: flex; align-items: center; justify-content: center; font-size: 19px;
}
.stat-icon.indigo { background: linear-gradient(135deg, #6a7cff, #4f46e5); }
.stat-icon.green { background: linear-gradient(135deg, #34d399, #0f9b6c); }
.stat-icon.blue { background: linear-gradient(135deg, #38bdf8, #2563eb); }
.stat-icon.orange { background: linear-gradient(135deg, #fbbf24, #f97316); }
.stat-info { display: flex; flex-direction: column; gap: 3px; min-width: 0; }
.stat-info span { font-size: 12.5px; color: var(--muted); }
.stat-info b { font-size: 22px; line-height: 1.1; font-weight: 700; letter-spacing: -.5px; }

/* ---------- 工作区 ---------- */
.workspace { display: grid; grid-template-columns: 232px 1fr; gap: 16px; align-items: stretch; }
.side-panel, .content-panel {
  background: #fff; border: 1px solid var(--line); border-radius: 14px;
  box-shadow: var(--panel-shadow); box-sizing: border-box;
}
.side-panel {
  padding: 18px 14px; min-height: 560px;
  display: flex; flex-direction: column;
}
.side-head {
  display: flex; align-items: center; justify-content: space-between;
  padding: 0 8px 12px; font-size: 12px; font-weight: 700;
  color: #98a1b3; letter-spacing: .6px;
}
.side-head .el-icon { font-size: 14px; }
.cat-list { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 3px; }
.cat-list li {
  position: relative; display: flex; align-items: center; gap: 10px;
  height: 40px; padding: 0 11px; border-radius: 9px; cursor: pointer;
  font-size: 13.5px; color: #4b5568; transition: background .15s, color .15s;
}
.cat-list li:hover { background: #f5f7fc; }
.cat-list li.active { background: #eef2ff; color: var(--brand); font-weight: 600; }
.cat-list li.active::before {
  content: ''; position: absolute; left: 0; top: 10px; bottom: 10px;
  width: 3px; border-radius: 3px; background: var(--brand);
}
.cat-icon { font-size: 15px; flex: none; }
.cat-name { flex: 1; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.cat-count {
  font-size: 11.5px; font-weight: 600; color: #98a1b3;
  background: #f2f4f9; border-radius: 6px; padding: 2px 7px; min-width: 22px; text-align: center;
}
.cat-list li.active .cat-count { color: var(--brand); background: #e0e6ff; }
.side-divider { height: 1px; background: var(--line); margin: 18px 6px 14px; }
.side-reset {
  border: 0; background: transparent; color: var(--brand); font-size: 11.5px;
  padding: 3px 5px; border-radius: 5px; cursor: pointer;
}
.side-reset:hover { background: #eef2ff; }
.status-list { display: flex; flex-direction: column; gap: 2px; padding: 0 6px; }
.status-item {
  position: relative; display: flex; align-items: center; gap: 9px;
  height: 34px; padding: 0 10px; border: 0; border-radius: 8px;
  background: transparent; color: #4b5568; font-size: 12.5px;
  cursor: pointer; text-align: left; transition: background .15s, color .15s;
}
.status-item:hover { background: #f5f7fc; }
.status-item.active { background: #eef2ff; color: var(--brand); font-weight: 600; }
.status-item.active::before {
  content: ''; position: absolute; left: 0; top: 9px; bottom: 9px;
  width: 3px; border-radius: 3px; background: var(--brand);
}
.status-item.empty { opacity: .48; }
.status-dot { width: 7px; height: 7px; border-radius: 50%; flex: none; background: #c4cad6; }
.status-dot.all { background: var(--brand); }
.status-dot.ok { background: #10b981; }
.status-dot.idle { background: #c4cad6; }
.status-dot.fail { background: #ef4444; }
.status-dot.down { background: #f59e0b; }
.status-dot.persistent { background: #dc2626; }
.status-name { flex: 1; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.status-count {
  font-size: 11px; font-weight: 600; color: #98a1b3; flex: none;
  background: #f2f4f9; border-radius: 6px; padding: 2px 7px; min-width: 22px; text-align: center;
}
.status-item.active .status-count { color: var(--brand); background: #e0e6ff; }
.status-group-head {
  display: flex; align-items: center; justify-content: space-between;
  padding: 14px 14px 6px; font-size: 11px; font-weight: 700;
  color: #98a1b3; letter-spacing: .4px;
}
.group-hint { font-weight: 400; color: #b0b7c6; font-size: 10.5px; letter-spacing: 0; }
.side-note {
  display: flex; align-items: center; gap: 8px; margin-top: 16px;
  padding: 10px 12px; border-radius: 9px;
  background: #f7f8ff; border: 1px solid #e9ecff;
  font-size: 11.5px; line-height: 1.5; color: #7b83a8;
}
.side-note .el-icon { flex: none; color: var(--brand); font-size: 14px; }

.content-panel { padding: 0 20px 14px; min-height: 560px; display: flex; flex-direction: column; min-width: 0; }
.toolbar {
  display: flex; align-items: center; justify-content: space-between; gap: 12px;
  min-height: 58px; border-bottom: 1px solid var(--line); flex-wrap: wrap;
}
.toolbar-left { display: flex; align-items: center; gap: 9px; flex-wrap: wrap; }
.toolbar-title { font-size: 15px; font-weight: 700; }
.count-badge {
  font-size: 12px; font-weight: 700; color: var(--brand);
  background: #eef2ff; border-radius: 6px; padding: 2px 8px;
}
.active-filter {
  display: inline-flex; align-items: center; gap: 6px; height: 26px;
  padding: 0 9px; border-radius: 7px; border: 1px solid #dfe4f2;
  background: #f8f9fd; color: #5b6478; font-size: 12px; cursor: pointer;
}
.active-filter:hover { border-color: var(--brand); color: var(--brand); }
.active-filter i { font-style: normal; font-size: 14px; line-height: 1; color: #a5adbd; }
.toolbar-right { display: flex; align-items: center; gap: 2px; }
.panel-body { flex: 1; display: flex; flex-direction: column; min-height: 440px; padding: 18px 0 4px; }

/* ---------- 空状态 ---------- */
.empty-wrap { margin: auto; text-align: center; padding: 24px 20px 40px; max-width: 520px; }
.empty-art {
  position: relative; width: 92px; height: 92px; margin: 0 auto 22px;
  border-radius: 28px; display: flex; align-items: center; justify-content: center;
  color: #fff; background: linear-gradient(135deg, #7c8cff, #4f46e5);
  box-shadow: 0 14px 30px rgba(79, 70, 229, .25);
}
.empty-art.muted { background: linear-gradient(135deg, #cbd3e6, #9aa6c2); box-shadow: 0 12px 24px rgba(100, 116, 150, .18); }
.empty-art .orbit { position: absolute; border-radius: 50%; border: 1px solid rgba(255, 255, 255, .35); }
.empty-art .orbit.one { width: 116px; height: 116px; }
.empty-art .orbit.two { width: 140px; height: 140px; opacity: .5; }
.empty-wrap h3 { margin: 0 0 8px; font-size: 19px; font-weight: 700; }
.empty-wrap p { margin: 0 auto; font-size: 13px; line-height: 1.7; color: var(--muted); max-width: 400px; }
.proto-chips { display: flex; justify-content: center; gap: 8px; margin: 18px 0 24px; flex-wrap: wrap; }
.proto-chips span {
  font-size: 12px; color: #5b6478; background: #f3f5fb;
  border: 1px solid var(--line); border-radius: 20px; padding: 5px 12px;
}
.empty-actions { display: flex; justify-content: center; gap: 10px; flex-wrap: wrap; }
.empty-hint { margin-top: 18px; font-size: 12.5px; color: var(--sub); }

/* ---------- 服务卡片 ---------- */
.card-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(288px, 1fr)); gap: 16px; }
.card-list { display: flex; flex-direction: column; gap: 10px; }
.service-card {
  background: #fff; border: 1px solid var(--line); border-radius: 13px;
  padding: 18px; cursor: pointer; display: flex; flex-direction: column;
  min-height: 196px; box-sizing: border-box;
  transition: transform .18s, box-shadow .18s, border-color .18s;
}
.service-card:hover {
  transform: translateY(-3px); border-color: #cdd4ff;
  box-shadow: 0 14px 30px rgba(60, 80, 140, .12);
}
.card-top { display: flex; align-items: flex-start; gap: 12px; }
.svc-icon {
  width: 46px; height: 46px; flex: none; border-radius: 12px; color: #fff;
  display: flex; align-items: center; justify-content: center;
  font-size: 20px; font-weight: 700; box-shadow: 0 5px 14px rgba(60, 80, 160, .2);
}
.svc-icon.large { width: 54px; height: 54px; font-size: 24px; border-radius: 14px; }
.svc-head { flex: 1; min-width: 0; }
.svc-name {
  font-size: 15px; font-weight: 700; color: var(--ink);
  overflow: hidden; text-overflow: ellipsis; white-space: nowrap;
}
.svc-sub { margin-top: 5px; font-size: 12px; color: var(--sub); display: flex; align-items: center; gap: 7px; }
.svc-code { font-size: 11px; color: #98a1b3; background: #f3f5f9; border-radius: 4px; padding: 1px 6px; }
.more-btn { color: #98a1b3; }
.svc-desc {
  margin: 14px 0; font-size: 12.5px; color: var(--muted); line-height: 1.65;
  display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical;
  overflow: hidden; min-height: 41px;
}
.svc-tags { display: flex; align-items: center; gap: 7px; flex-wrap: wrap; }
.tag {
  font-size: 11.5px; color: #4f46e5; background: #eef2ff;
  border-radius: 20px; padding: 3px 10px; white-space: nowrap;
}
.tag.ghost { color: #6b7488; background: #f3f5f9; }
.status-pill {
  margin-left: auto; display: inline-flex; align-items: center; gap: 5px;
  font-size: 11.5px; color: #8a93a6; white-space: nowrap;
}
.status-pill i { width: 6px; height: 6px; border-radius: 50%; background: #c4cad6; }
.status-pill.ok { color: #0f9b6c; } .status-pill.ok i { background: #10b981; }
.status-pill.fail { color: #e05454; } .status-pill.fail i { background: #ef4444; }
.status-pill.persistent { color: #b91c1c; font-weight: 600; }
.status-pill.persistent i { background: #dc2626; box-shadow: 0 0 0 3px rgba(239, 68, 68, .18); }
.fail-count {
  font-size: 10.5px; color: #b45309; background: #fef3c7;
  border-radius: 20px; padding: 2px 8px; white-space: nowrap;
}
.status-pill.off { color: #a5adbd; }
.card-foot {
  display: flex; justify-content: space-between; align-items: center;
  margin-top: auto; padding-top: 14px; border-top: 1px solid #f1f3f8;
  font-size: 11.5px; color: var(--sub);
}
.card-foot span { display: inline-flex; align-items: center; gap: 4px; }
.card-list .service-card { min-height: 0; flex-direction: row; align-items: center; gap: 18px; padding: 14px 18px; }
.card-list .card-top { flex: 1; }
.card-list .svc-desc { flex: 1; margin: 0; min-height: 0; -webkit-line-clamp: 1; }
.card-list .svc-tags { flex: 0 0 auto; }
.card-list .status-pill { margin-left: 8px; }
.card-list .card-foot { flex-direction: column; align-items: flex-end; justify-content: center; gap: 4px; margin: 0; padding: 0; border: 0; }
.pager { display: flex; justify-content: center; padding-top: 16px; }

/* ---------- 抽屉 ---------- */
.svc-form { padding: 0 4px 20px; }
.form-section {
  font-size: 12.5px; font-weight: 700; color: var(--brand);
  border-left: 3px solid var(--brand); padding-left: 9px; margin: 6px 0 16px;
}
.form-section:not(:first-child) { margin-top: 24px; }
.form-row { display: grid; grid-template-columns: 1fr 1fr; gap: 14px; }
.form-hint { font-size: 11.5px; color: var(--sub); line-height: 1.6; margin-top: 5px; }
.icon-picker-row { display: flex; align-items: flex-start; gap: 14px; width: 100%; }
.icon-preview {
  width: 52px; height: 52px; flex: none; border-radius: 13px; color: #fff;
  display: flex; align-items: center; justify-content: center;
  font-size: 24px; font-weight: 700; overflow: hidden;
  box-shadow: 0 5px 14px rgba(60, 80, 160, .2);
}
.icon-preview img { width: 100%; height: 100%; object-fit: cover; }
.icon-picker-main { flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 8px; }
.icon-picker-actions { display: flex; align-items: center; gap: 6px; }
.emoji-panel { max-height: 290px; overflow-y: auto; }
.emoji-group + .emoji-group { margin-top: 11px; }
.emoji-group-title { font-size: 11.5px; color: var(--sub); margin-bottom: 6px; }
.emoji-grid { display: grid; grid-template-columns: repeat(8, 1fr); gap: 4px; }
.emoji-item {
  height: 32px; border: 1px solid var(--line); border-radius: 7px; background: #fafbfe;
  font-size: 17px; cursor: pointer; transition: all .15s;
}
.emoji-item:hover { background: #eef2ff; border-color: #c7cdff; transform: scale(1.08); }
.color-picker-row { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
.color-swatches { display: flex; gap: 5px; flex-wrap: wrap; }
.swatch {
  width: 22px; height: 22px; border-radius: 6px; border: 2px solid #fff;
  box-shadow: 0 0 0 1px var(--line); cursor: pointer; transition: transform .15s;
}
.swatch:hover { transform: scale(1.15); }
.detail-head { display: flex; align-items: center; gap: 14px; padding: 4px 0 6px; }
.detail-title { flex: 1; min-width: 0; }
.detail-title h3 { margin: 0 0 6px; font-size: 17px; display: flex; align-items: center; gap: 8px; }
.detail-title p { margin: 0; font-size: 12.5px; color: var(--sub); }
.detail-actions { display: flex; gap: 8px; margin: 14px 0 4px; }
.detail-tabs { margin-top: 6px; }
.head-tag { margin: 0 6px 4px 0; }
.err-text { color: #e05454; word-break: break-all; }
.tool-split {
  display: grid; grid-template-columns: minmax(280px, 320px) minmax(0, 1fr);
  gap: 14px; height: clamp(360px, calc(100vh - 300px), 640px); align-items: stretch;
}
.tool-list-pane { display: flex; flex-direction: column; min-height: 0; }
.tool-list-head {
  display: flex; align-items: center; justify-content: space-between;
  padding: 0 2px 9px; font-size: 12px; color: var(--ink);
}
.tool-list-head b {
  display: inline-block; min-width: 20px; padding: 0 6px; margin-left: 4px;
  border-radius: 8px; background: #eef2ff; color: var(--brand); text-align: center; font-size: 11px;
}
.tool-list-hint { color: var(--sub); font-size: 11.5px; }
.tool-list {
  flex: 1; min-height: 0; overflow-y: auto;
  border: 1px solid var(--line); border-radius: 10px; background: #fbfcfe;
}
.tool-item {
  padding: 12px 13px; border-bottom: 1px solid #f0f2f7; cursor: pointer;
  display: flex; flex-direction: column; gap: 6px; outline: none;
  border-left: 3px solid transparent; transition: background .15s, border-color .15s;
}
.tool-item:last-child { border-bottom: none; }
.tool-item:hover, .tool-item:focus-visible { background: #f4f6fb; }
.tool-item.active { background: #eef2ff; border-left-color: var(--brand); }
.tool-item-top { display: flex; align-items: flex-start; gap: 8px; }
.tool-index { flex: none; font-size: 10.5px; color: #a5adbd; font-family: monospace; line-height: 1.7; }
.tool-item b {
  flex: 1; min-width: 0; font-size: 13px; font-weight: 600; color: #26324a;
  word-break: break-all; line-height: 1.45;
}
.tool-item.active b { color: var(--brand); }
.tool-chevron { flex: none; color: var(--brand); margin-top: 3px; }
.tool-desc {
  padding-left: 22px; font-size: 11.5px; color: var(--sub); line-height: 1.6;
  display: -webkit-box; -webkit-line-clamp: 3; -webkit-box-orient: vertical;
  overflow: hidden; word-break: break-word;
}
.tool-empty { padding: 40px 12px; text-align: center; color: #a5adbd; font-size: 12px; }
.tool-schema {
  border: 1px solid var(--line); border-radius: 10px;
  display: flex; flex-direction: column; min-width: 0; min-height: 0; overflow: hidden;
}
.schema-head {
  display: flex; justify-content: space-between; align-items: flex-start; gap: 12px;
  padding: 11px 14px; border-bottom: 1px solid var(--line); background: #fff;
}
.schema-title { display: flex; flex-direction: column; gap: 4px; min-width: 0; }
.schema-title b { font-size: 13.5px; word-break: break-all; }
.schema-title span { font-size: 11.5px; color: var(--sub); line-height: 1.5; }
.schema-head .el-button { flex: none; }
.tool-schema pre, .debug-result {
  margin: 0; padding: 14px; font-size: 11.5px; line-height: 1.7; color: #475069;
  background: #fbfcfe; overflow: auto; flex: 1; min-height: 0;
  font-family: 'SFMono-Regular', Consolas, 'Liberation Mono', 'Courier New', monospace;
  white-space: pre; tab-size: 2;
}
/* ===== 调试执行结果: 通用动态可视化面板 ===== */
.result-panel { margin-top: 16px; border: 1px solid var(--line); border-radius: 12px; overflow: hidden; background: #fff; }
.result-head {
  display: flex; align-items: center; justify-content: space-between; gap: 12px;
  padding: 11px 14px; background: #fafbfe; border-bottom: 1px solid var(--line); flex-wrap: wrap;
}
.result-head-left { display: flex; align-items: center; gap: 10px; min-width: 0; }
.result-status { display: inline-flex; align-items: center; gap: 6px; font-size: 12.5px; font-weight: 600; }
.result-status i { width: 7px; height: 7px; border-radius: 50%; background: currentColor; }
.result-status.ok { color: #0f9b6c; }
.result-status.fail { color: #e05454; }
.result-meta { font-size: 11.5px; color: var(--sub); }
.result-actions { display: flex; align-items: center; gap: 8px; }
.view-switch { display: flex; background: #eef1f7; border-radius: 8px; padding: 2px; }
.view-btn {
  border: 0; background: transparent; color: #6b7488; font-size: 11.5px;
  padding: 4px 10px; border-radius: 6px; cursor: pointer; white-space: nowrap;
}
.view-btn.active { background: #fff; color: var(--brand); box-shadow: 0 1px 4px rgba(60, 80, 160, .12); font-weight: 600; }
.view-btn:disabled { opacity: .45; cursor: not-allowed; }
.result-cards { display: grid; grid-template-columns: repeat(auto-fill, minmax(150px, 1fr)); gap: 10px; padding: 14px; }
.result-card { background: #fafbfe; border: 1px solid var(--line); border-radius: 9px; padding: 10px 12px; min-width: 0; }
.result-card span { display: block; font-size: 11px; color: var(--sub); margin-bottom: 5px; word-break: break-all; }
.result-card b { display: block; font-size: 13px; color: #26324a; word-break: break-all; line-height: 1.45; max-height: 2.9em; overflow: hidden; }
.result-toolbar { display: flex; align-items: center; gap: 8px; padding: 0 14px 10px; flex-wrap: wrap; }
.result-count { font-size: 11.5px; color: var(--sub); margin-right: auto; }
.result-tree { max-height: 420px; overflow: auto; border-top: 1px solid var(--line); font-size: 12px; }
.tree-row { display: flex; align-items: flex-start; gap: 8px; padding: 5px 12px 5px 10px; border-bottom: 1px solid #f4f6fa; min-height: 28px; }
.tree-row:hover { background: #fafbfe; }
.tree-toggle { width: 16px; flex: none; border: 0; background: transparent; color: var(--sub); cursor: pointer; font-size: 12px; padding: 0; line-height: 1.6; }
.tree-toggle.placeholder { cursor: default; }
.tree-key { flex: none; max-width: 190px; color: #26324a; font-weight: 600; word-break: break-all; }
.tree-value { flex: 1; min-width: 0; color: #475069; word-break: break-all; line-height: 1.55; }
.tree-value a { color: var(--brand); text-decoration: none; }
.tree-thumb { max-width: 88px; max-height: 48px; border-radius: 6px; border: 1px solid var(--line); }
.tree-value.v-number { color: #2563eb; }
.tree-value.v-boolean { color: #8b5cf6; }
.tree-value.v-null, .tree-value.v-undefined { color: #a5adbd; font-style: italic; }
.tree-value.v-string { color: #0f7a5f; }
.tree-type { flex: none; font-size: 10.5px; color: #9aa3b5; background: #f1f3f8; border-radius: 5px; padding: 1px 6px; font-family: monospace; }
.result-raw {
  margin: 0; padding: 14px; max-height: 460px; overflow: auto; background: #fbfcfe;
  font-size: 11.5px; line-height: 1.7; white-space: pre; tab-size: 2;
  font-family: 'SFMono-Regular', Consolas, 'Liberation Mono', 'Courier New', monospace;
}
.result-table-wrap { overflow: auto; max-height: 460px; padding: 0 14px 14px; }
.result-table { width: 100%; border-collapse: collapse; font-size: 11.5px; }
.result-table th, .result-table td {
  border: 1px solid var(--line); padding: 7px 9px; text-align: left;
  white-space: nowrap; max-width: 260px; overflow: hidden; text-overflow: ellipsis;
}
.result-table th { background: #fafbfe; color: #475069; position: sticky; top: 0; }
.result-error { padding: 14px; color: #e05454; font-size: 12.5px; line-height: 1.7; word-break: break-all; background: #fff7f7; }
.result-empty { padding: 26px; text-align: center; color: var(--sub); font-size: 12px; }
.debug-pane { max-width: 760px; }
.arg-hint {
  display: flex; align-items: center; justify-content: space-between; gap: 10px;
  margin-top: 6px; font-size: 11.5px; color: var(--sub); line-height: 1.6;
}
.arg-hint .el-button { flex: none; }
.arg-actions { display: flex; flex: none; gap: 2px; }

@media (max-width: 1180px) {
  .stat-row { grid-template-columns: repeat(2, 1fr); }
  .workspace { grid-template-columns: 1fr; }
  .side-panel { min-height: 0; }
  .cat-list { flex-direction: row; flex-wrap: wrap; }
  .cat-list li { height: 34px; }
  .cat-list li.active::before { display: none; }
  .status-list { flex-direction: row; flex-wrap: wrap; padding: 0; }
  .status-item { border: 1px solid var(--line); background: #fafbfe; height: 32px; }
  .status-item.active::before { display: none; }
  .status-group-head { padding: 12px 6px 6px; }
  .side-note { margin-top: 14px; }
  .content-panel { min-height: 480px; }
}
@media (max-width: 760px) {
  .mcp-page { padding: 16px 14px 24px; }
  .page-head { align-items: flex-start; }
  .head-actions { width: 100%; }
  .search-input { width: auto; flex: 1; }
  .form-row { grid-template-columns: 1fr; gap: 0; }
  .tool-split { grid-template-columns: 1fr; }
}
</style>

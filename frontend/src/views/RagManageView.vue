<template>
  <!-- 全页拖拽: 拖文件进页面任意位置显示蒙层, 松开即上传(zip 自动展开); 拖拽表格行移动库不触发(types 无 Files) -->
  <div
    class="rag-manage-page"
    @dragenter="onDocDragEnter"
    @dragover="onDocDragOver"
    @dragleave="onDocDragLeave"
    @drop="onDocDrop"
  >
    <div class="rag-layout">
    <!-- 左侧库面板: 单层平铺的知识库集合(语雀/钉钉文档中心模式) -->
    <aside class="collection-aside">
      <div class="aside-head">
        <span class="aside-title">知识库</span>
        <el-button link type="primary" :icon="Plus" @click="openCreateCollection">新建</el-button>
      </div>
      <div
        class="collection-item"
        :class="{ active: currentCollectionId === null }"
        @click="selectCollection(null)"
      >
        <span class="collection-name">全部文档</span>
        <span class="collection-badge">{{ collectionStats.allDocumentCount }}</span>
      </div>
      <div
        class="collection-item"
        :class="{ active: currentCollectionId === 0, 'drop-active': dropTargetId === 0 && dragState.count > 0 }"
        @click="selectCollection(0)"
        @dragover.prevent="onDragOver(0)"
        @drop.prevent="onDrop(0, $event)"
      >
        <span class="collection-ops" @click.stop>
          <el-icon
            class="op-icon"
            title="导出该库全部文档(zip)"
            @click="openExportDialog({ id: 0 })"
          ><Download /></el-icon>
        </span>
        <span class="collection-name">默认知识库</span>
        <span class="collection-badge">{{ collectionStats.defaultDocumentCount }}</span>
      </div>
      <div
        v-for="c in collections"
        :key="c.id"
        class="collection-item"
        :class="{ active: currentCollectionId === c.id, 'drop-active': dropTargetId === c.id && dragState.count > 0 }"
        @click="selectCollection(c.id)"
        @dragover.prevent="onDragOver(c.id)"
        @drop.prevent="onDrop(c.id, $event)"
      >
        <span class="collection-name" :title="c.description || c.name">{{ c.name }}</span>
        <span class="collection-ops" @click.stop>
          <el-icon class="op-icon" title="导出该库全部文档(zip)" @click="openExportDialog(c)"><Download /></el-icon>
          <el-icon class="op-icon" :title="'编辑'" @click="openEditCollection(c)"><Edit /></el-icon>
          <el-icon class="op-icon danger" :title="'删除'" @click="handleDeleteCollection(c)"><Delete /></el-icon>
        </span>
        <span class="collection-badge">{{ c.documentCount ?? 0 }}</span>
      </div>
      <el-empty
        v-if="!collections.length"
        description="还没有自建知识库"
        :image-size="60"
      />
      <div class="aside-tip">拖拽表格文档到库可直接移动；库仅做逻辑分组与检索范围限定，删除库时文档自动回落「默认知识库」，不影响向量。</div>
    </aside>

    <div class="page-card">
      <!-- 顶部工具条: 上传 / 搜索 / 统计 / 刷新 -->
      <div class="toolbar">
        <div class="toolbar-left">
          <!-- 上传入口 → 弹窗: 先收集文件列表(预检)再统一上传 -->
          <el-button
            type="primary"
            :icon="UploadFilled"
            title="支持 PDF/DOCX/XLSX/XLS/MD/TXT(单个 ≤ 20MB), .zip 自动展开(≤ 50MB); 也可直接把文件拖进页面"
            @click="openUploadDialog"
          >
            上传文档
          </el-button>
          <el-input
            v-model="keyword"
            class="search-input"
            placeholder="搜索文件名"
            clearable
            :prefix-icon="Search"
            @clear="onFilterChange"
            @keyup.enter="onFilterChange"
          />
          <el-select
            v-model="filters.status"
            class="filter-select"
            placeholder="状态"
            clearable
            @change="onFilterChange"
          >
            <el-option label="待解析" :value="0" />
            <el-option label="已解析" :value="1" />
            <el-option label="解析中" :value="2" />
            <el-option label="失败" :value="3" />
          </el-select>
          <el-select
            v-model="filters.fileType"
            class="filter-select"
            placeholder="格式"
            clearable
            @change="onFilterChange"
          >
            <el-option v-for="t in FILE_TYPES" :key="t" :label="t.toUpperCase()" :value="t" />
          </el-select>
          <el-date-picker
            v-model="filters.dateRange"
            type="daterange"
            value-format="YYYY-MM-DD"
            start-placeholder="上传起"
            end-placeholder="上传止"
            class="filter-date"
            @change="onFilterChange"
          />
        </div>
        <div class="toolbar-right">
          <span class="stat-chip" :title="'满足当前筛选条件的文档总数'">文档 {{ total }}</span>
          <span class="stat-chip">片段 {{ segments }}</span>
          <!-- 列显示设置: 次要列默认收起, 勾选结果记在 localStorage -->
          <el-dropdown trigger="click" :hide-on-click="false">
            <el-button circle :icon="Setting" title="列显示设置" />
            <template #dropdown>
              <el-dropdown-menu class="col-menu">
                <div class="col-menu-title">显示列</div>
                <el-dropdown-item v-for="c in OPTIONAL_COLS" :key="c.key" class="col-menu-item">
                  <el-checkbox v-model="visibleCols[c.key]" @change="saveVisibleCols">
                    {{ c.label }}
                  </el-checkbox>
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
          <el-button circle :icon="Refresh" :disabled="loadingDocs" @click="loadDocuments" />
        </div>
      </div>

      <!-- 上传能力提示: 支持格式 / 大小限制 / 增强能力与明确边界, 与上传校验保持一致 -->
      <div class="upload-hint">
        <span class="hint-label">支持格式</span>
        <span class="fmt-chip fmt-pdf">PDF</span>
        <span class="fmt-chip fmt-docx">DOCX</span>
        <span class="fmt-chip fmt-xlsx">XLSX / XLS</span>
        <span class="fmt-chip fmt-pptx">PPTX</span>
        <span class="fmt-chip fmt-md">MD</span>
        <span class="fmt-chip fmt-txt">TXT</span>
        <span class="hint-divider">·</span>
        <span>单个文件 ≤ 20MB</span>
        <span class="hint-divider">·</span>
        <span class="hint-note">PDF/PPT 可提取表格与内嵌图片；扫描件、.ppt/.doc 老格式暂不支持</span>
      </div>

      <!-- 批量操作栏: 勾选文档后出现 -->
      <div v-if="selection.length" class="batch-bar">
        <span class="batch-count">已选 {{ selection.length }} 项</span>
        <div class="batch-ops">
          <el-button size="small" type="primary" @click="openParseDialog(selectionDocs)">
            解析所选
          </el-button>
          <el-dropdown trigger="click" @command="(cid) => moveSelected(cid)">
            <el-button size="small" type="warning" plain>
              移动到库<el-icon class="el-icon--right"><ArrowDown /></el-icon>
            </el-button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item :command="0">默认知识库</el-dropdown-item>
                <el-dropdown-item
                  v-for="c in collections"
                  :key="c.id"
                  :command="c.id"
                  divided
                >
                  {{ c.name }}
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
          <el-button size="small" type="danger" plain @click="handleBatchDelete">
            删除所选
          </el-button>
        </div>
      </div>

      <!-- 全宽文档表格 -->
      <el-table
        :data="files"
        v-loading="loadingDocs"
        class="doc-table"
        @selection-change="onSelectionChange"
      >
        <!-- 左侧固定列: 勾选/展开/编号/文档 是识别一行的必需信息, 横向滚动时常驻 -->
        <el-table-column type="selection" width="46" fixed="left" />
        <!-- 展开行: 分组概览卡(速览) + 「完整详情」抽屉入口, 取代原来的平铺六格 -->
        <el-table-column type="expand" width="36" fixed="left">
          <template #default="{ row }">
            <div class="doc-detail-card">
              <div class="dd-head">
                <span class="dd-title">文档概览</span>
                <el-tag size="small" :type="statusTagType(row)" effect="light" round>
                  {{ statusText(row) }}
                </el-tag>
                <span class="dd-sub">
                  编号 #{{ row.id }} · {{ row.sizeText }} · v{{ row.versionNo || 1 }} · {{ row.segmentCount ?? 0 }} 段
                </span>
                <el-button class="dd-more" link type="primary" size="small" @click="openDocDetail(row)">
                  完整详情 →
                </el-button>
              </div>
              <div class="dd-grid">
                <div class="dd-group">
                  <div class="dd-group-title">存储与指纹</div>
                  <div class="dd-item"><span>存储方式</span><b>{{ row.storageType || '-' }}</b></div>
                  <div class="dd-item">
                    <span>SHA-256</span>
                    <code class="dd-copy" :title="row.fileHash" @click="copyText(row.fileHash, '已复制 SHA-256')">
                      {{ row.hashShort }}<el-icon><CopyDocument /></el-icon>
                    </code>
                  </div>
                  <div class="dd-item"><span>存储路径</span><b :title="row.filePath">{{ row.filePath || '-' }}</b></div>
                </div>
                <div class="dd-group">
                  <div class="dd-group-title">切分配置</div>
                  <div class="dd-item"><span>切分方式</span><b :title="row.splitterTitle">{{ row.splitterText || '-' }}</b></div>
                  <div class="dd-item">
                    <span>参数</span><b>{{ row.segmentSize ?? '-' }} 字 / 重叠 {{ row.overlapSize ?? '-' }} 字</b>
                  </div>
                  <div v-if="row.splitterPattern" class="dd-item"><span>正则</span><code>{{ row.splitterPattern }}</code></div>
                </div>
                <div class="dd-group">
                  <div class="dd-group-title">运行记录</div>
                  <div class="dd-item"><span>解析触发</span><b>{{ row.retryCount ?? 0 }} 次</b></div>
                  <div class="dd-item"><span>解析耗时</span><b>{{ row.durationText || '-' }}</b></div>
                  <div class="dd-item"><span>最近更新</span><b>{{ row.updateTimeText || '-' }}</b></div>
                </div>
              </div>
              <el-alert
                v-if="row.errorMsg"
                class="dd-error"
                type="error"
                :closable="false"
                show-icon
                :title="row.errorMsg"
              />
              <div class="dd-actions">
                <el-button link size="small" :disabled="row.status !== 1" @click="openSegments(row)">查看片段</el-button>
                <el-button link size="small" @click="openVersions(row)">版本历史</el-button>
                <el-button v-if="row.filePath" link size="small" @click="openPreview(row)">预览原文</el-button>
                <el-button v-if="row.filePath" link size="small" @click="handleDownload(row)">下载原文</el-button>
              </div>
            </div>
          </template>
        </el-table-column>
        <!-- 编号列: 生产管理页惯例放第一列(rag_document 主键, 引用溯源/向量片段/日志排错都以它为键) -->
        <el-table-column label="编号" width="80" align="center" prop="id" sortable fixed="left">
          <template #default="{ row }">
            <span class="doc-id" :title="'文档编号(rag_document 主键 docId, 引用溯源/日志排错用)'">{{ row.id }}</span>
          </template>
        </el-table-column>
        <el-table-column label="文档" min-width="280" fixed="left">
          <template #default="{ row }">
            <!-- 拖拽把手: 拖到左侧库直接移动; 该行已勾选时 = 移动全部勾选文档(Notion/语雀惯例) -->
            <div
              class="doc-cell"
              :class="{ dragging: dragState.docId === row.id }"
              draggable="true"
              title="拖拽到左侧知识库可移动文档; 若该行已勾选, 将移动全部勾选文档"
              @dragstart="onRowDragStart(row, $event)"
              @dragend="onRowDragEnd"
            >
              <el-icon class="doc-icon" :class="'type-' + (row.fileType || 'txt')">
                <Document />
              </el-icon>
              <div class="doc-text">
                <div class="doc-name">{{ row.fileName }}</div>
                <div v-if="row.splitterPattern" class="doc-sub">正则 {{ row.splitterPattern }}</div>
              </div>
            </div>
          </template>
        </el-table-column>
        <!-- 所属库列: 「全部文档」视图下展示归属(库视图内不重复展示) -->
        <el-table-column v-if="currentCollectionId === null" label="所属库" width="130">
          <template #default="{ row }">
            <el-tag size="small" effect="plain" :type="row.collectionId ? 'primary' : 'info'">
              {{ row.collectionName || '默认知识库' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="120" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.status === 0" type="warning" effect="light" round>待解析</el-tag>
            <el-tooltip v-else-if="row.status === 2" content="后台解析中, 进度自动刷新" placement="top">
              <el-tag type="primary" effect="light" round>解析中 {{ row.progress ?? 0 }}%</el-tag>
            </el-tooltip>
            <el-tooltip v-else-if="row.status === 3" :content="row.errorMsg || '解析失败'" placement="top">
              <el-tag type="danger" effect="light" round>解析失败</el-tag>
            </el-tooltip>
            <el-tag v-else type="success" effect="light" round>已解析</el-tag>
          </template>
        </el-table-column>
        <!-- 以下为「列显示设置」可配置列: 次要字段默认收起, 需要时在工具条齿轮里勾选(本地记忆) -->
        <el-table-column v-if="visibleCols.segmentCount" label="片段数" width="90" align="center" prop="segmentCount" sortable>
          <template #default="{ row }">
            <!-- 已解析: 片段数可点击打开片段抽屉; 其余显示 '-' -->
            <span
              v-if="row.status === 1"
              class="seg-link"
              title="点击查看片段明细(切分结果)"
              @click="openSegments(row)"
            >{{ row.segmentCount }}</span>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column v-if="visibleCols.fileSize" label="大小" width="100" align="center" prop="fileSize" sortable>
          <template #default="{ row }">{{ row.sizeText }}</template>
        </el-table-column>
        <el-table-column v-if="visibleCols.versionNo" label="版本" width="72" align="center" prop="versionNo">
          <template #default="{ row }">
            <el-tag size="small" effect="plain" round>v{{ row.versionNo || 1 }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column v-if="visibleCols.splitter" label="切分方式" width="150" align="center">
          <template #default="{ row }">
            <span v-if="row.splitterText" class="split-text" :title="row.splitterTitle">
              {{ row.splitterText }}
            </span>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column v-if="visibleCols.uploadBy" label="上传人" width="110" align="center" prop="uploadBy">
          <template #default="{ row }">{{ row.uploadBy || '-' }}</template>
        </el-table-column>
        <!-- prop 用原始 createTime(字典序即时间序); 展示走格式化的 timeText -->
        <el-table-column v-if="visibleCols.createTime" label="上传时间" width="160" align="center" prop="createTime" sortable>
          <template #default="{ row }">{{ row.timeText }}</template>
        </el-table-column>
        <el-table-column v-if="visibleCols.parseTime" label="解析时间" width="160" align="center" prop="parseTime" sortable>
          <template #default="{ row }">{{ row.parseTimeText || '-' }}</template>
        </el-table-column>
        <el-table-column v-if="visibleCols.parseDurationMs" label="解析耗时" width="105" align="center" prop="parseDurationMs" sortable>
          <template #default="{ row }">{{ row.durationText }}</template>
        </el-table-column>
        <el-table-column v-if="visibleCols.recentOp" label="最近操作" width="170" align="center">
          <template #default="{ row }">
            <div>{{ row.updateBy || '-' }}</div>
            <div v-if="row.updateTimeText" class="cell-sub">{{ row.updateTimeText }}</div>
          </template>
        </el-table-column>
        <!-- 操作列: 单个「更多」按钮, 鼠标移上去即展开下拉菜单(生产管理页惯例, 列宽 290→72) -->
        <el-table-column label="操作" width="72" fixed="right" align="center">
          <template #default="{ row }">
            <el-dropdown
              trigger="hover"
              placement="bottom-end"
              @command="(cmd) => onRowCommand(cmd, row)"
            >
              <el-button class="row-more" link :icon="MoreFilled" title="鼠标移入展开更多操作" />
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="detail">文档详情</el-dropdown-item>
                  <el-dropdown-item v-if="row.filePath" command="preview">预览</el-dropdown-item>
                  <el-dropdown-item command="versions">版本历史</el-dropdown-item>
                  <el-dropdown-item command="parse" :disabled="row.status === 2">
                    {{ row.status === 3 ? '重试解析' : row.status === 0 ? '解析' : '重新解析' }}
                  </el-dropdown-item>
                  <el-dropdown-item v-if="row.filePath" command="download" divided>下载原文</el-dropdown-item>
                  <el-dropdown-item command="delete" :disabled="row.status === 2" divided>删除</el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty
            description="暂无文档 — 上传后勾选并点「解析」入库, 再到「知识问答」提问"
            :image-size="90"
          />
        </template>
      </el-table>

      <!-- 服务端分页: 筛选/翻页都走后端, 前端不再全量捞列表 -->
      <div class="table-footer">
        <el-pagination
          v-model:current-page="page"
          v-model:page-size="size"
          :page-sizes="[10, 20, 50]"
          :total="total"
          background
          layout="total, sizes, prev, pager, next, jumper"
          @current-change="loadDocuments"
          @size-change="onSizeChange"
        />
      </div>
    </div>
    </div>

    <!-- 解析弹窗: 切分参数在此选择(替代原来常驻左栏的表单) -->
    <el-dialog v-model="parseDialog.visible" title="解析入库" width="540px" :close-on-click-modal="false">
      <div class="parse-targets">
        <template v-if="parseDialog.targets.length === 1">
          将解析 <b>{{ parseDialog.targets[0].fileName }}</b>
          <el-tag v-if="parseDialog.targets[0].status === 1" type="warning" size="small" effect="light">
            重新解析, 现有 {{ parseDialog.targets[0].segmentCount || 0 }} 个片段将被清除
          </el-tag>
        </template>
        <template v-else>
          将解析 <b>{{ parseDialog.targets.length }} 个文档</b>
          <el-tag v-if="reParseCountInDialog" type="warning" size="small" effect="light">
            含 {{ reParseCountInDialog }} 个已解析(旧片段将被清除重建)
          </el-tag>
        </template>
      </div>

      <div v-if="splitters.length" class="split-box">
        <div class="split-row">
          <span class="split-label">切分方式</span>
          <el-select v-model="splitForm.type" class="split-select" @change="onSplitterChange">
            <el-option v-for="s in splitters" :key="s.code" :label="s.label" :value="s.code" />
          </el-select>
        </div>
        <div class="split-desc">{{ currentSplitter && currentSplitter.description }}</div>

        <div class="split-row split-row-adv">
          <el-switch v-model="advanced" />
          <span class="split-adv-label">自定义参数</span>
          <span class="split-adv-tip">默认 {{ currentSplitter?.defaultSegmentSize ?? '-' }}/{{ currentSplitter?.defaultOverlap ?? '-' }}</span>
        </div>
        <template v-if="advanced">
          <div class="split-row">
            <span class="split-label">块大小</span>
            <el-input-number
              v-model="splitForm.segmentSize"
              size="small"
              class="split-num"
              :min="minSize"
              :max="maxSize"
            />
            <span class="split-label">重叠</span>
            <el-input-number
              v-model="splitForm.overlap"
              size="small"
              class="split-num"
              :min="0"
              :max="maxSize"
            />
          </div>
          <el-input
            v-if="currentSplitter && currentSplitter.patternSupported"
            v-model="splitForm.pattern"
            class="split-pattern"
            size="small"
            :placeholder="currentSplitter.defaultPattern"
          />
          <div v-if="currentSplitter && currentSplitter.patternHint" class="split-desc">
            {{ currentSplitter.patternHint }}
          </div>
        </template>
      </div>

      <template #footer>
        <el-button @click="parseDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="triggering" @click="confirmParse">
          开始解析
        </el-button>
      </template>
    </el-dialog>

    <!-- 文档预览弹窗: PDF 原生查看器 / Markdown 渲染 / 纯文本, 按后端返回的 mode 切换 -->
    <el-dialog
      v-model="previewDlg.visible"
      :title="`预览 · ${previewDlg.doc?.fileName || ''}`"
      width="82%"
      top="4vh"
      destroy-on-close
      @closed="cleanupPreview"
    >
      <div v-if="!previewDlg.loading" class="preview-meta">
        <el-tag size="small" effect="plain">{{ (previewDlg.fileType || '').toUpperCase() }}</el-tag>
        <span v-if="previewDlg.mode === 'native'">
          {{
            {
              pdf: 'PDF 原文预览', docx: 'Word 原文预览', pptx: 'PPT 原文预览',
              xls: 'Excel 原文预览', xlsx: 'Excel 原文预览'
            }[previewDlg.fileType] || '原文预览'
          }}
        </span>
        <span v-else-if="previewDlg.mode === 'markdown'">Markdown 原文预览</span>
        <span v-else>纯文本原文</span>
        <span v-if="previewDlg.imageCount" class="preview-img-hint">
          · 含 {{ previewDlg.imageCount }} 张内嵌图片，可在「图片资源」页查看
        </span>
        <span v-if="previewDlg.truncated" class="preview-truncated">内容过长已截断</span>
      </div>
      <div v-loading="previewDlg.loading" class="preview-body">
        <iframe v-if="previewDlg.pdfUrl" :src="previewDlg.pdfUrl" class="preview-pdf" title="PDF 原文预览"></iframe>
        <div v-else-if="previewDlg.docxReady" ref="previewDocxRef" class="preview-docx"></div>
        <div v-else-if="previewDlg.pptxReady" ref="previewPptxRef" class="preview-pptx"></div>
        <div v-else-if="previewDlg.sheets.length" class="preview-xlsx">
          <el-tabs v-model="previewDlg.activeSheet" class="xlsx-tabs">
            <el-tab-pane
              v-for="sheet in previewDlg.sheets"
              :key="sheet.name"
              :name="sheet.name"
            >
              <template #label>
                {{ sheet.name }}
                <span v-if="sheet.truncated" class="xlsx-truncated" title="行数过多仅渲染前 2000 行">截断</span>
              </template>
              <div class="xlsx-sheet" v-html="sheet.html"></div>
            </el-tab-pane>
          </el-tabs>
        </div>
        <div v-else-if="previewDlg.html" class="preview-md" v-html="previewDlg.html"></div>
        <pre v-else-if="previewDlg.text" class="preview-text">{{ previewDlg.text }}</pre>
        <el-empty v-else-if="!previewDlg.loading" description="暂无可预览内容" />
      </div>
      <template #footer>
        <el-button @click="previewDlg.visible = false">关闭</el-button>
        <el-button v-if="previewDlg.doc?.filePath" type="primary" @click="handleDownload(previewDlg.doc)">
          下载原文
        </el-button>
      </template>
    </el-dialog>

    <!-- 版本历史抽屉: 同名覆盖更新归档的旧版本(可下载原文副本) -->
    <el-drawer
      v-model="versionDrawer.visible"
      :title="`版本历史 · ${versionDrawer.doc?.fileName || ''}`"
      size="620px"
    >
      <div class="version-current">
        当前 <b>v{{ versionDrawer.doc?.versionNo || 1 }}</b> · 向量库始终以当前版本为准；
        同名文档上传新内容会自动归档旧版本，并重新解析替换向量
      </div>
      <el-table
        v-loading="versionDrawer.loading"
        :data="versionDrawer.list"
        empty-text="暂无历史版本（同名文档上传新内容后自动归档）"
      >
        <el-table-column label="版本" width="72" align="center">
          <template #default="{ row }">
            <el-tag size="small" effect="plain" round>v{{ row.versionNo }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="版本信息" min-width="300">
          <template #default="{ row }">
            <div>上传：{{ row.uploadBy || '-' }} · {{ formatTimeText(row.createTime) || '-' }}</div>
            <div class="cell-sub">
              归档：{{ row.archivedBy || '-' }} · {{ formatTimeText(row.archivedTime) || '-' }}
              · {{ formatSize(row.fileSize) }} · {{ row.segmentCount ?? 0 }} 片段
            </div>
            <div class="cell-sub" :title="row.fileHash">
              摘要 {{ row.fileHash ? `${row.fileHash.slice(0, 12)}…` : '-' }}
            </div>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="80" align="center">
          <template #default="{ row }">
            <el-button link type="primary" @click="downloadVersion(row)">下载</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-drawer>

    <!-- 知识库编辑弹窗: 新建/重命名 + 库级默认切分配置(解析弹窗预填, 可空 = 跟随全局默认) -->
    <el-dialog
      v-model="collectionDialog.visible"
      :title="collectionDialog.mode === 'create' ? '新建知识库' : '编辑知识库'"
      width="480px"
      :close-on-click-modal="false"
    >
      <el-form label-width="96px">
        <el-form-item label="库名" required>
          <el-input v-model="collectionForm.name" maxlength="64" placeholder="如: 产品手册库" />
        </el-form-item>
        <el-form-item label="描述">
          <el-input
            v-model="collectionForm.description"
            maxlength="255"
            placeholder="该库存放什么内容(可选)"
          />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="collectionForm.sortOrder" :min="0" :max="999" />
          <span class="form-tip">数字小的显示在前面</span>
        </el-form-item>
        <el-divider content-position="left">默认解析配置(可空, 解析弹窗预填)</el-divider>
        <el-form-item label="切分方式">
          <el-select
            v-model="collectionForm.splitterType"
            clearable
            placeholder="跟随全局默认"
            style="width: 100%"
          >
            <el-option v-for="s in splitters" :key="s.code" :label="s.label" :value="s.code" />
          </el-select>
        </el-form-item>
        <template v-if="collectionForm.splitterType">
          <el-form-item label="块大小">
            <el-input-number v-model="collectionForm.segmentSize" :min="50" :max="4000" />
            <span class="form-tip">字符</span>
          </el-form-item>
          <el-form-item label="重叠">
            <el-input-number v-model="collectionForm.overlapSize" :min="0" :max="2000" />
            <span class="form-tip">字符</span>
          </el-form-item>
          <el-form-item v-if="collectionForm.splitterType === 'regex'" label="正则">
            <el-input v-model="collectionForm.splitterPattern" placeholder="章节标题正则" />
          </el-form-item>
        </template>
      </el-form>
      <template #footer>
        <el-button @click="collectionDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="savingCollection" @click="confirmCollectionDialog">
          保存
        </el-button>
      </template>
    </el-dialog>

    <!-- 知识库导出弹窗: 预览统计 + 可选内容 + 流式打包下载(大库打包期间浏览器保持加载, 不落临时盘) -->
    <el-dialog
      v-model="exportDialog.visible"
      title="导出知识库"
      width="500px"
      :close-on-click-modal="false"
    >
      <div v-loading="exportDialog.loading" class="export-body">
        <template v-if="exportDialog.preview">
          <div class="export-lib">{{ exportDialog.preview.libName }}</div>
          <div class="export-stats">
            <div class="export-stat">
              <span class="num">{{ exportDialog.preview.documentCount }}</span>
              <span class="lbl">文档</span>
            </div>
            <div class="export-stat">
              <span class="num">{{ exportDialog.preview.versionCount }}</span>
              <span class="lbl">历史版本</span>
            </div>
            <div class="export-stat">
              <span class="num">{{ formatSize(exportDialog.preview.totalBytes) }}</span>
              <span class="lbl">原文合计</span>
            </div>
          </div>
          <el-checkbox v-model="exportOptions.includeVersions">
            包含历史版本原文({{ exportDialog.preview.versionCount }} 个)
          </el-checkbox>
          <div class="export-tip">
            ZIP 内容: 库内全部文档原文(files/) + manifest.json(库与文档元数据清单)<template v-if="exportOptions.includeVersions"> + 历史版本原文(versions/)</template>。
            导出不含向量数据; 个别文件读取失败会记入包内 errors.txt, 不影响其余文件。
          </div>
        </template>
      </div>
      <template #footer>
        <el-button @click="exportDialog.visible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="exportDialog.downloading"
          :disabled="!exportDialog.preview"
          @click="confirmExport"
        >
          {{ exportDialog.downloading ? '打包中…' : '导出并下载' }}
        </el-button>
      </template>
    </el-dialog>

    <!-- 上传弹窗: 先收集(拖/选入列表 + 预检标红) → 开始上传(圆环进度 + 行级状态) → 完成态 -->
    <el-dialog
      v-model="uploadDialog.visible"
      title="上传文档"
      width="580px"
      :close-on-click-modal="false"
    >
      <div class="upload-panel">
        <!-- 目标库在弹窗内确认: 默认取当前所在库, 可切换到其它库(不必先去左侧点选) -->
        <div class="upload-target">
          <span class="target-label">目标知识库</span>
          <el-select
            v-model="uploadDialog.targetCollectionId"
            :disabled="uploadDialog.phase !== 'collect'"
            style="width: 220px"
            placeholder="选择知识库"
          >
            <el-option :value="0" label="默认知识库" />
            <el-option v-for="c in collections" :key="c.id" :label="c.name" :value="c.id" />
          </el-select>
          <span class="target-tip">文档将归属该库, 上传后可在左侧拖拽移动</span>
        </div>
        <!-- 圆环进度: 上传中/完成态显示 -->
        <div v-if="uploadDialog.phase !== 'collect'" class="upload-progress">
          <el-progress
            type="circle"
            :percentage="uploadPercent"
            :width="84"
            :stroke-width="8"
            :status="circleStatus"
          >
            <span class="circle-num">{{ doneCount }}/{{ validCount }}</span>
          </el-progress>
          <div class="progress-stats">
            <span class="stat-ok">成功 <b>{{ successCount }}</b></span>
            <span class="stat-fail">失败 <b>{{ failCount }}</b></span>
            <span class="stat-over">覆盖更新 <b>{{ overwriteCount }}</b></span>
          </div>
        </div>
        <!-- 收集区: 拖拽/点选文件(每文件触发一次 addUploadFile, 只入列不上传) -->
        <el-upload
          v-if="uploadDialog.phase === 'collect'"
          drag
          action="#"
          :http-request="addUploadFile"
          :show-file-list="false"
          multiple
        >
          <el-icon class="dz-icon"><UploadFilled /></el-icon>
          <div class="dz-title">将文件拖到此处, 或点击选择</div>
          <div class="dz-sub">
            支持 PDF / DOCX / XLSX / XLS / MD / TXT(单个 ≤ 20MB), .zip 自动展开入库(≤ 50MB); 可混合添加
          </div>
        </el-upload>
        <!-- 文件列表 -->
        <div v-if="uploadDialog.items.length" class="upload-list">
          <div
            v-for="(row, idx) in uploadDialog.items"
            :key="row.id"
            class="upload-row"
            :class="{ invalid: !row.valid || row.status === 'fail' }"
          >
            <el-icon class="row-type"><Document /></el-icon>
            <div class="row-info">
              <div class="row-name" :title="row.file.name">{{ row.file.name }}</div>
              <div v-if="row.reason || row.msg" class="row-msg">{{ row.reason || row.msg }}</div>
            </div>
            <span class="row-size">{{ formatSize(row.file.size) }}</span>
            <el-tag size="small" :type="rowTagType(row)" effect="light" round>
              {{ rowTagText(row) }}
            </el-tag>
            <el-icon
              v-if="uploadDialog.phase === 'collect'"
              class="row-remove"
              title="移除"
              @click="removeUploadRow(idx)"
            ><Delete /></el-icon>
            <el-icon v-else-if="row.status === 'uploading'" class="row-loading is-loading"><Loading /></el-icon>
          </div>
        </div>
        <el-empty
          v-else-if="uploadDialog.phase === 'collect'"
          description="还没有添加文件"
          :image-size="56"
        />
        <div v-if="uploadDialog.phase === 'collect' && invalidCount" class="upload-warn">
          {{ invalidCount }} 个文件无效(格式/大小), 上传时将跳过
        </div>
      </div>
      <template #footer>
        <template v-if="uploadDialog.phase === 'collect'">
          <el-button @click="closeUploadDialog">取消</el-button>
          <el-button type="primary" :disabled="!validCount" @click="startUpload">
            开始上传{{ validCount ? `(${validCount})` : '' }}
          </el-button>
        </template>
        <template v-else>
          <el-button @click="closeUploadDialog">
            {{ uploadDialog.phase === 'uploading' ? '后台运行' : '完成' }}
          </el-button>
        </template>
      </template>
    </el-dialog>

    <!-- 文档详情抽屉: 全量元数据(展开行是速览, 这里是完整档案) -->
    <el-drawer v-model="detailDrawer.visible" title="文档详情" size="480px" append-to-body>
      <template v-if="detailDrawer.doc">
        <div class="detail-hero">
          <el-icon class="detail-hero-icon"><Document /></el-icon>
          <div class="detail-hero-main">
            <div class="detail-hero-name" :title="detailDrawer.doc.fileName">
              {{ detailDrawer.doc.fileName }}
            </div>
            <div class="detail-hero-sub">
              编号 #{{ detailDrawer.doc.id }} · {{ detailDrawer.doc.sizeText }} · v{{ detailDrawer.doc.versionNo || 1 }}
            </div>
          </div>
          <el-tag size="small" :type="statusTagType(detailDrawer.doc)" effect="light" round>
            {{ statusText(detailDrawer.doc) }}
          </el-tag>
        </div>

        <el-descriptions title="基本信息" :column="2" border size="small" class="detail-desc">
          <el-descriptions-item label="文件类型">
            {{ (detailDrawer.doc.fileType || '-').toUpperCase() }}
          </el-descriptions-item>
          <el-descriptions-item label="所属库">
            {{ detailDrawer.doc.collectionName || '默认知识库' }}
          </el-descriptions-item>
          <el-descriptions-item label="上传人">{{ detailDrawer.doc.uploadBy || '-' }}</el-descriptions-item>
          <el-descriptions-item label="上传时间">{{ detailDrawer.doc.timeText || '-' }}</el-descriptions-item>
          <el-descriptions-item label="最近操作">{{ detailDrawer.doc.updateBy || '-' }}</el-descriptions-item>
          <el-descriptions-item label="最近更新">{{ detailDrawer.doc.updateTimeText || '-' }}</el-descriptions-item>
        </el-descriptions>

        <el-descriptions title="存储与指纹" :column="1" border size="small" class="detail-desc">
          <el-descriptions-item label="存储方式">{{ detailDrawer.doc.storageType || '-' }}</el-descriptions-item>
          <el-descriptions-item label="SHA-256">
            <code
              class="detail-hash"
              :title="detailDrawer.doc.fileHash"
              @click="copyText(detailDrawer.doc.fileHash, '已复制 SHA-256')"
            >{{ detailDrawer.doc.fileHash || '-' }}</code>
          </el-descriptions-item>
          <el-descriptions-item label="存储路径">{{ detailDrawer.doc.filePath || '-' }}</el-descriptions-item>
        </el-descriptions>

        <el-descriptions title="解析与切分" :column="2" border size="small" class="detail-desc">
          <el-descriptions-item label="片段数">{{ detailDrawer.doc.segmentCount ?? 0 }} 段</el-descriptions-item>
          <el-descriptions-item label="触发次数">{{ detailDrawer.doc.retryCount ?? 0 }} 次</el-descriptions-item>
          <el-descriptions-item label="切分方式">{{ detailDrawer.doc.splitterText || '-' }}</el-descriptions-item>
          <el-descriptions-item label="切分参数">
            {{ detailDrawer.doc.segmentSize ?? '-' }} 字 / 重叠 {{ detailDrawer.doc.overlapSize ?? '-' }} 字
          </el-descriptions-item>
          <el-descriptions-item label="正则">{{ detailDrawer.doc.splitterPattern || '-' }}</el-descriptions-item>
          <el-descriptions-item label="解析耗时">{{ detailDrawer.doc.durationText || '-' }}</el-descriptions-item>
          <el-descriptions-item label="解析时间">{{ detailDrawer.doc.parseTimeText || '-' }}</el-descriptions-item>
        </el-descriptions>

        <el-alert
          v-if="detailDrawer.doc.errorMsg"
          class="detail-error"
          type="error"
          :closable="false"
          show-icon
          title="解析失败原因"
          :description="detailDrawer.doc.errorMsg"
        />

        <div class="detail-actions">
          <el-button size="small" :disabled="detailDrawer.doc.status !== 1" @click="openSegments(detailDrawer.doc)">
            查看片段
          </el-button>
          <el-button size="small" @click="openVersions(detailDrawer.doc)">版本历史</el-button>
          <el-button v-if="detailDrawer.doc.filePath" size="small" @click="openPreview(detailDrawer.doc)">
            预览原文
          </el-button>
          <el-button v-if="detailDrawer.doc.filePath" size="small" @click="handleDownload(detailDrawer.doc)">
            下载原文
          </el-button>
          <el-button
            size="small"
            type="primary"
            :disabled="detailDrawer.doc.status === 2"
            @click="openParseDialog([detailDrawer.doc])"
          >
            {{ detailDrawer.doc.status === 3 ? '重试解析' : detailDrawer.doc.status === 0 ? '解析' : '重新解析' }}
          </el-button>
        </div>
      </template>
    </el-drawer>

    <!-- 片段明细抽屉: 查看切分结果(rag_segment), 支持搜索/复制/跳转向量库 -->
    <RagSegmentDrawer v-model="segDrawer.visible" :document="segDrawer.doc" />

    <!-- 全页拖拽上传蒙层: 拖文件进页面时显示, 松开即上传(目标 = 当前所在库) -->
    <div v-if="dragOverlay" class="drop-overlay">
      <div class="drop-box">
        <el-icon class="drop-icon"><UploadFilled /></el-icon>
        <div class="drop-title">松开鼠标, 添加到上传列表</div>
        <div class="drop-sub">
          支持 PDF / DOCX / XLSX / XLS / MD / TXT(单个 ≤ 20MB), .zip 压缩包(≤ 50MB)自动展开入库
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, nextTick, onMounted, onUnmounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  UploadFilled,
  Document,
  Refresh,
  Search,
  Plus,
  Edit,
  Delete,
  ArrowDown,
  Setting,
  MoreFilled,
  Download,
  Loading,
  CopyDocument
} from '@element-plus/icons-vue'
import { marked } from 'marked'
import DOMPurify from 'dompurify'
import { init as initPptxPreview } from 'pptx-preview'
import { renderAsync as renderDocxPreview } from 'docx-preview'
import * as XLSX from 'xlsx'
import {
  uploadRagFiles,
  uploadRagArchive,
  parseRagDocument,
  getRagDocuments,
  deleteRagDocument,
  batchDeleteRagDocuments,
  downloadRagDocument,
  getRagPreview,
  getRagVersions,
  downloadRagVersion,
  getRagSplitters,
  getRagCollections,
  getRagCollectionStats,
  createRagCollection,
  updateRagCollection,
  deleteRagCollection,
  moveRagDocuments,
  previewRagCollectionExport,
  exportRagCollection
} from '@/api/rag'
import RagSegmentDrawer from '@/components/RagSegmentDrawer.vue'

// ---------------- 表格列显示设置 ----------------

/** 可配置的次要列; 核心列(勾选/展开/编号/文档/所属库/状态/操作)始终显示 */
const OPTIONAL_COLS = [
  { key: 'segmentCount', label: '片段数' },
  { key: 'fileSize', label: '大小' },
  { key: 'versionNo', label: '版本' },
  { key: 'splitter', label: '切分方式' },
  { key: 'uploadBy', label: '上传人' },
  { key: 'createTime', label: '上传时间' },
  { key: 'parseTime', label: '解析时间' },
  { key: 'parseDurationMs', label: '解析耗时' },
  { key: 'recentOp', label: '最近操作' }
]
const DEFAULT_VISIBLE_COLS = {
  segmentCount: true,
  fileSize: true,
  versionNo: true,
  splitter: false,
  uploadBy: false,
  createTime: false,
  parseTime: false,
  parseDurationMs: false,
  recentOp: false
}
const COLS_STORAGE_KEY = 'rag-manage-visible-cols'

/** 列显隐状态(localStorage 记忆; 配置损坏回退默认) */
const visibleCols = ref({ ...DEFAULT_VISIBLE_COLS })
try {
  const saved = JSON.parse(localStorage.getItem(COLS_STORAGE_KEY) || '{}')
  visibleCols.value = { ...DEFAULT_VISIBLE_COLS, ...saved }
} catch (e) {
  // 本地配置损坏, 用默认值
}

function saveVisibleCols() {
  localStorage.setItem(COLS_STORAGE_KEY, JSON.stringify(visibleCols.value))
}

// ---------------- 文档详情(展开卡速览 + 抽屉完整档案) ----------------

/** 详情抽屉状态: doc 为当前行快照(打开时冻结, 列表刷新不影响正在查看的内容) */
const detailDrawer = ref({ visible: false, doc: null })

function openDocDetail(row) {
  detailDrawer.value = { visible: true, doc: { ...row } }
}

/** 状态文案/标签色(展开卡、抽屉共用, 与表格状态列语义一致) */
function statusText(row) {
  if (row.status === 0) return '待解析'
  if (row.status === 2) return `解析中 ${row.progress ?? 0}%`
  if (row.status === 3) return '解析失败'
  return '已解析'
}

function statusTagType(row) {
  if (row.status === 0) return 'warning'
  if (row.status === 2) return 'primary'
  if (row.status === 3) return 'danger'
  return 'success'
}

/** 复制文本(http 环境无 clipboard API 时回退 execCommand) */
async function copyText(text, tip = '已复制') {
  if (!text) return
  try {
    await navigator.clipboard.writeText(text)
  } catch (e) {
    const ta = document.createElement('textarea')
    ta.value = text
    ta.style.position = 'fixed'
    ta.style.opacity = '0'
    document.body.appendChild(ta)
    ta.select()
    document.execCommand('copy')
    document.body.removeChild(ta)
  }
  ElMessage.success(tip)
}

/** 操作列下拉分发: 悬停展开的菜单项统一走这里 */
function onRowCommand(command, row) {
  switch (command) {
    case 'detail':
      openDocDetail(row)
      break
    case 'preview':
      openPreview(row)
      break
    case 'versions':
      openVersions(row)
      break
    case 'parse':
      openParseDialog([row])
      break
    case 'download':
      handleDownload(row)
      break
    case 'delete':
      handleDelete(row)
      break
  }
}

// ---------------- 数据 ----------------

const route = useRoute()
const router = useRouter()

const files = ref([])
const segments = ref(0)
const keyword = ref('')
const loadingDocs = ref(false)

// ---------------- 知识库集合(库) ----------------

/** 自建知识库列表(左侧面板; 0=默认知识库虚拟库不占记录, 前端固定渲染) */
const collections = ref([])
/** 当前库(null = 全部文档; 0 = 默认知识库; >0 = 指定库); 与 URL ?collectionId= 同步, 刷新不丢 */
const currentCollectionId = ref(null)

/**
 * 面板汇总统计(后端实时 count): 「全部文档」「默认知识库」固定行 Badge 专用。
 * 不能用列表分页的 total —— 它只代表「当前选中库 + 当前筛选」的结果数, 切到空库/搜索无结果时会变 0,
 * 更不能用 total 减去各库之和推算默认库(同样被当前视图污染)。
 */
const collectionStats = ref({ allDocumentCount: 0, defaultDocumentCount: 0 })

/** 库编辑弹窗: create / edit */
const collectionDialog = ref({ visible: false, mode: 'create', id: null })
const savingCollection = ref(false)
const collectionForm = ref({
  name: '',
  description: '',
  sortOrder: 0,
  splitterType: null,
  segmentSize: null,
  overlapSize: null,
  splitterPattern: ''
})

/** 拉取库列表 + 面板汇总统计(两个请求并行; 所有增删/移动/上传操作后统一调这里刷新 Badge) */
async function loadCollections() {
  try {
    const [list, stats] = await Promise.all([getRagCollections(), getRagCollectionStats()])
    collections.value = list || []
    collectionStats.value = stats || { allDocumentCount: 0, defaultDocumentCount: 0 }
  } catch (e) {
    collections.value = []
    // 统计失败时保留上次值, 避免网络抖动把 Badge 清零误导用户
  }
}

/** 切换当前库: 回第 1 页重新拉取; URL 同步 ?collectionId=(刷新/回退不丢状态) */
function selectCollection(id) {
  currentCollectionId.value = id
  page.value = 1
  router.replace({
    query: { ...route.query, collectionId: id === null ? undefined : String(id) }
  })
  loadDocuments()
}

/** 打开新建弹窗(清空表单) */
function openCreateCollection() {
  collectionDialog.value = { visible: true, mode: 'create', id: null }
  collectionForm.value = {
    name: '',
    description: '',
    sortOrder: 0,
    splitterType: null,
    segmentSize: null,
    overlapSize: null,
    splitterPattern: ''
  }
}

/** 打开编辑弹窗(回填库信息) */
function openEditCollection(c) {
  collectionDialog.value = { visible: true, mode: 'edit', id: c.id }
  collectionForm.value = {
    name: c.name,
    description: c.description || '',
    sortOrder: c.sortOrder ?? 0,
    splitterType: c.splitterType || null,
    segmentSize: c.segmentSize ?? null,
    overlapSize: c.overlapSize ?? null,
    splitterPattern: c.splitterPattern || ''
  }
}

/** 弹窗保存: 新建/编辑共用, 库名唯一校验在后端 */
async function confirmCollectionDialog() {
  const f = collectionForm.value
  if (!f.name || !f.name.trim()) {
    ElMessage.warning('请输入库名')
    return
  }
  const payload = {
    name: f.name.trim(),
    description: f.description?.trim() || undefined,
    sortOrder: f.sortOrder ?? 0,
    splitterType: f.splitterType || undefined,
    segmentSize: f.splitterType ? f.segmentSize : undefined,
    overlapSize: f.splitterType ? f.overlapSize : undefined,
    splitterPattern: f.splitterType === 'regex' ? f.splitterPattern?.trim() || undefined : undefined
  }
  savingCollection.value = true
  try {
    if (collectionDialog.value.mode === 'create') {
      await createRagCollection(payload)
      ElMessage.success(`知识库「${payload.name}」已创建`)
    } else {
      await updateRagCollection(collectionDialog.value.id, payload)
      ElMessage.success('知识库已更新')
    }
    collectionDialog.value.visible = false
    await loadCollections()
    // 库名/配置变化影响列表展示(所属库列)与解析预填, 刷新文档列表
    await loadDocuments(true)
  } catch (e) {
    // 错误提示由拦截器弹出(如重名)
  } finally {
    savingCollection.value = false
  }
}

/** 删库(二次确认明示回落后果): 文档自动回落默认知识库, 向量不受影响 */
async function handleDeleteCollection(c) {
  const docCount = c.documentCount ?? 0
  const tip = docCount
    ? `该库有 ${docCount} 个文档, 删除后将移入「默认知识库」(文档与向量均不受影响)。`
    : '该库为空, 删除后不影响任何文档。'
  try {
    await ElMessageBox.confirm(`确定删除知识库「${c.name}」吗? ${tip}`, '删除知识库', {
      type: 'warning',
      confirmButtonText: '删除',
      confirmButtonClass: 'el-button--danger'
    })
  } catch (e) {
    return // 用户取消
  }
  try {
    const moved = await deleteRagCollection(c.id)
    ElMessage.success(
      `知识库「${c.name}」已删除${moved > 0 ? `, ${moved} 个文档已移入默认知识库` : ''}`
    )
    // 若正停在被删的库视图, 切回全部文档
    if (currentCollectionId.value === c.id) selectCollection(null)
    await loadCollections()
    await loadDocuments(true)
  } catch (e) {
    // 错误提示由拦截器弹出
  }
}

/** 执行移动(拖拽 drop 与批量「移动到库」下拉共用): 一次请求, 成功后刷新列表与面板统计 */
async function doMove(ids, collectionId) {
  const targetName =
    collectionId === 0
      ? '默认知识库'
      : collections.value.find((c) => c.id === collectionId)?.name || `库 ${collectionId}`
  loadingDocs.value = true
  try {
    const moved = await moveRagDocuments(ids, collectionId)
    ElMessage.success(`已移动 ${moved} 个文档到「${targetName}」`)
    selection.value = []
    await Promise.all([loadCollections(), refreshAfterChange()])
  } catch (e) {
    ElMessage.error('移动失败: ' + (e.message || '未知错误'))
  } finally {
    loadingDocs.value = false
  }
}

/** 批量栏「移动到库」下拉入口 */
async function moveSelected(collectionId) {
  const targets = [...selectionDocs.value]
  if (!targets.length) return
  await doMove(
    targets.map((f) => f.id),
    collectionId
  )
}

// ---------------- 拖拽移动到库 ----------------

/**
 * 拖拽状态: docId = 被拖行 id(行半透明), count = 随行移动的文档数(勾选联动);
 * dropTargetId = 当前悬停的目标库(高亮)。dragleave 不清高亮, 由 dragend/drop 统一清,
 * 避免移入库项子元素时的闪烁。
 */
const dragState = ref({ docId: null, count: 0 })
const dropTargetId = ref(null)
/** 拖拽会话内的文档 id 列表(dragstart 决定, drop 消费) */
let dragIds = []

/** 行拖拽开始: 该行已勾选 → 移动全部勾选文档(Notion/语雀惯例); 否则只移动该行 */
function onRowDragStart(row, event) {
  const ids = selectionDocs.value.some((f) => f.id === row.id)
    ? selectionDocs.value.map((f) => f.id)
    : [row.id]
  dragIds = ids
  dragState.value = { docId: row.id, count: ids.length }
  dropTargetId.value = null
  // Firefox 必须 setData 才会进入拖拽流程; effectAllowed=move 让目标显示"移动"光标
  if (event.dataTransfer) {
    event.dataTransfer.setData('text/plain', ids.join(','))
    event.dataTransfer.effectAllowed = 'move'
  }
}

/** 拖拽结束(无论是否成功放下): 清空全部拖拽状态 */
function onRowDragEnd() {
  dragState.value = { docId: null, count: 0 }
  dropTargetId.value = null
  dragIds = []
}

/** 悬停库高亮(仅拖拽进行中生效; dragover 需持续触发, Vue 的 .prevent 修饰符已自动阻止默认行为) */
function onDragOver(collectionId) {
  if (dragState.value.docId == null) return
  dropTargetId.value = collectionId
}

/** 放下: 移动到目标库; 目标 = 当前所在库时无意义, 直接忽略 */
async function onDrop(collectionId, event) {
  event?.preventDefault?.()
  const ids = [...dragIds]
  const dragging = dragState.value.docId != null
  onRowDragEnd()
  if (!dragging || !ids.length) return
  if (collectionId === currentCollectionId.value) {
    ElMessage.info('所选文档已在该知识库中')
    return
  }
  await doMove(ids, collectionId)
}

// ---------------- 全页拖拽上传 ----------------

/** 蒙层显隐 + 拖入计数(子元素间移动会成对触发 enter/leave, 加减归零才收蒙层) */
const dragOverlay = ref(false)
let dragDepth = 0

/** 拖拽入口: 仅系统文件拖入才显示蒙层(表格行拖拽移动库的 types 不含 Files; 上传弹窗开着时交给弹窗内拖拽区) */
function onDocDragEnter(e) {
  if (dragState.value.docId != null) return
  if (uploadDialog.value.visible) return
  if (detailDrawer.value.visible) return
  if (![...(e.dataTransfer?.types || [])].includes('Files')) return
  e.preventDefault()
  dragDepth++
  dragOverlay.value = true
}

/** 必须阻止 dragover 默认行为, 否则松手时浏览器直接打开文件 */
function onDocDragOver(e) {
  if (dragOverlay.value) e.preventDefault()
}

function onDocDragLeave() {
  dragDepth = Math.max(dragDepth - 1, 0)
  if (dragDepth === 0) dragOverlay.value = false
}

/** 松手: 打开上传弹窗并预填列表(先确认再上传, 与「上传文档」按钮同一体验) */
function onDocDrop(e) {
  e.preventDefault()
  dragDepth = 0
  dragOverlay.value = false
  // 弹窗内拖拽区(el-upload)已自行处理, 冒泡到此会重复添加
  if (e.target?.closest?.('.el-upload-dragger')) return
  const files = [...(e.dataTransfer?.files || [])]
  if (!files.length) return
  if (uploadDialog.value.visible && uploadDialog.value.phase !== 'collect') {
    ElMessage.warning(
      uploadDialog.value.phase === 'uploading'
        ? '正在上传中, 请等待完成后再添加'
        : '本批已完成, 点「完成」后再添加新文件'
    )
    return
  }
  detailDrawer.value.visible = false
  if (!uploadDialog.value.visible) openUploadDialog()
  files.forEach((f) => addUploadFile({ file: f }))
}

// ---------------- 知识库导出(zip) ----------------

/**
 * 导出弹窗状态: preview 为 null 表示预览未就绪(v-loading);
 * 预览接口同时是前置校验(空库/不存在/超上限), 失败即收起弹窗
 */
const exportDialog = ref({
  visible: false,
  collectionId: null,
  loading: false,
  downloading: false,
  preview: null
})
const exportOptions = ref({ includeVersions: false })

/** 打开导出弹窗: 拉预览统计(文档数/历史版本数/原文合计体积) */
async function openExportDialog(c) {
  exportDialog.value = {
    visible: true,
    collectionId: c.id,
    loading: true,
    downloading: false,
    preview: null
  }
  exportOptions.value = { includeVersions: false }
  try {
    exportDialog.value.preview = await previewRagCollectionExport(c.id)
  } catch (e) {
    // 空库等业务错误: 拦截器已弹提示, 收起弹窗
    exportDialog.value.visible = false
  } finally {
    exportDialog.value.loading = false
  }
}

/** 确认导出: blob 流式下载 zip(打包可能较久, timeout=0), 成功后自动关闭弹窗 */
async function confirmExport() {
  const d = exportDialog.value
  if (!d.preview || d.downloading) return
  d.downloading = true
  try {
    const res = await exportRagCollection(d.collectionId, exportOptions.value)
    const stamp = new Date().toISOString().slice(0, 10).replaceAll('-', '')
    saveBlob(res.data, `${d.preview.libName}_导出_${stamp}.zip`)
    ElMessage.success(`已导出「${d.preview.libName}」${d.preview.documentCount} 个文档`)
    d.visible = false
  } catch (e) {
    // blob 错误响应: 后端 JSON 被包成 Blob, 解析出真实原因再提示
    let msg = e.message || '未知错误'
    if (e.response?.data instanceof Blob) {
      try {
        msg = JSON.parse(await e.response.data.text()).msg || msg
      } catch (e2) {
        // 非 JSON 错误体, 用默认信息
      }
    }
    ElMessage.error('导出失败: ' + msg)
  } finally {
    d.downloading = false
  }
}

/** blob → 浏览器保存(临时 URL + a.download) */
function saveBlob(blob, fileName) {
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = fileName
  document.body.appendChild(a)
  a.click()
  a.remove()
  URL.revokeObjectURL(url)
}

/** 格式筛选选项(与上传白名单一致) */
const FILE_TYPES = ['pdf', 'docx', 'pptx', 'xlsx', 'xls', 'md', 'txt']

/** 筛选条件: 状态/格式/上传时间范围(空 = 不筛) */
const filters = ref({ status: null, fileType: '', dateRange: null })
/** 服务端分页状态 */
const page = ref(1)
const size = ref(10)
const total = ref(0)

/** 片段明细抽屉: v-model 开关 + 目标文档 */
const segDrawer = ref({ visible: false, doc: null })

/** 打开片段抽屉(仅已解析文档; 片段数列点击入口) */
function openSegments(row) {
  if (row.status !== 1) return
  segDrawer.value = { visible: true, doc: row }
}

/** 筛选变化: 回到第 1 页重新拉取 */
function onFilterChange() {
  page.value = 1
  loadDocuments()
}

/** 每页条数变化: 回到第 1 页重新拉取 */
function onSizeChange() {
  page.value = 1
  loadDocuments()
}

/** 增删后刷新; 若当前页已空且不是第 1 页, 回退一页(避免停在空页) */
async function refreshAfterChange() {
  await loadDocuments(true)
  if (!files.value.length && page.value > 1) {
    page.value -= 1
    await loadDocuments(true)
  }
}

// ---------------- 切分方式(解析弹窗参数) ----------------

/** 后端支持的切分方式(由 SplitterType 枚举下发); 接口不可用时为空, 解析走后端默认切分 */
const splitters = ref([])
/** 解析使用的切分方式; 记住上次选择, 刷新页面不丢(仅前端偏好) */
const SPLIT_STORE_KEY = 'rag-split-preference'
const splitForm = ref({ type: 'recursive', segmentSize: null, overlap: null, pattern: '' })
/** 是否展开自定义参数(块大小 / 重叠 / 正则); 不展开时由后端取该方式默认值 */
const advanced = ref(false)
const currentSplitter = computed(() => splitters.value.find((s) => s.code === splitForm.value.type))
const minSize = computed(() => currentSplitter.value?.minSegmentSize ?? 50)
const maxSize = computed(() => currentSplitter.value?.maxSegmentSize ?? 4000)

/** 切换切分方式: 回填该方式的默认参数并记住选择 */
function onSplitterChange() {
  applySplitterDefaults()
  saveSplitPreference()
}

/** 把当前方式的默认参数回填到表单 */
function applySplitterDefaults() {
  const s = currentSplitter.value
  if (!s) return
  splitForm.value.segmentSize = s.defaultSegmentSize
  splitForm.value.overlap = s.defaultOverlap
  splitForm.value.pattern = s.patternSupported ? s.defaultPattern || '' : ''
}

/** 记住本次选择(仅前端偏好, 失败不影响解析) */
function saveSplitPreference() {
  try {
    localStorage.setItem(
      SPLIT_STORE_KEY,
      JSON.stringify({
        type: splitForm.value.type,
        advanced: advanced.value,
        segmentSize: splitForm.value.segmentSize,
        overlap: splitForm.value.overlap,
        pattern: splitForm.value.pattern
      })
    )
  } catch (e) {
    // 隐私模式等场景 localStorage 不可用, 忽略
  }
}

/** 恢复上次选择; 方式已不存在(后端下线)返回 false, 由调用方回填默认值 */
function restoreSplitPreference() {
  try {
    const raw = localStorage.getItem(SPLIT_STORE_KEY)
    if (!raw) return false
    const saved = JSON.parse(raw)
    if (!saved || !splitters.value.some((s) => s.code === saved.type)) return false
    const target = splitters.value.find((s) => s.code === saved.type)
    splitForm.value.type = saved.type
    advanced.value = !!saved.advanced
    splitForm.value.segmentSize = saved.segmentSize ?? target.defaultSegmentSize
    splitForm.value.overlap = saved.overlap ?? target.defaultOverlap
    splitForm.value.pattern =
      saved.pattern || (target.patternSupported ? target.defaultPattern || '' : '')
    return true
  } catch (e) {
    return false
  }
}

/** 组装解析参数: 未展开自定义参数时只传方式, 其余由后端取该方式默认值 */
function splitOptions() {
  const options = { splitterType: splitForm.value.type }
  if (advanced.value) {
    options.segmentSize = splitForm.value.segmentSize
    options.overlap = splitForm.value.overlap
    if (currentSplitter.value?.patternSupported) options.pattern = splitForm.value.pattern
  }
  return options
}

/** 拉取后端支持的切分方式并恢复上次选择(接口不可用则隐藏选择区, 解析走后端默认切分) */
async function loadSplitters() {
  try {
    splitters.value = (await getRagSplitters()) || []
  } catch (e) {
    splitters.value = []
    return
  }
  if (!splitters.value.length) return
  if (!restoreSplitPreference()) applySplitterDefaults()
}

// ---------------- 上传(仅保存) ----------------

const MAX_SIZE = 20 * 1024 * 1024

const MAX_ARCHIVE_SIZE = 50 * 1024 * 1024

// ---------------- 上传弹窗(收集 → 上传 → 完成) ----------------

/**
 * 上传交互: 按钮/全页拖入 → 弹窗内先收集文件(预检, 无效项标红可删)
 * → 点「开始上传」→ 圆环进度 + 行级状态实时回填 → 完成态。
 * 普通文件聚合一次批量请求; zip 逐包解压(单包失败不影响其余)。
 */

/** 文件预检: 返回 { ok, reason }, 原因展示在列表行(不打断批量添加) */
function checkUploadFile(file) {
  const lower = (file.name || '').toLowerCase()
  if (lower.endsWith('.zip')) {
    if (file.size > MAX_ARCHIVE_SIZE) return { ok: false, reason: '压缩包超过 50MB' }
    return { ok: true, reason: '' }
  }
  if (!/\.(txt|md|markdown|pdf|docx|xlsx|xls|pptx)$/i.test(lower)) {
    return { ok: false, reason: '不支持的格式(支持 pdf/docx/xlsx/xls/pptx/md/txt 或 zip)' }
  }
  if (file.size > MAX_SIZE) return { ok: false, reason: '超过 20MB' }
  if (file.size === 0) return { ok: false, reason: '文件为空' }
  return { ok: true, reason: '' }
}

let uploadRowId = 0

/** 上传弹窗状态: phase = collect(收集) | uploading(上传中) | done(完成); targetCollectionId 在弹窗内确认 */
const uploadDialog = ref({
  visible: false,
  phase: 'collect',
  items: [],
  targetCollectionId: 0
})

/** 当前视图对应的默认目标库(「全部文档」视图 → 默认知识库) */
function defaultTargetCollectionId() {
  return currentCollectionId.value ?? 0
}

function openUploadDialog() {
  // 后台上传中再次打开可继续看进度; 其余情况重置(目标库默认当前所在库)
  if (uploadDialog.value.phase !== 'uploading') {
    uploadDialog.value = {
      visible: true,
      phase: 'collect',
      items: [],
      targetCollectionId: defaultTargetCollectionId()
    }
  }
  uploadDialog.value.visible = true
}

/** 添加文件到列表(无效项也入列标红, 提交时跳过); 上传中/完成态不接受新文件 */
function addUploadFile({ file }) {
  if (uploadDialog.value.phase !== 'collect') return
  const check = checkUploadFile(file)
  uploadDialog.value.items.push({
    id: ++uploadRowId,
    file,
    valid: check.ok,
    reason: check.reason,
    status: 'waiting', // waiting | uploading | success | fail
    // zip 收集态就说明展开语义, 避免用户以为包本身会作为一个文档入库
    msg: /\.zip$/i.test(file.name || '') ? '将自动展开包内白名单文档后入库' : '',
    overwritten: false
  })
}

function removeUploadRow(idx) {
  uploadDialog.value.items.splice(idx, 1)
}

const validCount = computed(() => uploadDialog.value.items.filter((i) => i.valid).length)
const invalidCount = computed(() => uploadDialog.value.items.length - validCount.value)
const successCount = computed(() => uploadDialog.value.items.filter((i) => i.status === 'success').length)
const failCount = computed(() => uploadDialog.value.items.filter((i) => i.status === 'fail').length)
const doneCount = computed(() => successCount.value + failCount.value)
const overwriteCount = computed(() =>
  uploadDialog.value.items.reduce((s, i) => s + (i.overwritten ? 1 : 0), 0)
)
const uploadPercent = computed(() =>
  validCount.value === 0 ? 0 : Math.round((doneCount.value / validCount.value) * 100)
)
const circleStatus = computed(() => {
  if (uploadDialog.value.phase !== 'done') return undefined
  return failCount.value === 0 ? 'success' : 'warning'
})

function rowTagType(row) {
  if (!row.valid || row.status === 'fail') return 'danger'
  if (row.status === 'success') return 'success'
  if (row.status === 'uploading') return 'primary'
  return 'info'
}

function rowTagText(row) {
  if (!row.valid) return '无效'
  if (row.status === 'uploading') return '上传中'
  if (row.status === 'success') return '已上传'
  if (row.status === 'fail') return '失败'
  return '待上传'
}

/** 开始上传: 普通文件聚合一次批量请求, zip 逐包解压(并发互不影响); 全部结束转完成态并刷新 */
async function startUpload() {
  const dialog = uploadDialog.value
  const rows = dialog.items.filter((i) => i.valid)
  if (!rows.length || dialog.phase === 'uploading') return
  dialog.phase = 'uploading'
  // 目标库以弹窗内的选择为准(收集态可改, 开始上传后锁定)
  const collectionId = dialog.targetCollectionId ?? 0
  const zipRows = rows.filter((r) => /\.zip$/i.test(r.file.name || ''))
  const fileRows = rows.filter((r) => !/\.zip$/i.test(r.file.name || ''))
  const tasks = []
  if (fileRows.length) {
    fileRows.forEach((r) => (r.status = 'uploading'))
    tasks.push(
      uploadRagFiles(fileRows.map((r) => r.file), collectionId)
        .then((res) => applyBatchResult(res, fileRows))
        .catch((e) => fileRows.forEach((r) => setRowFail(r, e)))
    )
  }
  for (const r of zipRows) {
    r.status = 'uploading'
    tasks.push(
      uploadRagArchive(r.file, collectionId)
        .then((res) => {
          r.status = 'success'
          r.msg = `展开入库 ${res.success} 个文档${res.fail ? `, 跳过 ${res.fail} 个` : ''}`
          r.overwritten = (res.items || []).some((i) => i.overwritten)
        })
        .catch((e) => setRowFail(r, e))
    )
  }
  await Promise.all(tasks)
  dialog.phase = 'done'
  await Promise.all([loadDocuments(), loadCollections()])
  // 传到别的库时, 当前列表可能看不到新文档, 明确告知去向
  if (currentCollectionId.value != null && currentCollectionId.value !== collectionId) {
    ElMessage.info(`文档已上传到「${targetCollectionName(collectionId)}」, 可切换到该库查看`)
  }
}

/** 目标库 id → 显示名 */
function targetCollectionName(id) {
  return id === 0
    ? '默认知识库'
    : collections.value.find((c) => c.id === id)?.name || `库 ${id}`
}

/** 批量上传结果回填行状态: 按 fileName 匹配(同名列按出现顺序消费, 对应同名覆盖更新链) */
function applyBatchResult(res, rows) {
  const items = [...(res.items || [])]
  const failures = [...(res.failures || [])]
  for (const row of rows) {
    const okIdx = items.findIndex((it) => it.fileName === row.file.name)
    if (okIdx >= 0) {
      const it = items.splice(okIdx, 1)[0]
      row.status = 'success'
      if (it.overwritten) {
        row.overwritten = true
        row.msg = `同名覆盖更新(旧版本 v${it.archivedVersionNo ?? 1} 已归档)`
      }
      continue
    }
    const badIdx = failures.findIndex((f) => f.fileName === row.file.name)
    if (badIdx >= 0) {
      const f = failures.splice(badIdx, 1)[0]
      row.status = 'fail'
      row.msg = f.message
    } else {
      row.status = 'fail'
      row.msg = '未返回结果'
    }
  }
}

function setRowFail(row, e) {
  row.status = 'fail'
  row.msg = e?.message || '上传失败'
}

/** 完成后关闭弹窗: 清空列表回到收集态(后台上传中的弹窗不重置, 重开可见进度) */
function closeUploadDialog() {
  uploadDialog.value.visible = false
  if (uploadDialog.value.phase !== 'uploading') {
    uploadDialog.value = {
      visible: false,
      phase: 'collect',
      items: [],
      targetCollectionId: defaultTargetCollectionId()
    }
  }
}

// ---------------- 解析(异步触发 + 轮询进度) ----------------

/** 解析任务提交中(弹窗按钮 loading) */
const triggering = ref(false)

/** 解析弹窗: targets = 待解析文档列表 */
const parseDialog = ref({ visible: false, targets: [] })

const reParseCountInDialog = computed(
  () => parseDialog.value.targets.filter((f) => f.status === 1).length
)

/** 打开解析弹窗(单条或批量入口统一走这里); 解析中的文档不可重复触发 */
function openParseDialog(targets) {
  const usable = targets.filter((f) => f.status !== 2)
  if (!usable.length) {
    ElMessage.warning('所选文档都在解析中, 请等待完成')
    return
  }
  parseDialog.value = { visible: true, targets: usable }
  // 库级默认切分配置预填(仅对"首次解析"的文档生效; 已解析过沿用各自方案由用户确认)
  const first = usable[0]
  const lib = collections.value.find((c) => c.id === (first?.collectionId ?? 0) * 1)
  if (lib?.splitterType && splitters.value.some((s) => s.code === lib.splitterType)) {
    splitForm.value.type = lib.splitterType
    splitForm.value.segmentSize = lib.segmentSize ?? null
    splitForm.value.overlap = lib.overlapSize ?? null
    splitForm.value.pattern = lib.splitterPattern || ''
    advanced.value = lib.segmentSize != null
  }
}

/** 弹窗确认: 逐个提交解析任务(触发即返回), 提交后启动轮询看进度 */
async function confirmParse() {
  const targets = parseDialog.value.targets
  parseDialog.value.visible = false
  saveSplitPreference()
  triggering.value = true
  let ok = 0
  let fail = 0
  try {
    for (const f of targets) {
      try {
        await parseRagDocument(f.id, splitOptions())
        ok++
      } catch (e) {
        fail++
        ElMessage.error(`「${f.fileName}」解析触发失败: ${e.message || '未知错误'}`)
      }
    }
  } finally {
    triggering.value = false
  }
  if (ok > 0) {
    ElMessage.success(`已提交 ${ok} 个解析任务, 进度将自动刷新`)
    await loadDocuments(true)
    startParsePolling()
  }
  if (fail > 0 && ok === 0) {
    ElMessage.warning('解析任务未能启动, 请稍后重试')
  }
}

// ---------------- 解析进度轮询 ----------------

/** 轮询定时器(存在"解析中"文档时每 1.5s 刷列表) */
let pollTimer = null

/** 刷新前的状态快照(用于"解析完成/失败"一次性提示) */
let statusSnapshot = {}

function startParsePolling() {
  if (pollTimer) return
  pollTimer = setInterval(async () => {
    if (!files.value.some((f) => f.status === 2)) {
      stopParsePolling()
      return
    }
    // 记录刷新前状态 → 静默刷新 → 对状态发生迁移的文档给一次性提示
    statusSnapshot = Object.fromEntries(files.value.map((f) => [f.id, f.status]))
    await loadDocuments(true)
    for (const f of files.value) {
      const prev = statusSnapshot[f.id]
      if (prev === 2 && f.status === 1) {
        ElMessage.success(`「${f.fileName}」解析完成, 入库 ${f.segmentCount} 个片段`)
      } else if (prev === 2 && f.status === 3) {
        ElMessage.error(`「${f.fileName}」解析失败: ${f.errorMsg || '未知错误'}`)
      }
    }
  }, 1500)
}

function stopParsePolling() {
  if (pollTimer) {
    clearInterval(pollTimer)
    pollTimer = null
  }
  statusSnapshot = {}
}

// ---------------- 删除 ----------------

/** 删除文档(含其向量), 带确认弹窗 */
async function handleDelete(f) {
  try {
    await ElMessageBox.confirm(
      `确定删除「${f.fileName}」吗? 该文件的 ${f.segmentCount || 0} 个片段将从知识库一并移除。`,
      '删除文档',
      { type: 'warning', confirmButtonText: '删除', confirmButtonClass: 'el-button--danger' }
    )
  } catch (e) {
    return // 用户取消
  }
  try {
    await deleteRagDocument(f.id)
    ElMessage.success(`「${f.fileName}」已删除`)
    await Promise.all([refreshAfterChange(), loadCollections()])
  } catch (e) {
    ElMessage.error('删除失败: ' + (e.message || '未知错误'))
  }
}

/** 批量删除勾选文档(含其向量): 一次请求, 后端逐个清理并返回部分失败明细 */
async function handleBatchDelete() {
  const targets = [...selectionDocs.value]
  if (!targets.length) return
  try {
    await ElMessageBox.confirm(
      `确定删除所选 ${targets.length} 个文档吗? 共 ${targets.reduce((s, f) => s + (f.segmentCount || 0), 0)} 个片段将从知识库一并移除。`,
      '批量删除',
      { type: 'warning', confirmButtonText: '删除', confirmButtonClass: 'el-button--danger' }
    )
  } catch (e) {
    return // 用户取消
  }
  loadingDocs.value = true
  try {
    const res = await batchDeleteRagDocuments(targets.map((f) => f.id))
    if (res.fail > 0) {
      const detail = (res.failures || [])
        .map((f) => `「${f.fileName}」${f.message}`)
        .join('；')
      ElMessage({ type: 'warning', duration: 8000,
        message: `已删除 ${res.success} 个, ${res.fail} 个失败: ${detail}` })
    } else {
      ElMessage.success(`已删除 ${res.success} 个文档`)
    }
  } catch (e) {
    ElMessage.error('批量删除失败: ' + (e.message || '未知错误'))
  } finally {
    loadingDocs.value = false
    await Promise.all([refreshAfterChange(), loadCollections()])
  }
}

/** 下载文档原文: blob → 临时 URL 触发浏览器保存(文件名用原始文件名) */
async function handleDownload(row) {
  try {
    const res = await downloadRagDocument(row.id)
    const url = URL.createObjectURL(res.data)
    const a = document.createElement('a')
    a.href = url
    a.download = row.fileName
    document.body.appendChild(a)
    a.click()
    a.remove()
    URL.revokeObjectURL(url)
  } catch (e) {
    ElMessage.error('下载失败: ' + (e.message || '未知错误'))
  }
}

// ---------------- 文档预览 ----------------

/** 预览弹窗状态: mode 由后端按格式决定(native=PDF/PPTX/Excel 原文 / markdown / text) */
const previewDlg = ref({
  visible: false,
  doc: null,
  loading: false,
  fileType: '',
  mode: '',
  html: '',
  text: '',
  pdfUrl: null,
  docxReady: false,
  pptxReady: false,
  sheets: [],
  activeSheet: '',
  imageCount: 0,
  truncated: false
})

/** 原文渲染容器(docx-preview / pptx-preview 需要 DOM ref) */
const previewDocxRef = ref(null)
const previewPptxRef = ref(null)

/**
 * 打开预览: 先取后端预览内容, 再按 mode 渲染。
 * PDF 用下载接口的 blob 交给浏览器原生查看器; PPTX 用 pptx-preview 前端库渲染原文
 * (浏览器没有 pptx 引擎, 该库把 .pptx 解析成幻灯片样式 HTML);
 * markdown 用 marked + DOMPurify(防文档内容里的 XSS); txt 用 pre 原样展示。
 */
async function openPreview(row) {
  cleanupPreview()
  previewDlg.value = {
    visible: true,
    doc: row,
    loading: true,
    fileType: row.fileType || '',
    mode: '',
    html: '',
    text: '',
    pdfUrl: null,
    docxReady: false,
    pptxReady: false,
    sheets: [],
    activeSheet: '',
    imageCount: 0,
    truncated: false
  }
  try {
    const data = await getRagPreview(row.id)
    const s = previewDlg.value
    s.fileType = data.fileType || s.fileType
    s.mode = data.mode || 'text'
    s.imageCount = data.imageCount || 0
    s.truncated = !!data.truncated
    if (s.mode === 'native') {
      const res = await downloadRagDocument(row.id)
      const t = (s.fileType || '').toLowerCase()
      if (t === 'docx') {
        await renderDocxPreviewAsync(res.data)
      } else if (t === 'pptx') {
        await renderPptxPreview(res.data)
      } else if (t === 'xls' || t === 'xlsx') {
        renderXlsxPreview(res.data)
      } else {
        s.pdfUrl = URL.createObjectURL(new Blob([res.data], { type: 'application/pdf' }))
      }
    } else if (s.mode === 'markdown') {
      s.html = DOMPurify.sanitize(
        marked.parse(String(data.content || ''), { breaks: true, gfm: true })
      )
    } else {
      s.text = String(data.content || '')
    }
  } catch (e) {
    ElMessage.error('预览失败: ' + (e.message || '未知错误'))
  } finally {
    previewDlg.value.loading = false
  }
}

/**
 * DOCX 原文渲染: blob → ArrayBuffer → docx-preview 渲染出接近 Word 的版式(页面/表格/图片/页眉页脚)。
 * 库会自行注入样式到容器; 渲染失败给出明确提示可下载查看。
 */
async function renderDocxPreviewAsync(blob) {
  const buffer = await blob.arrayBuffer()
  previewDlg.value.docxReady = true
  await nextTick()
  const el = previewDocxRef.value
  if (!el) return
  try {
    await renderDocxPreview(buffer, el, el, {
      className: 'docx',
      inWrapper: true,
      ignoreWidth: false,
      ignoreHeight: false,
      renderHeaders: true,
      renderFooters: true
    })
  } catch (e) {
    previewDlg.value.docxReady = false
    ElMessage.warning('Word 原文渲染失败(可能含不支持的元素), 请下载原文查看')
  }
}

/**
 * PPTX 原文渲染: blob → ArrayBuffer → pptx-preview 逐页渲染。
 * 复杂动画/切换效果不还原(预览以看内容为主); 渲染失败给出明确提示可下载查看。
 */
async function renderPptxPreview(blob) {
  const buffer = await blob.arrayBuffer()
  previewDlg.value.pptxReady = true
  await nextTick() // 等 v-else-if 容器挂载, 才能拿 ref
  const el = previewPptxRef.value
  if (!el) return
  el.innerHTML = ''
  try {
    const previewer = initPptxPreview(el, { width: el.clientWidth })
    await previewer.preview(buffer)
  } catch (e) {
    previewDlg.value.pptxReady = false
    ElMessage.warning('PPT 原文渲染失败(可能含不支持的元素), 请下载原文查看')
  }
}

/**
 * Excel 原文渲染: SheetJS 解析 workbook → 每个 Sheet 转 HTML 表格(合并单元格保留),
 * 标签页切换。单 Sheet 超 2000 行截断渲染(超大表全量渲染 DOM 会卡死弹窗)。
 */
function renderXlsxPreview(blob) {
  const MAX_ROWS = 2000
  blob.arrayBuffer().then((buffer) => {
    try {
      const wb = XLSX.read(buffer, { type: 'array' })
      const sheets = wb.SheetNames.map((name) => {
        let ws = wb.Sheets[name]
        let truncated = false
        const ref = ws['!ref']
        if (ref) {
          const range = XLSX.utils.decode_range(ref)
          if (range.e.r - range.s.r + 1 > MAX_ROWS) {
            range.e.r = range.s.r + MAX_ROWS - 1
            ws = Object.assign({}, ws, { '!ref': XLSX.utils.encode_range(range) })
            truncated = true
          }
        }
        return {
          name,
          truncated,
          html: XLSX.utils.sheet_to_html(ws, { header: '', footer: '' })
        }
      })
      previewDlg.value.sheets = sheets
      previewDlg.value.activeSheet = sheets.length ? sheets[0].name : ''
    } catch (e) {
      ElMessage.warning('Excel 原文渲染失败(可能含不支持的元素), 请下载原文查看')
    }
  })
}

/** 关闭弹窗时释放 PDF blob URL, 避免内存泄漏 */
function cleanupPreview() {
  if (previewDlg.value.pdfUrl) {
    URL.revokeObjectURL(previewDlg.value.pdfUrl)
    previewDlg.value.pdfUrl = null
  }
  previewDlg.value.docxReady = false
  previewDlg.value.pptxReady = false
  previewDlg.value.sheets = []
  previewDlg.value.activeSheet = ''
}

// ---------------- 版本历史 ----------------

/** 版本历史抽屉状态: 列表由 GET /documents/{id}/versions 拉取(归档的旧版本) */
const versionDrawer = ref({ visible: false, doc: null, loading: false, list: [] })

async function openVersions(row) {
  versionDrawer.value = { visible: true, doc: row, loading: true, list: [] }
  try {
    versionDrawer.value.list = await getRagVersions(row.id)
  } catch (e) {
    ElMessage.error('版本历史加载失败: ' + (e.message || '未知错误'))
  } finally {
    versionDrawer.value.loading = false
  }
}

/** 下载归档版本原文(blob → 浏览器保存, 文件名带版本号前缀) */
async function downloadVersion(v) {
  const doc = versionDrawer.value.doc
  if (!doc) return
  try {
    const res = await downloadRagVersion(doc.id, v.id)
    const url = URL.createObjectURL(res.data)
    const a = document.createElement('a')
    a.href = url
    a.download = `v${v.versionNo}_${v.fileName}`
    document.body.appendChild(a)
    a.click()
    a.remove()
    URL.revokeObjectURL(url)
  } catch (e) {
    ElMessage.error('版本下载失败: ' + (e.message || '未知错误'))
  }
}

// ---------------- 表格勾选 ----------------

/** 当前勾选行(el-table selection 事件) */
const selection = ref([])
const selectionDocs = computed(() => selection.value)

function onSelectionChange(rows) {
  selection.value = rows
}

// ---------------- 展示辅助 ----------------

/** 切分方式编码 → 短名(优先用后端下发的短名, 接口不可用退回编码) */
function splitterShort(code) {
  return splitters.value.find((s) => s.code === code)?.shortLabel || code || '默认'
}

/**
 * 文档 → "递归 300/50": 仅已解析(status=1)才展示。
 * 待解析时 DB 列默认值(recursive/300/50)会带出来, 但那是解析时才会真正指定的参数, 显示了会误导。
 */
function splitterLabel(item) {
  if (!item || item.status !== 1 || !item.splitterType) return ''
  return `${splitterShort(item.splitterType)} ${item.segmentSize}/${item.overlapSize}`
}

/** 字节 → 可读大小(B/KB/MB) */
function formatSize(bytes) {
  if (bytes == null) return '-'
  if (bytes < 1024) return bytes + ' B'
  if (bytes < 1024 * 1024) return (bytes / 1024).toFixed(1) + ' KB'
  return (bytes / (1024 * 1024)).toFixed(2) + ' MB'
}

/** ISO 时间 → yyyy-MM-dd HH:mm */
function formatTimeText(t) {
  if (!t) return ''
  const d = new Date(t)
  if (Number.isNaN(d.getTime())) return String(t).replace('T', ' ').slice(0, 16)
  const pad = (n) => String(n).padStart(2, '0')
  return (
    `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}` +
    ` ${pad(d.getHours())}:${pad(d.getMinutes())}`
  )
}

/** 毫秒 → 人类可读耗时 */
function formatDuration(ms) {
  if (ms == null || ms < 0) return '-'
  if (ms < 1000) return `${ms}ms`
  if (ms < 60000) return `${(ms / 1000).toFixed(1)}s`
  const m = Math.floor(ms / 60000)
  const s = Math.round((ms % 60000) / 1000)
  return s ? `${m}m${s}s` : `${m}m`
}

/** el-select clearable 清空后值可能为 undefined/''/null, 统一成"不传" */
function norm(v) {
  return v === null || v === undefined || v === '' ? undefined : v
}

/** 拉取文档列表(服务端分页+筛选)并补充展示字段; silent=true 用于轮询(不闪 loading) */
async function loadDocuments(silent = false) {
  if (!silent) loadingDocs.value = true
  try {
    const data = await getRagDocuments({
      page: page.value,
      size: size.value,
      keyword: norm(keyword.value.trim()) || undefined,
      status: norm(filters.value.status),
      fileType: norm(filters.value.fileType),
      collectionId: norm(currentCollectionId.value),
      startDate: norm(filters.value.dateRange?.[0]),
      endDate: norm(filters.value.dateRange?.[1])
    })
    files.value = (data.records || []).map((d) => ({
      ...d,
      sizeText: formatSize(d.fileSize),
      timeText: formatTimeText(d.createTime),
      parseTimeText: formatTimeText(d.parseTime),
      updateTimeText: formatTimeText(d.updateTime),
      durationText: formatDuration(d.parseDurationMs),
      hashShort: d.fileHash ? `${d.fileHash.slice(0, 12)}…` : '-',
      splitterText: splitterLabel(d),
      splitterTitle: `切分方式: ${splitterLabel(d)}${d.splitterPattern ? ` · 正则 ${d.splitterPattern}` : ''}`
    }))
    total.value = data.total || 0
    segments.value = data.segmentTotal || 0
    // 页面加载/刷新时若已有解析中的任务(如后台刚重启), 自动接续轮询
    if (files.value.some((d) => d.status === 2)) startParsePolling()
  } catch (e) {
    // 拉取失败不阻断页面
  } finally {
    if (!silent) loadingDocs.value = false
  }
}

onUnmounted(() => {
  stopParsePolling()
  cleanupPreview()
})

onMounted(async () => {
  // URL 带 ?collectionId= 时恢复库视图(刷新/分享链接不丢状态)
  const qid = Number(route.query.collectionId)
  if (!Number.isNaN(qid) && route.query.collectionId !== undefined) {
    currentCollectionId.value = qid
  }
  await Promise.all([loadSplitters(), loadCollections()])
  await loadDocuments()
})
</script>

<style scoped>
.rag-manage-page {
  height: 100%;
  display: flex;
  flex-direction: column;
}

/* ---------- 主从布局: 左库面板 + 右文档区 ---------- */
.rag-layout {
  flex: 1;
  min-height: 0;
  display: flex;
  gap: 14px;
  align-items: stretch;
}

.collection-aside {
  width: 232px;
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  background: #fff;
  border-radius: 10px;
  box-shadow: 0 1px 6px rgba(0, 0, 0, 0.05);
  padding: 12px 10px;
  overflow-y: auto;
}

.aside-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 6px 8px;
  border-bottom: 1px solid #f0f2f5;
  margin-bottom: 6px;
}

.aside-title {
  font-size: 14px;
  font-weight: 600;
  color: #303133;
}

.collection-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 10px;
  border-radius: 6px;
  cursor: pointer;
  font-size: 13px;
  color: #606266;
  transition: background 0.15s;
}

.collection-item:hover {
  background: #f5f7fa;
}

.collection-item.active {
  background: #ecf5ff;
  color: #409eff;
  font-weight: 600;
}

.collection-name {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.collection-badge {
  font-size: 12px;
  color: #909399;
  background: #f0f2f5;
  border-radius: 9px;
  padding: 0 7px;
  line-height: 18px;
  flex-shrink: 0;
}

.collection-item.active .collection-badge {
  background: #d9ecff;
  color: #409eff;
}

.collection-ops {
  display: none;
  gap: 2px;
  flex-shrink: 0;
}

.collection-item:hover .collection-ops {
  display: inline-flex;
}

.op-icon {
  font-size: 13px;
  color: #909399;
  padding: 2px;
  border-radius: 3px;
}

.op-icon:hover {
  color: #409eff;
  background: #e6eefc;
}

.op-icon.danger:hover {
  color: #f56c6c;
  background: #fde9e9;
}

.aside-tip {
  margin-top: auto;
  padding: 10px 6px 2px;
  font-size: 11px;
  line-height: 1.6;
  color: #c0c4cc;
}

.page-card {
  flex: 1;
  min-width: 0;
  min-height: 0;
  display: flex;
  flex-direction: column;
  background: #fff;
  border-radius: 10px;
  box-shadow: 0 1px 6px rgba(0, 0, 0, 0.05);
  padding: 16px 20px;
}

.form-tip {
  margin-left: 8px;
  font-size: 12px;
  color: #909399;
}

/* ---------- 知识库导出弹窗 ---------- */
.export-body {
  min-height: 120px;
}

.export-lib {
  font-size: 15px;
  font-weight: 600;
  color: #303133;
  margin-bottom: 12px;
}

.export-stats {
  display: flex;
  gap: 12px;
  margin-bottom: 14px;
}

.export-stat {
  flex: 1;
  background: #f5f7fa;
  border-radius: 8px;
  padding: 10px 0;
  text-align: center;
}

.export-stat .num {
  display: block;
  font-size: 18px;
  font-weight: 600;
  color: #409eff;
}

.export-stat .lbl {
  display: block;
  margin-top: 2px;
  font-size: 12px;
  color: #909399;
}

.export-tip {
  margin-top: 12px;
  font-size: 12px;
  line-height: 1.7;
  color: #909399;
  background: #f5f7fa;
  border-radius: 6px;
  padding: 8px 12px;
}

/* ---------- 全页拖拽上传蒙层 ---------- */
.drop-overlay {
  position: fixed;
  inset: 0;
  z-index: 3000;
  background: rgba(64, 158, 255, 0.08);
  backdrop-filter: blur(2px);
  display: flex;
  align-items: center;
  justify-content: center;
  pointer-events: none; /* 让 drop 事件落到根容器, 蒙层只做视觉 */
}

.drop-box {
  border: 2px dashed #409eff;
  border-radius: 14px;
  background: #fff;
  padding: 34px 48px;
  text-align: center;
  box-shadow: 0 8px 30px rgba(64, 158, 255, 0.25);
}

.drop-icon {
  font-size: 44px;
  color: #409eff;
}

.drop-title {
  margin-top: 10px;
  font-size: 16px;
  font-weight: 600;
  color: #303133;
}

.drop-sub {
  margin-top: 6px;
  font-size: 12px;
  color: #909399;
}

/* ---------- 上传弹窗 ---------- */
.upload-panel {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.upload-target {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.target-label {
  font-size: 13px;
  color: #606266;
  flex-shrink: 0;
}

.target-tip {
  font-size: 12px;
  color: #909399;
}

.upload-progress {
  display: flex;
  align-items: center;
  gap: 20px;
  background: #f5f7fa;
  border-radius: 10px;
  padding: 12px 18px;
}

.circle-num {
  font-size: 14px;
  font-weight: 600;
  color: #303133;
}

.progress-stats {
  display: flex;
  gap: 18px;
  font-size: 13px;
  color: #606266;
}

.progress-stats b {
  font-size: 16px;
}

.stat-ok b {
  color: #67c23a;
}

.stat-fail b {
  color: #f56c6c;
}

.stat-over b {
  color: #e6a23c;
}

.dz-icon {
  font-size: 40px;
  color: #c0c4cc;
  margin-bottom: 6px;
}

.dz-title {
  font-size: 14px;
  color: #606266;
}

.dz-sub {
  margin-top: 4px;
  font-size: 12px;
  color: #909399;
}

.upload-list {
  max-height: 260px;
  overflow-y: auto;
  border: 1px solid #ebeef5;
  border-radius: 8px;
}

.upload-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 12px;
  border-bottom: 1px solid #f5f7fa;
}

.upload-row:last-child {
  border-bottom: none;
}

.upload-row.invalid .row-name {
  color: #f56c6c;
}

.row-type {
  color: #909399;
  flex-shrink: 0;
}

.row-info {
  flex: 1;
  min-width: 0;
}

.row-name {
  font-size: 13px;
  color: #303133;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.row-msg {
  font-size: 12px;
  color: #909399;
  margin-top: 2px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.upload-row.invalid .row-msg {
  color: #f56c6c;
}

.row-size {
  font-size: 12px;
  color: #909399;
  flex-shrink: 0;
}

.row-remove {
  color: #c0c4cc;
  cursor: pointer;
  flex-shrink: 0;
}

.row-remove:hover {
  color: #f56c6c;
}

.row-loading {
  color: #409eff;
  flex-shrink: 0;
}

.upload-warn {
  font-size: 12px;
  color: #e6a23c;
}

/* ---------- 工具条 ---------- */
.toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-shrink: 0;
}

.toolbar-left {
  display: flex;
  align-items: center;
  gap: 12px;
}

.search-input {
  width: 220px;
}
.filter-select { width: 110px; }
.filter-date { width: 240px; }
.table-footer {
  display: flex;
  justify-content: flex-end;
  margin-top: 12px;
}
.cell-sub {
  font-size: 11px;
  color: #a8abb2;
  line-height: 1.4;
}
/* ---------- 展开行: 分组概览卡 ---------- */
.doc-detail-card {
  margin: 0 12px 4px 92px;
  padding: 12px 16px;
  border: 1px solid #e4e7ed;
  border-radius: 8px;
  background: #fafcff;
}

.dd-head {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  margin-bottom: 10px;
}

.dd-title {
  font-size: 13px;
  font-weight: 600;
  color: #303133;
}

.dd-sub {
  font-size: 12px;
  color: #909399;
}

.dd-more {
  margin-left: auto;
}

.dd-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
}

.dd-group {
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 6px;
  padding: 8px 12px;
  min-width: 0;
}

.dd-group-title {
  font-size: 11px;
  color: #909399;
  border-bottom: 1px solid #f0f2f5;
  padding-bottom: 5px;
  margin-bottom: 6px;
}

.dd-item {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  line-height: 1.9;
  min-width: 0;
}

.dd-item > span {
  flex: 0 0 66px;
  color: #909399;
}

.dd-item > b,
.dd-item > code {
  font-weight: 500;
  color: #303133;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.dd-item code,
.detail-hash {
  font-family: Consolas, Monaco, monospace;
}

.dd-copy {
  display: flex;
  align-items: center;
  gap: 4px;
  cursor: pointer;
  color: #409eff;
}

.dd-copy:hover {
  text-decoration: underline;
}

.dd-error {
  margin-top: 10px;
}

.dd-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 2px;
  margin-top: 8px;
  padding-top: 6px;
  border-top: 1px dashed #ebeef5;
}

/* ---------- 文档详情抽屉 ---------- */
.detail-hero {
  display: flex;
  align-items: center;
  gap: 12px;
  background: #f5f7fa;
  border-radius: 8px;
  padding: 12px;
  margin-bottom: 16px;
}

.detail-hero-icon {
  font-size: 30px;
  color: #409eff;
  flex-shrink: 0;
}

.detail-hero-main {
  flex: 1;
  min-width: 0;
}

.detail-hero-name {
  font-size: 14px;
  font-weight: 600;
  color: #303133;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.detail-hero-sub {
  font-size: 12px;
  color: #909399;
  margin-top: 4px;
}

.detail-desc {
  margin-bottom: 16px;
}

.detail-hash {
  cursor: pointer;
  color: #409eff;
  word-break: break-all;
}

.detail-hash:hover {
  text-decoration: underline;
}

.detail-error {
  margin-bottom: 16px;
}

.detail-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  padding-top: 12px;
  border-top: 1px solid #ebeef5;
}

@media (max-width: 1200px) {
  .dd-grid {
    grid-template-columns: 1fr;
  }
}
.version-current {
  margin-bottom: 14px;
  padding: 10px 14px;
  border-radius: 6px;
  background: #f4f8ff;
  border: 1px solid #d9e8ff;
  font-size: 12px;
  line-height: 1.7;
  color: #606266;
}
.version-current b { color: #409eff; }

.toolbar-right {
  display: flex;
  align-items: center;
  gap: 10px;
}

.stat-chip {
  font-size: 13px;
  color: #606266;
  background: #f4f7fd;
  border: 1px solid #e3ecfb;
  border-radius: 14px;
  padding: 4px 12px;
}

/* ---------- 文档预览弹窗 ---------- */
.preview-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 10px;
  font-size: 12px;
  color: #909399;
}
.preview-img-hint { color: #b8860b; }
.preview-truncated { color: #e6a23c; }
.preview-body {
  height: 70vh;
  border: 1px solid #ebeef5;
  border-radius: 6px;
  overflow: auto;
  background: #fff;
}
.preview-pdf {
  display: block;
  width: 100%;
  height: 100%;
  border: 0;
}
.preview-pptx {
  height: 100%;
  overflow: auto;
  padding: 16px 0;
  display: flex;
  flex-direction: column;
  align-items: center;
}
.preview-xlsx {
  height: 100%;
  display: flex;
  flex-direction: column;
}
.preview-xlsx .xlsx-tabs {
  height: 100%;
  display: flex;
  flex-direction: column;
}
.preview-xlsx .xlsx-tabs :deep(.el-tabs__content) {
  flex: 1;
  overflow: auto;
}
.preview-xlsx .xlsx-tabs :deep(.el-tabs__header) {
  margin: 0;
  padding: 0 16px;
  background: #f5f7fa;
}
.xlsx-truncated {
  margin-left: 4px;
  font-size: 10px;
  color: #e6a23c;
}
.xlsx-sheet { padding: 16px; }
/* v-html 动态插入的 DOM 不带 scoped 属性, 内部元素一律用 :deep() 才能命中(否则表格线不显示) */
.xlsx-sheet :deep(table) {
  border-collapse: collapse;
  font-size: 13px;
}
.xlsx-sheet :deep(td) {
  border: 1px solid #dcdfe6;
  padding: 4px 10px;
  min-width: 60px;
  max-width: 420px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: #303133;
}
.preview-text {
  margin: 0;
  padding: 20px 28px;
  white-space: pre-wrap;
  word-break: break-word;
  font-family: Consolas, Monaco, 'Courier New', monospace;
  font-size: 13px;
  line-height: 1.75;
  color: #303133;
}
.preview-md {
  padding: 20px 28px;
  font-size: 14px;
  line-height: 1.75;
  color: #303133;
}
.preview-docx {
  height: 100%;
  overflow: auto;
  background: #f5f7fa;
}
/*
 * docx-preview 可读性兜底: POI/简易工具生成的 docx 常缺 sectPr.pgSz 与段落间距,
 * 库默认样式会把页面压成内容高度、p 的 margin 为 0, 文字挤成一小块。
 * 这里的 width/min-height/padding 是"默认值": 文档自带页面尺寸/页边距时以内联样式优先。
 */
.preview-docx :deep(.docx-wrapper) { padding: 24px; background: #e8eaed; }
.preview-docx :deep(section.docx) {
  width: 794px;           /* A4 @96dpi */
  min-height: 1123px;
  padding: 72px 90px;     /* 约 2.5cm 页边距 */
  margin: 0 auto 24px;
}
.preview-docx :deep(section.docx p) {
  margin: 0 0 6px;
  min-height: 0;
  line-height: 1.65;
}
.preview-docx :deep(section.docx table) { margin: 8px 0; }
.preview-docx :deep(section.docx td),
.preview-docx :deep(section.docx th) {
  border: 1px solid #d9d9d9;
  padding: 4px 8px;
}
.preview-md :deep(h1) { font-size: 24px; border-bottom: 1px solid #ebeef5; padding-bottom: 8px; }
.preview-md :deep(h2) { font-size: 20px; }
.preview-md :deep(h3) { font-size: 17px; }
.preview-md :deep(p) { margin: 8px 0; }
.preview-md :deep(table) { border-collapse: collapse; width: 100%; margin: 12px 0; font-size: 13px; }
.preview-md :deep(th),
.preview-md :deep(td) { border: 1px solid #dcdfe6; padding: 6px 10px; text-align: left; }
.preview-md :deep(th) { background: #f5f7fa; }
.preview-md :deep(blockquote) {
  margin: 10px 0;
  padding: 8px 12px;
  border-left: 3px solid #409eff;
  background: #f4f8ff;
  color: #606266;
}
.preview-md :deep(code) { background: #f5f7fa; padding: 1px 4px; border-radius: 3px; }
.preview-md :deep(pre) { background: #f5f7fa; padding: 12px; border-radius: 4px; overflow: auto; }
.preview-md :deep(img) { max-width: 100%; }

/* ---------- 上传能力提示条 ---------- */
.upload-hint {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  flex-shrink: 0;
  margin: 10px 0 12px;
  padding: 7px 12px;
  font-size: 12px;
  color: #606266;
  background: #f7f9fc;
  border-left: 3px solid #2d6cdf;
  border-radius: 4px;
}
.hint-label {
  font-weight: 600;
  color: #303133;
}
.fmt-chip {
  font-size: 11px;
  font-weight: 600;
  padding: 1px 6px;
  border-radius: 3px;
}
.fmt-pdf  { color: #f56c6c; background: #fef0f0; }
.fmt-docx { color: #185abd; background: #ecf2fe; }
.fmt-xlsx { color: #1d8a4e; background: #eaf7ef; }
.fmt-pptx { color: #e97132; background: #fdf1e7; }
.fmt-md   { color: #2d6cdf; background: #ecf2fe; }
.fmt-txt  { color: #67c23a; background: #f0f9eb; }
.hint-divider { color: #c0c4cc; }
.hint-note { color: #909399; }

/* ---------- 批量操作栏 ---------- */
.batch-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 8px 12px;
  margin-top: 12px;
  border-radius: 8px;
  background: #eef4ff;
  border: 1px solid #d3e3fd;
}

.batch-count {
  font-size: 13px;
  color: #2d6cdf;
  font-weight: 600;
}

.batch-ops {
  display: flex;
  align-items: center;
  gap: 8px;
}

/* ---------- 表格 ---------- */
.doc-table {
  margin-top: 14px;
  flex: 1;
}

/* 操作列「更多」按钮: 平时淡化, 鼠标移入行时加深(下拉菜单由 trigger=hover 自动展开) */
.row-more {
  opacity: 0.45;
  transition: opacity 0.15s;
}

.doc-table :deep(.el-table__row:hover) .row-more,
.doc-table :deep(.hover-row) .row-more {
  opacity: 1;
}

/* 列显示设置下拉 */
.col-menu {
  min-width: 150px;
  padding: 6px 12px;
}

.col-menu-title {
  font-size: 12px;
  color: #909399;
  padding: 2px 0 6px;
  margin-bottom: 4px;
  border-bottom: 1px solid #ebeef5;
}

.col-menu-item {
  display: block;
  padding: 2px 0;
  cursor: pointer;
}

.doc-cell {
  display: flex;
  align-items: center;
  gap: 10px;
  cursor: grab;
  border-radius: 4px;
}

.doc-cell:active {
  cursor: grabbing;
}

/* 被拖拽行半透明(视觉反馈: 正在被移动的是它) */
.doc-cell.dragging {
  opacity: 0.45;
}

/* 拖拽悬停的目标库: 内描边高亮(比变色更明确"放到这里") */
.collection-item.drop-active {
  box-shadow: inset 0 0 0 2px #409eff;
  background: #ecf5ff;
}

.doc-icon {
  font-size: 18px;
  flex-shrink: 0;
}

/* 编号列: 纯数字 + 等宽字体, 弱化颜色不与文件名抢视觉 */
.doc-id {
  font-size: 13px;
  color: #909399;
  font-family: monospace;
  white-space: nowrap;
}

/* 片段数链接(已解析文档可点击打开片段抽屉) */
.seg-link {
  color: #2d6cdf;
  cursor: pointer;
  text-decoration: underline dotted;
  text-underline-offset: 3px;
}
.seg-link:hover {
  color: #1d4fb8;
}

.doc-text {
  min-width: 0;
}

.doc-name {
  font-size: 13px;
  color: #303133;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.doc-sub {
  font-size: 12px;
  color: #909399;
  margin-top: 2px;
}

.split-text {
  color: #2d6cdf;
}

/* 文件类型图标配色: pdf 红 / txt 绿 / md 蓝 / docx 蓝 / xlsx 绿 / pptx 橙 */
.doc-icon.type-pdf {
  color: #f56c6c;
}
.doc-icon.type-txt {
  color: #67c23a;
}
.doc-icon.type-md {
  color: #2d6cdf;
}
.doc-icon.type-docx {
  color: #185abd;
}
.doc-icon.type-xlsx {
  color: #1d8a4e;
}
.doc-icon.type-pptx {
  color: #e97132;
}

/* ---------- 解析弹窗 ---------- */
.parse-targets {
  font-size: 14px;
  color: #303133;
  line-height: 1.8;
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.split-box {
  margin-top: 14px;
  padding: 12px 14px;
  border-radius: 8px;
  background: #f8f9fb;
  border: 1px solid #e8eaee;
}

.split-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.split-row-adv {
  margin-top: 10px;
}

.split-label {
  flex-shrink: 0;
  font-size: 13px;
  color: #606266;
}

.split-select {
  flex: 1;
  min-width: 0;
}

.split-desc {
  margin-top: 4px;
  font-size: 12px;
  color: #909399;
  line-height: 1.6;
}

.split-adv-label {
  font-size: 13px;
  color: #606266;
}

.split-adv-tip {
  margin-left: auto;
  font-size: 12px;
  color: #c0c4cc;
}

.split-num {
  width: 100px;
}

.split-pattern {
  margin-top: 8px;
}
</style>

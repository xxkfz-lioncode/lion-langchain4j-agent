import request from './request'

/**
 * 上传知识文档(multipart, 仅保存不解析 — 切分入库走 parseRagDocument)
 * 同名且内容变更 = 覆盖更新: 旧版本归档 + 自动重新解析; 返回 { ..., overwritten, archivedVersionNo, versionNo }
 * 返回 { id, fileName, fileSize, fileType, filePath, segmentCount: 0, status: 0, createTime }
 */
export const uploadRagFile = (file) => {
  const formData = new FormData()
  formData.append('file', file)
  return request.post('/api/rag/upload', formData)
}

/**
 * 批量上传(一次请求多文件, 前端不再逐个文件各发一个请求): FormData 追加多个 files 字段
 * 返回 { success, fail, items: [{ id, fileName, overwritten, archivedVersionNo }], failures }
 */
export const uploadRagFiles = (files) => {
  const formData = new FormData()
  files.forEach((f) => formData.append('files', f))
  return request.post('/api/rag/upload-batch', formData)
}

/**
 * 触发解析(异步, 立即返回; 对已解析文档重复调用 = 重新解析, 先清旧向量再重建)
 * 切分方式可选: options = { splitterType, segmentSize, overlap, pattern }
 * (只传 splitterType = 用该方式默认参数; 都不传 = 后端默认递归切分)
 * 返回 { id, fileName, status: 2, progress: 0, retryCount } — 进度经 getRagDocuments 轮询获取
 */
export const parseRagDocument = (id, options = {}) => {
  const params = new URLSearchParams()
  if (options.splitterType) params.append('splitterType', options.splitterType)
  if (options.segmentSize != null) params.append('segmentSize', options.segmentSize)
  if (options.overlap != null) params.append('overlap', options.overlap)
  if (options.pattern) params.append('pattern', options.pattern)
  const qs = params.toString()
  return request.post(`/api/rag/documents/${id}/parse${qs ? '?' + qs : ''}`)
}

/**
 * 可选切分方式列表(解析时下拉框数据源):
 * [{ code, label, shortLabel, description, defaultSegmentSize, defaultOverlap,
 *    patternSupported, defaultPattern, patternHint, minSegmentSize, maxSegmentSize }]
 */
export const getRagSplitters = () => request.get('/api/rag/splitters')

/** 知识库文档列表(按上传时间倒序): [{ id, fileName, ..., status(0待解析/1已解析/2解析中/3失败), progress, errorMsg, retryCount, parseTime, ... }] */
/** 文档列表: 服务端分页 + 筛选 { page, size, keyword, status, fileType, startDate, endDate } */
export const getRagDocuments = (params) => request.get('/api/rag/documents', { params })

/** 删除单个文档(同时删除该文件全部向量) */
export const deleteRagDocument = (id) => request.delete(`/api/rag/documents/${id}`)

/**
 * 批量删除文档(一次请求, 不再前端循环逐个调): body = { ids: [1,2,3] }
 * 返回 { success, fail, failures: [{ id, fileName, message }] } —— 单条失败不阻断其余
 */
export const batchDeleteRagDocuments = (ids) =>
  request.post('/api/rag/documents/batch-delete', { ids })

/**
 * 文档片段明细(片段抽屉): rag_segment 表数据(切分原文视角), 按片段序号升序物理分页
 * params = { page(1起), size(默认20), keyword(片段内容关键字, 可空) }
 * 返回 { total, pages, page, size, records: [{ id, seq, page, charCount, content }] }
 */
export const getRagSegments = (id, params = {}) =>
  request.get(`/api/rag/documents/${id}/segments`, { params })

/**
 * 下载文档原文: blob 响应(拦截器返回完整 response, 调用方用 data + 保存文件名)
 * 用法: const res = await downloadRagDocument(id); URL.createObjectURL(res.data) 触发浏览器保存
 */
export const downloadRagDocument = (id) =>
  request.get(`/api/rag/documents/${id}/download`, { responseType: 'blob' })

/** 文档历史版本列表(同名覆盖更新归档的旧版本, 按版本号倒序) */
export const getRagVersions = (id) => request.get(`/api/rag/documents/${id}/versions`)

/** 下载历史版本原文(blob): 保存名建议 v{versionNo}_{fileName} */
export const downloadRagVersion = (id, versionId) =>
  request.get(`/api/rag/documents/${id}/versions/${versionId}/download`, { responseType: 'blob' })

/**
 * 文档内容预览(只读): 返回 { fileName, fileType, mode, content, truncated, imageCount }
 * mode: native(pdf/docx/pptx/xls/xlsx → 前端再取 blob 原文渲染)
 *       markdown(md → marked 渲染) / text(txt → 等宽原文)
 */
export const getRagPreview = (id) => request.get(`/api/rag/documents/${id}/preview`)

/**
 * 文档图片列表(图片资源页): rag_image 表物理分页
 * params = { page(1起), size(默认12), docId(可空), keyword(文件名关键字), onlyNoCaption(boolean) }
 * 返回 { total, pages, page, size, records: [{ id, docId, docName, fileName, page, mime,
 *        width, height, caption, objectKey, createTime }] }
 */
export const getRagImages = (params = {}) => request.get('/api/rag/images', { params })

/** 图片字节(blob): 前端 URL.createObjectURL(res.data) 生成缩略图/大图地址, 不暴露对象存储地址 */
export const getRagImageContent = (id) =>
  request.get(`/api/rag/images/${id}/content`, { responseType: 'blob' })

/**
 * 知识库问答(阻塞式整段返回), 返回 { answer, sources }
 * sources: 引用来源 [{ docId, fileName, page(PDF 页码, 文本类为 null),
 *           score(精排相关性 0-100, rerank 关闭/失败时为向量相似度), vectorScore(向量召回分, 可 null),
 *           snippet(摘要), text(片段全文) }]
 */
export const ragChat = (question) => request.post('/api/rag/chat', { question })

/** 当前知识库片段数 */
export const getRagSize = () => request.get('/api/rag/size')

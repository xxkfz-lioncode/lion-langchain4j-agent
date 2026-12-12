import request from './request'

/**
 * 智能填表 API。
 * <p>
 * 后端 controller: {@code com.lion.agent.formfill.controller.FormFillController}(路径 {@code /api/form-fill/**})。
 * 抽取/确认/历史对登录用户开放; 模板写接口仅 admin。
 */

// ====================== 模板 ======================

/** 模板列表(含字段定义, 前端据此渲染表单控件) */
export const listFormTemplates = (includeDisabled = false) =>
  request.get('/api/form-fill/templates', { params: { includeDisabled } })

/** 新增模板(admin): { code, name, category, description, fields: [] } */
export const createFormTemplate = (data) => request.post('/api/form-fill/templates', data)

/** 修改模板(admin, 仅自定义模板) */
export const updateFormTemplate = (id, data) => request.put(`/api/form-fill/templates/${id}`, data)

/** 删除模板(admin) */
export const deleteFormTemplate = (id) => request.delete(`/api/form-fill/templates/${id}`)

/** 复制模板(admin): 以当前模板为蓝本新建一份 */
export const copyFormTemplate = (id) => request.post(`/api/form-fill/templates/${id}/copy`)

// ====================== 抽取 ======================

/**
 * 抽取字段。
 * <p>
 * 入参二选一: { templateCode } 或 { fields: [...] }(内联定义, 免注册);
 * 素材二选一: { inputType: 'TEXT', content } 或 { inputType: 'IMAGE', imageBase64, imageMime }。
 */
export const extractFormFields = (data) => request.post('/api/form-fill/extract', data)

/** 确认填表结果: values = { fieldKey: value } */
export const confirmFormFill = (taskId, values) =>
  request.post(`/api/form-fill/tasks/${taskId}/confirm`, { values })

/** 取消任务 */
export const cancelFormFill = (taskId) => request.post(`/api/form-fill/tasks/${taskId}/cancel`)

// ====================== 历史 ======================

/** 任务列表: { page, size, status, keyword } */
export const listFormFillTasks = (params) => request.get('/api/form-fill/tasks', { params })

/** 任务详情(含原文与字段明细, 用于复盘) */
export const getFormFillTask = (taskId) => request.get(`/api/form-fill/tasks/${taskId}`)

/**
 * 已确认数据分页(按模板查看)。
 * <p>
 * 返回 { records: [{ taskId, templateCode, templateName, confirmedTime, values }], total, ... },
 * values 为「字段 key → 确认值」, 表格列与顺序完全由模板字段定义决定。
 *
 * @param {{templateCode?: string, keyword?: string, page?: number, size?: number}} params
 */
export const listFormFillRecords = (params) => request.get('/api/form-fill/records', { params })

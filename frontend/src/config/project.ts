/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */

/**
 * 项目级常量。
 *
 * ⚠ AGPL-3.0 第 13 条要求：使用者通过网络与本程序交互时，你必须向他们提供
 * 对应的源码。所以 SOURCE_URL 必须指向真实可访问的源码地址，
 * 换仓库或换品牌时请一并更新这里。
 */

/** 产品名，会出现在「开源许可」弹窗里 */
export const PROJECT_NAME = 'CustomReport 动态报表平台'

/** 对应源码地址（AGPL 第 13 条的"源码提供"入口） */
export const SOURCE_URL = 'https://github.com/helloiimok/custom-report'

/** 开源许可名称 */
export const LICENSE_NAME = 'GNU Affero General Public License v3.0 (AGPL-3.0)'

/** 商业授权咨询邮箱 */
export const CONTACT_EMAIL = 'helloimok@foxmail.com'

/** 当前版本，与 package.json 保持一致即可 */
export const PROJECT_VERSION = '0.1.0'

/**
 * 界面功能入口开关。
 *
 * 用来隐藏已被取代的旧入口，**不影响后端模块**——后端代码与数据都保留，
 * 把开关改回 true 就能恢复入口。
 */
export const UI_FEATURE_FLAGS = {
  /**
   * 旧「Excel 模板」入口（module/exceltemplate，2026-07-14 的 MVP）。
   *
   * 隐藏原因：只能按列顺序填充数据，与「导出」差异不大，能力已被
   * Excel 设计器完全覆盖；上线后再未迭代，实际只有 1 条测试数据。
   * 详见知识库《方案设计-Excel模板报表》。
   */
  legacyExcelTemplate: false,

  /**
   * 旧「Excel 设计器」入口（手写标记上传）。
   *
   * 隐藏原因：能力已被「打印模板」完全覆盖，且更强——数据源可选数据集或
   * 报表、可视化数据集关系、参数支持字典与级联、分组分页 + 组内页码、
   * 水印、保存校验、AI 助手，并同样能导出 Excel / PDF。
   *
   * 保留代码不删：后端 module/reportdesigner 与已上传的模板数据（含报表
   * 52 的批量户报表）都原样保留，把开关改回 true 即可恢复入口。
   */
  legacyExcelDesigner: false
}

/* 社区版构建适配：脱敏属于增强能力，社区版不发起脱敏 API 请求。 */
export interface ColumnMaskItem {
  columnName: string
  maskType: string
  maskRule?: string
  sortOrder?: number
}

export const maskApi = {
  list: async (..._args: unknown[]) => ({ data: [] as ColumnMaskItem[] }),
  save: async (..._args: unknown[]) => ({ data: null as null })
}

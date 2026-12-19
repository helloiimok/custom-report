/* 社区版构建适配：数据采集属于增强能力，社区菜单不加载动态采集入口。 */
export interface DataCollectionEntry {
  entryCode: string
  menuTitle: string
  requiredRoles?: string
  enabled?: boolean
}

export const dataCollectionApi = {
  myEntries: async (..._args: unknown[]) => ({ data: [] as DataCollectionEntry[] })
}

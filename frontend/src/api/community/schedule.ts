/* 社区版构建适配：社区版不装配调度 API 客户端。 */
export const scheduleApi = {
  pageSilent: async (..._args: unknown[]) => ({ data: { total: 0, records: [] as any[] } })
}

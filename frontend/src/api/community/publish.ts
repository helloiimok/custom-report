/* 社区版构建适配：发布中心属于增强能力，社区版不发起发布 API 请求。 */
export interface PublishLog {
  id: number
  entityType: string
  entityId: number
  action: string
  fromStatus: number
  toStatus: number
  fromStatusLabel: string
  toStatusLabel: string
  remark?: string
  createdByName: string
  createdAt: string
}

export interface PublishPackagePreview {
  schemaVersion: string
  rootType: string
  rootKey: string
  checksumValid: boolean
  nodeCount: number
  conflicts: unknown[]
  missingDependencies: unknown[]
  idMapping: unknown[]
  importable: boolean
}

const unavailable = async (..._args: unknown[]) => ({ data: null as null })

export const publishApi = {
  publishReport: unavailable,
  submitReport: unavailable,
  approveReport: unavailable,
  rejectReport: unavailable,
  publishDashboard: unavailable,
  publishDataset: unavailable,
  archiveReport: unavailable,
  archiveDashboard: unavailable,
  archiveDataset: unavailable,
  exportReport: unavailable,
  exportDashboard: unavailable,
  exportDataset: unavailable,
  importReport: unavailable,
  importDashboard: unavailable,
  importDataset: unavailable,
  previewImportReport: unavailable,
  previewImportDashboard: unavailable,
  previewImportDataset: unavailable,
  reportLogs: unavailable,
  dashboardLogs: unavailable,
  datasetLogs: unavailable,
  rollbackReport: unavailable,
  rollbackDashboard: unavailable,
  rollbackDataset: unavailable
}

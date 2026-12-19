/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
import { defineStore } from 'pinia'

export interface DraftParam {
  paramName: string
  paramLabel: string
  paramType: 'string' | 'number' | 'date' | 'datetime' | 'select' | 'integer' | 'decimal'
  isRequired: boolean
  defaultValue?: string
  sortOrder: number
}

export interface ReportDraft {
  sql: string
  params: DraftParam[]
  datasourceId?: number
}

export const useReportBuilderStore = defineStore('reportBuilder', {
  state: () => ({
    draft: null as ReportDraft | null
  }),
  actions: {
    setDraft(d: ReportDraft) { this.draft = d },
    takeDraft(): ReportDraft | null {
      const d = this.draft
      this.draft = null
      return d
    }
  }
})
<!--
  Copyright (C) 2026 CustomReport Authors
  SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
-->
<template>
  <el-dialog
    :model-value="modelValue"
    title="条件样式配置"
    width="920px"
    top="6vh"
    @update:model-value="(v: boolean) => emit('update:modelValue', v)"
    @open="init"
  >
    <el-alert type="info" :closable="false" show-icon style="margin-bottom:10px">
      <template #title>
        规则按顺序求值、<b>首命中生效</b>；保存后自动重新查询以查看效果。条件支持阈值分档与完整表达式（字段/四则/逻辑/白名单函数）。
      </template>
    </el-alert>

    <!-- 7.1 规则列表 -->
    <el-table :data="rules" size="small" border max-height="240" v-loading="listLoading">
      <el-table-column label="#" width="46">
        <template #default="scope">{{ scope.$index + 1 }}</template>
      </el-table-column>
      <el-table-column label="目标列" min-width="110">
        <template #default="scope">{{ scope.row.targetColumn }}</template>
      </el-table-column>
      <el-table-column label="条件" min-width="220">
        <template #default="scope">
          <code style="font-size:12px">{{ conditionSummary(scope.row as ReportColumnStyle) }}</code>
        </template>
      </el-table-column>
      <el-table-column label="样式" width="110">
        <template #default="scope">
          <span :style="previewStyle(scope.row as ReportColumnStyle)">示例Aa</span>
        </template>
      </el-table-column>
      <el-table-column label="启用" width="70">
        <template #default="scope">
          <el-switch :model-value="scope.row.enabled !== false"
            @change="(v: any) => toggleEnabled(scope.row as ReportColumnStyle, !!v)" />
        </template>
      </el-table-column>
      <el-table-column label="操作" width="150">
        <template #default="scope">
          <el-button link size="small" :disabled="scope.$index === 0" @click="moveRule(scope.$index, -1)">↑</el-button>
          <el-button link size="small" :disabled="scope.$index === rules.length - 1" @click="moveRule(scope.$index, 1)">↓</el-button>
          <el-button link size="small" type="primary" @click="editRule(scope.row as ReportColumnStyle)">编辑</el-button>
          <el-button link size="small" type="danger" @click="removeRule(scope.row as ReportColumnStyle)">删</el-button>
        </template>
      </el-table-column>
      <template #empty>
        <el-empty description="暂无规则" :image-size="48" />
      </template>
    </el-table>

    <el-divider style="margin:12px 0" />

    <!-- 模式切换 -->
    <el-radio-group v-model="mode" size="small" style="margin-bottom:10px">
      <el-radio-button label="band">分档模式</el-radio-button>
      <el-radio-button label="expr">表达式模式</el-radio-button>
    </el-radio-group>

    <el-form label-width="86px" size="small">
      <!-- 目标列 -->
      <el-form-item label="目标列">
        <el-select v-model="targetColumn" filterable placeholder="选择结果列" style="width:280px">
          <el-option v-for="c in columns" :key="c.key" :label="c.label || c.key" :value="c.key" />
        </el-select>
        <span v-if="editingId" style="margin-left:10px;color:#e6a23c">正在编辑规则 #{{ editingIndex }}</span>
      </el-form-item>

      <!-- 7.2 分档模式 -->
      <template v-if="mode === 'band'">
        <el-form-item label="阈值分档">
          <div style="width:100%">
            <div v-for="(b, i) in bands" :key="i" style="display:flex;gap:8px;align-items:center;margin-bottom:6px">
              <el-input-number v-model="b.high" :precision="4" :controls="false" placeholder="上限(留空=+∞)"
                style="width:170px" />
              <span style="color:#909399;font-size:12px">{{ i === 0 ? '&lt;' : '≥上档 且 &lt;' }} 上限 →</span>
              <el-color-picker v-model="b.color" :predefine="PRESET_COLORS" />
              <el-color-picker v-model="b.background" :predefine="PRESET_BG" />
              <el-checkbox v-model="b.bold">粗体</el-checkbox>
              <el-button link type="danger" size="small" @click="bands.splice(i, 1)" :disabled="bands.length <= 1">删档</el-button>
            </div>
            <div style="display:flex;gap:10px;align-items:center">
              <el-button size="small" @click="addBand">+ 添加档位</el-button>
              <span style="font-size:12px;color:#909399">档位自动编译为互斥区间；最后一档上限留空 = ≥上一档上限全着色</span>
            </div>
          </div>
        </el-form-item>
        <el-form-item label="">
          <el-button type="primary" :loading="saving" :disabled="!targetColumn || !bandsValid" @click="saveBands">
            {{ editingId ? '更新分档规则' : '保存分档规则' }}
          </el-button>
          <el-button @click="resetForms">清空</el-button>
          <span v-if="bandError" style="margin-left:10px;color:#f56c6c;font-size:12px">{{ bandError }}</span>
        </el-form-item>
      </template>

      <!-- 7.3 表达式模式 -->
      <template v-else>
        <el-form-item label="字段插入">
          <el-select v-model="insertField" filterable placeholder="选择字段插入到表达式" style="width:280px" clearable
            @change="insertFieldAtCursor">
            <el-option v-for="c in columns" :key="c.key" :label="c.label || c.key" :value="c.key" />
          </el-select>
        </el-form-item>
        <el-form-item label="表达式">
          <div style="width:100%">
            <el-input v-model="exprText" type="textarea" :rows="3"
              placeholder="例: 纯收入 / 家庭人口数 > 3000 AND 无劳动力人数 = 0" @input="scheduleValidate" />
            <div style="min-height:18px;font-size:12px;margin-top:4px">
              <span v-if="validateState === 'ok'" style="color:#67c23a">✓ 语法有效</span>
              <span v-else-if="validateState === 'error'" style="color:#f56c6c">✗ {{ validateMsg }}</span>
              <span v-else-if="validateState === 'pending'" style="color:#909399">校验中...</span>
            </div>
          </div>
        </el-form-item>
        <el-form-item label="样式">
          <el-color-picker v-model="exprColor" :predefine="PRESET_COLORS" />
          <el-color-picker v-model="exprBg" :predefine="PRESET_BG" style="margin-left:8px" />
          <el-checkbox v-model="exprBold" style="margin-left:10px">粗体</el-checkbox>
          <span :style="exprPreviewStyle" style="margin-left:14px;padding:2px 8px;border:1px dashed #dcdfe6;border-radius:3px">示例Aa</span>
        </el-form-item>
        <el-form-item label="">
          <el-button type="primary" :loading="saving" :disabled="!targetColumn || validateState !== 'ok'"
            @click="saveExpr">{{ editingId ? '更新规则' : '保存规则' }}</el-button>
          <el-button @click="runPreview" :disabled="validateState !== 'ok' || !sampleRows.length">样本行试算</el-button>
          <el-button @click="resetForms">清空</el-button>
        </el-form-item>

        <!-- 试算结果 -->
        <el-form-item v-if="previewResult" label="试算结果">
          <el-table :data="previewRows" size="small" border max-height="200" style="width:100%">
            <el-table-column label="#" width="46" prop="__row" />
            <el-table-column v-for="c in previewColumns" :key="c" :label="c" :min-width="90">
              <template #default="scope">{{ scope.row.__vals[c] }}</template>
            </el-table-column>
            <el-table-column label="命中" width="90">
              <template #default="scope">
                <span v-if="scope.row.__hit !== undefined"
                  :style="styleOfDef(scope.row.__hit)">■ 已命中</span>
                <span v-else style="color:#c0c4cc">—</span>
              </template>
            </el-table-column>
          </el-table>
        </el-form-item>
      </template>
    </el-form>

    <template #footer>
      <el-button @click="emit('update:modelValue', false)">关闭</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { cellStyleApi, type ReportColumnStyle, type CellStyleDef, type CellStylePreviewResult } from '@/api/cellStyle'
import type { ColumnMeta } from '@/api/report'

const props = defineProps<{
  modelValue: boolean
  reportId: number
  /** 当前结果列 (目标列下拉 + 试算列) */
  columns: ColumnMeta[]
  /** 样本行 (显示值, 取当前 buffer 前20行) */
  sampleRows: any[][]
}>()
const emit = defineEmits<{
  (e: 'update:modelValue', v: boolean): void
  /** 规则变更 (父组件据此自动重查) */
  (e: 'changed'): void
}>()

const PRESET_COLORS = ['#f56c6c', '#67c23a', '#409eff', '#e6a23c', '#9b59b6', '#13c2c2', '#000000']
const PRESET_BG = ['#ffe4e1', '#e8f8e5', '#e8f1ff', '#fff7e6', '#f5eeff']

// ===== 7.1 列表状态 =====
const rules = ref<ReportColumnStyle[]>([])
const listLoading = ref(false)
const saving = ref(false)
const mode = ref<'band' | 'expr'>('expr')
const targetColumn = ref('')
const editingId = ref<number | null>(null)
const editingIndex = ref(0)

async function init() {
  await loadRules()
  editingId.value = null
  resetForms()
}

async function loadRules() {
  listLoading.value = true
  try {
    const resp: any = await cellStyleApi.list(props.reportId)
    rules.value = resp.data || []
  } catch { rules.value = [] } finally { listLoading.value = false }
}

const conditionSummary = (row: ReportColumnStyle): string => {
  try {
    const ast = JSON.parse(row.conditionJson)
    return astToText(ast)
  } catch { return row.conditionJson }
}

const previewStyle = (row: ReportColumnStyle) => {
  let def: CellStyleDef = {}
  try { def = JSON.parse(row.styleJson) } catch { /* */ }
  return styleOf(def)
}

function styleOf(def: CellStyleDef): Record<string, string> {
  return {
    color: def.color || 'inherit',
    backgroundColor: def.background || 'transparent',
    fontWeight: def.bold ? 'bold' : 'normal'
  }
}

const exprPreviewStyle = computed(() => styleOf({ color: exprColor.value || undefined, background: exprBg.value || undefined, bold: exprBold.value }))

async function toggleEnabled(row: ReportColumnStyle, v: boolean) {
  try {
    await cellStyleApi.update(props.reportId, row.id!, { ...row, enabled: v })
    row.enabled = v
    emit('changed')
    ElMessage.success(v ? '已启用' : '已停用')
  } catch { /* 拦截器已提示 */ }
}

/** 上移下移 = 与相邻规则交换 priority (首命中顺序即列表顺序) */
async function moveRule(index: number, dir: -1 | 1) {
  const list = rules.value
  const j = index + dir
  if (j < 0 || j >= list.length) return
  const a = list[index], b = list[j]
  try {
    await cellStyleApi.update(props.reportId, a.id!, { ...a, priority: b.priority ?? j })
    await cellStyleApi.update(props.reportId, b.id!, { ...b, priority: a.priority ?? index })
    await loadRules()
    emit('changed')
  } catch { /* */ }
}

async function removeRule(row: ReportColumnStyle) {
  try {
    await ElMessageBox.confirm(`删除规则「${conditionSummary(row)}」?`, '确认', { type: 'warning' })
  } catch { return }
  try {
    await cellStyleApi.remove(props.reportId, row.id!)
    await loadRules()
    emit('changed')
    ElMessage.success('已删除')
  } catch { /* */ }
}

function editRule(row: ReportColumnStyle) {
  editingId.value = row.id!
  editingIndex.value = rules.value.findIndex(r => r.id === row.id) + 1
  targetColumn.value = row.targetColumn
  let def: CellStyleDef = {}
  try { def = JSON.parse(row.styleJson) } catch { /* */ }
  if (mode.value === 'expr' || true) {
    mode.value = 'expr'
    exprColor.value = def.color || '#f56c6c'
    exprBg.value = def.background || null
    exprBold.value = !!def.bold
    // AST → 可编辑文本 (回显已有规则)
    try {
      exprText.value = astToText(JSON.parse(row.conditionJson))
      validateState.value = 'ok'
      validateMsg.value = ''
    } catch { exprText.value = row.conditionJson }
  }
}

// ===== 7.2 分档 =====
interface Band { high: number | null; color: string | null; background: string | null; bold: boolean }
const bands = ref<Band[]>([{ high: 1000, color: '#67c23a', background: null, bold: false }])
const bandError = ref('')

function addBand() {
  const last = bands.value[bands.value.length - 1]
  bands.value.push({ high: last?.high != null ? Number(last.high) * 5 : null, color: '#409eff', background: null, bold: false })
}

const bandsValid = computed(() =>
  targetColumn.value && bands.value.length > 0 &&
  bands.value.every((b, i) => i === 0 || (b.high != null && bands.value[i - 1].high != null
    ? b.high > bands.value[i - 1].high! : b.high != null || bands.value[i - 1].high == null)))

async function saveBands() {
  bandError.value = ''
  saving.value = true
  try {
    // 逐档编译: 第 i 档 [prevHigh, high) —— low 取上一档 high
    let prevHigh: number | null = null
    const created: number[] = []
    for (const b of bands.value) {
      const v: any = { mode: 'band', field: targetColumn.value,
        low: prevHigh != null ? String(prevHigh) : undefined,
        high: b.high != null ? String(b.high) : undefined }
      const resp: any = await cellStyleApi.validate(props.reportId, v) // 失败由拦截器提示
      const ast = resp.data.ast
      const style = JSON.stringify({ color: b.color || undefined, background: b.background || undefined, bold: b.bold } as CellStyleDef)
      if (editingId.value) {
        const exist = rules.value.find(r => r.id === editingId.value)
        if (exist) await cellStyleApi.update(props.reportId, exist.id!, { ...exist, targetColumn: targetColumn.value, conditionJson: ast, styleJson: style, priority: created.length })
        editingId.value = null
        break // 编辑态只更新单条
      } else {
        const cr: any = await cellStyleApi.create(props.reportId,
          { targetColumn: targetColumn.value, conditionJson: ast, styleJson: style })
        created.push(cr.data.id)
      }
      prevHigh = b.high
    }
    await loadRules()
    resetForms()
    emit('changed')
    ElMessage.success('分档规则已保存')
  } catch (e: any) {
    bandError.value = e?.message || '保存失败'
  } finally { saving.value = false }
}

// ===== 7.3 表达式 =====
const exprText = ref('')
const insertField = ref<string | ''>('')
const exprColor = ref<string | null>('#f56c6c')
const exprBg = ref<string | null>(null)
const exprBold = ref(false)
const validateState = ref<'idle' | 'pending' | 'ok' | 'error'>('idle')
const validateMsg = ref('')
let validatedText = ''
let validateTimer: ReturnType<typeof setTimeout> | null = null
const textareaRef = ref<any>(null)

function scheduleValidate() {
  validateState.value = 'idle'
  if (validateTimer) clearTimeout(validateTimer)
  validateTimer = setTimeout(doValidate, 400)
}

async function doValidate() {
  const text = exprText.value.trim()
  if (!text) { validateState.value = 'idle'; return }
  validateState.value = 'pending'
  try {
    const resp: any = await cellStyleApi.validate(props.reportId, { mode: 'expr', text })
    validatedText = text
    validateState.value = 'ok'
    validateMsg.value = ''
    return resp.data.ast
  } catch (e: any) {
    // 双路径归一: HTTP200 路径 reject 的是 body 本身({code:number,...});
    // BizException 走 HTTP 500 (全站约定) → axios err (其 code 是字符串, 需排除) → body 在 err.response.data
    const isBody = e && typeof e === 'object' && typeof e.code === 'number' && 'message' in e
    const payload = isBody ? e : e?.response?.data
    validateState.value = 'error'
    validateMsg.value = payload?.message || e?.message || '语法错误'
    const pos = payload?.data?.position
    if (typeof pos === 'number' && pos >= 0) validateMsg.value += `（出错位置 ${pos}）`
    throw e
  }
}

function insertFieldAtCursor(val: string | '') {
  if (!val) return
  exprText.value = exprText.value + (exprText.value && !exprText.value.endsWith(' ') ? ' ' : '') + val
  insertField.value = ''
  scheduleValidate()
}

async function saveExpr() {
  saving.value = true
  try {
    let ast: string
    if (validatedText === exprText.value.trim()) {
      // 已校验通过的文本 → 重新取 ast (validate 返回)
      const resp: any = await cellStyleApi.validate(props.reportId, { mode: 'expr', text: exprText.value.trim() })
      ast = resp.data.ast
    } else {
      ast = await doValidate()
    }
    const style = JSON.stringify({ color: exprColor.value || undefined, background: exprBg.value || undefined, bold: exprBold.value } as CellStyleDef)
    if (editingId.value) {
      await cellStyleApi.update(props.reportId, editingId.value, {
        targetColumn: targetColumn.value, conditionJson: ast, styleJson: style
      } as ReportColumnStyle)
      ElMessage.success('规则已更新')
    } else {
      await cellStyleApi.create(props.reportId, {
        targetColumn: targetColumn.value, conditionJson: ast, styleJson: style
      })
      ElMessage.success('规则已保存')
    }
    await loadRules()
    resetForms()
    emit('changed')
  } catch { /* 校验错误已展示 */ } finally { saving.value = false }
}

// ===== 试算 =====
const previewResult = ref<CellStylePreviewResult | null>(null)
const previewColumns = computed(() => props.columns.map(c => c.key))
const previewRows = computed(() => {
  if (!previewResult.value) return []
  const cells = previewResult.value.cellStyles || {}
  return props.sampleRows.map((row, i) => {
    const vals: Record<string, any> = {}
    props.columns.forEach((c, ci) => { vals[c.key] = row[ci] })
    let hit: number | undefined
    for (const hits of Object.values(cells)) {
      const found = hits.find(h => h[0] === i)
      if (found) { hit = found[1]; break }
    }
    return { __row: i + 1, __vals: vals, __hit: hit }
  })
})

function styleOfDef(defIdx: number): Record<string, string> {
  const def = previewResult.value?.styleDefs?.[defIdx]
  return def ? styleOf(def) : {}
}

async function runPreview() {
  try {
    const resp: any = await cellStyleApi.preview(props.reportId, {
      columns: props.columns.map(c => c.key),
      rows: props.sampleRows,
      rules: [{
        targetColumn: targetColumn.value,
        conditionJson: (await ensureAst()),
        styleJson: JSON.stringify({ color: exprColor.value || undefined, background: exprBg.value || undefined, bold: exprBold.value }),
        enabled: true
      }]
    })
    previewResult.value = resp.data
    if (!resp.data.cellStyles || Object.keys(resp.data.cellStyles).length === 0) {
      ElMessage.info('样本行均未命中')
    }
  } catch { /* */ }
}

async function ensureAst(): Promise<string> {
  const resp: any = await cellStyleApi.validate(props.reportId, { mode: 'expr', text: exprText.value.trim() })
  return resp.data.ast
}

function resetForms() {
  exprText.value = ''
  validateState.value = 'idle'
  validateMsg.value = ''
  validatedText = ''
  previewResult.value = null
  targetColumn.value = ''
  editingId.value = null
  bands.value = [{ high: 1000, color: '#67c23a', background: null, bold: false }]
  bandError.value = ''
}

watch(() => props.modelValue, v => { if (!v) resetForms() })

// ===== AST → 可读文本 (编辑回显) =====
function astToText(n: any): string {
  if (n == null || typeof n !== 'object') return String(n)
  switch (n.n) {
    case 'lit': return n.v === null ? 'null' : typeof n.v === 'string' ? `'${String(n.v).replace(/'/g, "''")}'` : String(n.v)
    case 'field': return /^[a-zA-Z_][\w]*$|^[一-龥]/.test(n.f) && !/^(and|or|not|true|false|null)$/i.test(n.f) ? n.f : `"${n.f}"`
    case 'arith': return n.op === 'neg' ? `-${astToText(n.l)}` : `(${astToText(n.l)} ${n.op} ${astToText(n.r)})`
    case 'cmp': return `${astToText(n.l)} ${n.op} ${astToText(n.r)}`
    case 'logic': return `(${astToText(n.l)} ${n.op.toUpperCase()} ${astToText(n.r)})`
    case 'not': return `NOT ${astToText(n.e)}`
    case 'call': return `${n.f}(${(n.args || []).map(astToText).join(', ')})`
    default: return JSON.stringify(n)
  }
}
</script>

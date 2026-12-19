-- 社区版增量迁移 V2：报表执行历史“最近执行”查询索引
--
-- 支撑 UserFavoriteReportMapper.selectRecentReportsPage：
--   WHERE user_id = ? AND status = 'success' GROUP BY report_id ORDER BY MAX(id) DESC
-- V1 已有单列索引 (report_id)/(status)/(executed_at)，缺少按用户+状态的组合索引。
-- 本迁移只涉及 shared 表 report_execution_log，不引用任何 extended 对象。
-- 归属：shared（report_execution_log）；发布渠道：community 目录，仅社区链应用。

CREATE INDEX IF NOT EXISTS idx_exec_log_user_status_id
    ON public.report_execution_log USING btree (user_id, status, id DESC);

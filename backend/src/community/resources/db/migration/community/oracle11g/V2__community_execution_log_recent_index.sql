-- 社区版增量迁移 V2（Oracle 11g）：报表执行历史“最近执行”查询索引
--
-- 支撑 UserFavoriteReportMapper.selectRecentReportsPage：
--   WHERE user_id = ? AND status = 'success' GROUP BY report_id ORDER BY MAX(id) DESC
-- 本迁移只涉及 shared 表 REPORT_EXECUTION_LOG，不引用任何 extended 对象。
-- Oracle 侧项目约定 Flyway 关闭，按顺序用 sqlplus 手工应用本文件（见 scripts/verify-community-upgrade-ora.sh）。

CREATE INDEX "IDX_EXEC_LOG_USER_STATUS" ON "REPORT_EXECUTION_LOG" ("USER_ID", "STATUS", "ID" DESC);

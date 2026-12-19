/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.config;

import com.customreport.common.TenantAccessException;

import java.util.Locale;
import java.util.Set;

/**
 * 主库租户表策略。
 *
 * <p>业务表必须在 allowlist 中；系统表和演示表明确豁免。未登记表名 fail closed，
 * 防止新增业务表时因忘记配置而静默跨租户访问。</p>
 */
public final class TenantTablePolicy {

    public static final Set<String> BUSINESS_TABLES = Set.of(
        "ai_assistant_log", "ai_model_config", "audit_log", "composite_report_item",
        "dashboard_share", "datasource", "dc_approval_binding", "dc_field", "dc_field_option",
        "dc_form_layout", "dc_metadata_revision", "dc_operation_audit",
        "dc_collection_setting", "dc_collection_entry", "dc_publish_attempt", "dc_submission", "dc_submission_detail",
        "dc_submission_detail_value", "dc_submission_history",
        "dc_submission_value", "dc_submission_version", "dc_task", "dc_table_registry",
        "dc_field_unique_lock", "dc_template", "dc_template_version", "dc_validation_rule", "dynamic_dict", "embed_token",
        "embed_usage_token", "export_task", "integration_app", "print_template",
        "dc_data_asset", "dc_data_asset_field",
        "dc_version_migration", "dc_migration_review",
        "report_alert_rule", "report_category", "report_chart_config",
        "report_column_dict", "report_column_mask", "report_column_style",
        "report_dashboard", "report_dashboard_filter", "report_dashboard_widget",
        "report_data_scope_rule", "report_dataset", "report_dataset_field",
        "report_dataset_permission", "report_definition", "report_designer_template",
        "report_excel_template", "report_execution_log", "report_header_config",
        "report_lineage", "report_metric", "report_param", "report_publish_log",
        "report_schedule", "report_schedule_log", "report_screen", "report_screen_share",
        "report_screen_version", "report_subscription",
        "report_version", "sys_admin_guard_lock", "sys_department", "sys_dict", "leave_request",
        "sys_dict_type", "sys_identity_binding", "sys_identity_group",
        "sys_identity_group_member", "sys_identity_login_state",
        "sys_identity_managed_role",
        "sys_identity_provider", "sys_identity_role_mapping", "sys_message",
        "sys_role", "sys_role_category", "sys_role_report", "sys_scim_token",
        "sys_user", "sys_user_role", "user_favorite_report",
        "approval_definition", "approval_definition_version", "approval_node",
        "approval_instance", "approval_task", "approval_history"
    );

    public static final Set<String> SYSTEM_TABLES = Set.of(
        "sys_menu", "sys_tenant", "sys_tenant_plan", "sys_tenant_plan_feature",
        "sys_tenant_plan_quota", "sys_tenant_subscription", "sys_tenant_quota",
        "sys_tenant_ledger", "sys_tenant_operation_log",
        "flyway_schema_history", "license_quota_lock",
        "sql_executor_test", "demo_low_insurance", "demo_temp_relief",
        "demo_poverty_monitor"
    );

    private TenantTablePolicy() {
    }

    public static String normalize(String tableName) {
        if (tableName == null) {
            throw new TenantAccessException("无法识别 SQL 表名，拒绝访问业务数据");
        }
        String normalized = tableName.trim().toLowerCase(Locale.ROOT);
        int dot = normalized.lastIndexOf('.');
        if (dot >= 0) {
            normalized = normalized.substring(dot + 1);
        }
        return normalized.replace("\"", "").replace("`", "");
    }

    public static boolean isSystemTable(String tableName) {
        return SYSTEM_TABLES.contains(normalize(tableName));
    }

    public static boolean isBusinessTable(String tableName) {
        return BUSINESS_TABLES.contains(normalize(tableName));
    }

    /**
     * 对无法识别的主库表直接拒绝，避免通过新表绕开租户策略。
     */
    public static void requireKnown(String tableName) {
        String normalized = normalize(tableName);
        if (!BUSINESS_TABLES.contains(normalized) && !SYSTEM_TABLES.contains(normalized)) {
            throw new TenantAccessException("未登记租户策略的表: " + normalized);
        }
    }
}

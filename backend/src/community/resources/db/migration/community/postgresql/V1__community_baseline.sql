--
-- PostgreSQL database dump
--


-- Dumped from database version 16.15
-- Dumped by pg_dump version 16.15

SET statement_timeout = 0;
SET lock_timeout = 0;
SET idle_in_transaction_session_timeout = 0;
SET client_encoding = 'UTF8';
SET standard_conforming_strings = on;
SELECT pg_catalog.set_config('search_path', '', false);
SET check_function_bodies = false;
SET xmloption = content;
SET client_min_messages = warning;
SET row_security = off;

--
-- Name: pgcrypto; Type: EXTENSION; Schema: -; Owner: -
--



--
-- Name: EXTENSION pgcrypto; Type: COMMENT; Schema: -; Owner: -
--



SET default_tablespace = '';

SET default_table_access_method = heap;

--
-- Name: audit_log; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.audit_log (
    id bigint NOT NULL,
    user_id bigint,
    username character varying(50),
    action character varying(50) NOT NULL,
    resource_type character varying(50),
    resource_id bigint,
    resource_name character varying(200),
    ip character varying(50),
    user_agent character varying(500),
    request_payload jsonb,
    status smallint,
    error_message text,
    duration_ms integer,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    tenant_id bigint DEFAULT 1 NOT NULL
);


--
-- Name: audit_log_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.audit_log_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: audit_log_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.audit_log_id_seq OWNED BY public.audit_log.id;


--
-- Name: composite_report_item; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.composite_report_item (
    id bigint NOT NULL,
    composite_report_id bigint NOT NULL,
    sub_report_id bigint NOT NULL,
    sort_order integer DEFAULT 0 NOT NULL,
    tenant_id bigint DEFAULT 1 NOT NULL
);


--
-- Name: composite_report_item_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.composite_report_item_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: composite_report_item_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.composite_report_item_id_seq OWNED BY public.composite_report_item.id;


--
-- Name: dashboard_share; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.dashboard_share (
    id bigint NOT NULL,
    dashboard_id bigint NOT NULL,
    share_type character varying(10) DEFAULT 'user'::character varying NOT NULL,
    share_to_id bigint NOT NULL,
    permission character varying(10) DEFAULT 'view'::character varying NOT NULL,
    created_at timestamp without time zone DEFAULT CURRENT_TIMESTAMP,
    tenant_id bigint DEFAULT 1 NOT NULL
);


--
-- Name: TABLE dashboard_share; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.dashboard_share IS 'Dashboard 分享记录';


--
-- Name: COLUMN dashboard_share.share_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.dashboard_share.share_type IS '分享目标类型: user=用户, role=角色';


--
-- Name: COLUMN dashboard_share.permission; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.dashboard_share.permission IS '权限: view（只读查看）';


--
-- Name: dashboard_share_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.dashboard_share_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: dashboard_share_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.dashboard_share_id_seq OWNED BY public.dashboard_share.id;


--
-- Name: datasource; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.datasource (
    id bigint NOT NULL,
    name character varying(100) NOT NULL,
    db_type character varying(20) NOT NULL,
    jdbc_url character varying(500) NOT NULL,
    username character varying(100) NOT NULL,
    password_enc character varying(200) NOT NULL,
    driver_class character varying(100),
    max_pool_size integer DEFAULT 10 NOT NULL,
    test_query character varying(200),
    status smallint DEFAULT 1 NOT NULL,
    remark character varying(500),
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    updated_at timestamp without time zone DEFAULT now() NOT NULL,
    tenant_id bigint DEFAULT 1 NOT NULL
);


--
-- Name: datasource_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.datasource_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: datasource_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.datasource_id_seq OWNED BY public.datasource.id;


--
-- Name: dynamic_dict; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.dynamic_dict (
    id bigint NOT NULL,
    code character varying(50) NOT NULL,
    name character varying(100) NOT NULL,
    source_type character varying(10) DEFAULT 'sql'::character varying NOT NULL,
    datasource_id bigint,
    sql_template text,
    manual_options jsonb,
    cache_seconds integer DEFAULT 300 NOT NULL,
    remote_search boolean DEFAULT false NOT NULL,
    keyword_param character varying(50) DEFAULT 'keyword'::character varying NOT NULL,
    tree_mode boolean DEFAULT false NOT NULL,
    tree_id_col character varying(50) DEFAULT 'id'::character varying NOT NULL,
    tree_parent_col character varying(50) DEFAULT 'parent_id'::character varying NOT NULL,
    tree_label_col character varying(50) DEFAULT 'name'::character varying NOT NULL,
    tree_root_value character varying(50) DEFAULT '0'::character varying NOT NULL,
    lazy_threshold integer DEFAULT 500 NOT NULL,
    status integer DEFAULT 1 NOT NULL,
    remark text,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    updated_at timestamp without time zone DEFAULT now() NOT NULL,
    cascader_mode boolean DEFAULT false NOT NULL,
    api_url text,
    label_api_url text,
    tenant_id bigint DEFAULT 1 NOT NULL
);


--
-- Name: TABLE dynamic_dict; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.dynamic_dict IS '动态字典: 下拉框数据源管理';


--
-- Name: COLUMN dynamic_dict.code; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.dynamic_dict.code IS '字典编码 (报表参数 dict_code 引用此值)';


--
-- Name: COLUMN dynamic_dict.source_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.dynamic_dict.source_type IS 'sql / manual';


--
-- Name: COLUMN dynamic_dict.sql_template; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.dynamic_dict.sql_template IS 'SQL 模板, 支持 user.xxx 和 keyword 占位符';


--
-- Name: COLUMN dynamic_dict.manual_options; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.dynamic_dict.manual_options IS '手动配置选项 JSON: [{"value":"x","label":"y"}]';


--
-- Name: COLUMN dynamic_dict.cache_seconds; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.dynamic_dict.cache_seconds IS '缓存秒数 (0=不缓存)';


--
-- Name: COLUMN dynamic_dict.remote_search; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.dynamic_dict.remote_search IS '是否远程搜索 (前端输入关键字才查)';


--
-- Name: COLUMN dynamic_dict.keyword_param; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.dynamic_dict.keyword_param IS '远程搜索时 SQL 中关键字变量名 (默认 keyword)';


--
-- Name: COLUMN dynamic_dict.tree_mode; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.dynamic_dict.tree_mode IS '是否树形 (级联下拉)';


--
-- Name: COLUMN dynamic_dict.lazy_threshold; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.dynamic_dict.lazy_threshold IS '懒加载阈值: 超过此数走懒加载, 0=始终全量';


--
-- Name: COLUMN dynamic_dict.cascader_mode; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.dynamic_dict.cascader_mode IS '级联模式: true=el-cascader (按需懒加载), false=el-select 或 el-tree-select';


--
-- Name: COLUMN dynamic_dict.api_url; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.dynamic_dict.api_url IS 'API URL 模板 (source_type=api 时生效), 相对路径或绝对URL, 支持变量替换';


--
-- Name: COLUMN dynamic_dict.label_api_url; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.dynamic_dict.label_api_url IS '标签查询 API URL (API模式专用), 传 value 参数, 返回 {value,label,fullPath}';


--
-- Name: dynamic_dict_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.dynamic_dict_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: dynamic_dict_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.dynamic_dict_id_seq OWNED BY public.dynamic_dict.id;


--
-- Name: export_task; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.export_task (
    id bigint NOT NULL,
    report_id bigint NOT NULL,
    report_name character varying(200),
    user_id bigint,
    username character varying(100),
    format character varying(10) DEFAULT 'xlsx'::character varying NOT NULL,
    params jsonb,
    status character varying(20) DEFAULT 'pending'::character varying NOT NULL,
    row_count integer,
    file_name character varying(300),
    file_path character varying(500),
    file_size bigint,
    error_msg text,
    progress integer DEFAULT 0 NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    finished_at timestamp without time zone,
    param_hash character varying(32),
    header_config jsonb,
    tenant_id bigint DEFAULT 1 NOT NULL
);


--
-- Name: COLUMN export_task.format; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.export_task.format IS 'xlsx / pdf';


--
-- Name: COLUMN export_task.status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.export_task.status IS 'pending / running / success / failed';


--
-- Name: COLUMN export_task.progress; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.export_task.progress IS '0-100 百分比';


--
-- Name: COLUMN export_task.param_hash; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.export_task.param_hash IS '参数 MD5 哈希，用于导出去重';


--
-- Name: COLUMN export_task.header_config; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.export_task.header_config IS '前端表头配置 JSON: {nodes:[{columnName,label,parentLabel}]}';


--
-- Name: export_task_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.export_task_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: export_task_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.export_task_id_seq OWNED BY public.export_task.id;


--
-- Name: license_quota_lock; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.license_quota_lock (
    quota_key character varying(64) NOT NULL,
    updated_at timestamp without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL
);


--
-- Name: report_category; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.report_category (
    id bigint NOT NULL,
    parent_id bigint DEFAULT 0 NOT NULL,
    name character varying(100) NOT NULL,
    sort_order integer DEFAULT 0 NOT NULL,
    creator_id bigint,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    tenant_id bigint DEFAULT 1 NOT NULL
);


--
-- Name: report_category_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.report_category_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: report_category_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.report_category_id_seq OWNED BY public.report_category.id;


--
-- Name: report_chart_config; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.report_chart_config (
    id bigint NOT NULL,
    report_id bigint NOT NULL,
    name character varying(100) NOT NULL,
    chart_type character varying(20) NOT NULL,
    x_column character varying(100),
    y_columns text,
    series_column character varying(100),
    stack boolean DEFAULT false,
    smooth boolean DEFAULT false,
    extra_config text,
    sort_order integer DEFAULT 0,
    creator_id bigint,
    created_at timestamp without time zone DEFAULT now(),
    updated_at timestamp without time zone DEFAULT now(),
    aggregation character varying(10) DEFAULT 'count'::character varying,
    tenant_id bigint DEFAULT 1 NOT NULL
);


--
-- Name: TABLE report_chart_config; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.report_chart_config IS '报表图表配置（ECharts 可视化）';


--
-- Name: COLUMN report_chart_config.chart_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_chart_config.chart_type IS '图表类型: bar=柱状图, line=折线图, area=面积图, pie=饼图, scatter=散点图';


--
-- Name: COLUMN report_chart_config.x_column; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_chart_config.x_column IS 'X 轴字段名（pie 图为分类名称字段）';


--
-- Name: COLUMN report_chart_config.y_columns; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_chart_config.y_columns IS 'Y 轴字段名 JSON 数组（pie 图为数值字段，单个）';


--
-- Name: COLUMN report_chart_config.series_column; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_chart_config.series_column IS '系列分组字段：相同 x 值按此字段聚合为多个系列';


--
-- Name: COLUMN report_chart_config.stack; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_chart_config.stack IS '是否堆叠（柱状图/折线图）';


--
-- Name: COLUMN report_chart_config.smooth; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_chart_config.smooth IS '折线是否平滑';


--
-- Name: COLUMN report_chart_config.extra_config; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_chart_config.extra_config IS '额外配置 JSON，如 {colors:[...], title:...}';


--
-- Name: COLUMN report_chart_config.aggregation; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_chart_config.aggregation IS '聚合方式: count=计数, sum=求和, avg=平均, max=最大, min=最小';


--
-- Name: report_chart_config_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.report_chart_config_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: report_chart_config_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.report_chart_config_id_seq OWNED BY public.report_chart_config.id;


--
-- Name: report_column_dict; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.report_column_dict (
    id bigint NOT NULL,
    report_id bigint NOT NULL,
    column_name character varying(100) NOT NULL,
    dict_code character varying(50),
    date_format character varying(50),
    sort_order integer DEFAULT 0,
    tenant_id bigint DEFAULT 1 NOT NULL
);


--
-- Name: TABLE report_column_dict; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.report_column_dict IS '报表结果列转换配置（字典映射 + 日期格式化）';


--
-- Name: COLUMN report_column_dict.dict_code; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_column_dict.dict_code IS '动态字典编码：结果值通过 getLabelByValue 转换为显示文本';


--
-- Name: COLUMN report_column_dict.date_format; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_column_dict.date_format IS '日期格式化模板，为空则不转换';


--
-- Name: report_column_dict_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.report_column_dict_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: report_column_dict_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.report_column_dict_id_seq OWNED BY public.report_column_dict.id;


--
-- Name: report_column_style; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.report_column_style (
    id bigint NOT NULL,
    report_id bigint NOT NULL,
    target_column character varying(200) NOT NULL,
    condition_json text NOT NULL,
    priority integer DEFAULT 0 NOT NULL,
    style_json text NOT NULL,
    enabled boolean DEFAULT true NOT NULL,
    dict_code character varying(50),
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    updated_at timestamp without time zone DEFAULT now() NOT NULL,
    tenant_id bigint DEFAULT 1 NOT NULL
);


--
-- Name: TABLE report_column_style; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.report_column_style IS '报表条件样式规则(单元格着色)';


--
-- Name: COLUMN report_column_style.target_column; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_column_style.target_column IS '目标结果列 key(与执行结果列名一致)';


--
-- Name: COLUMN report_column_style.condition_json; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_column_style.condition_json IS '条件 AST JSON(保存时解析, 求值期直接执行)';


--
-- Name: COLUMN report_column_style.priority; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_column_style.priority IS '求值顺序, 小者先, 首命中生效';


--
-- Name: COLUMN report_column_style.style_json; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_column_style.style_json IS '样式定义 JSON: {color, background, bold}';


--
-- Name: COLUMN report_column_style.enabled; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_column_style.enabled IS '启用开关';


--
-- Name: COLUMN report_column_style.dict_code; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_column_style.dict_code IS '预留: 字典级颜色复用(本期不做)';


--
-- Name: report_column_style_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.report_column_style_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: report_column_style_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.report_column_style_id_seq OWNED BY public.report_column_style.id;


--
-- Name: report_dashboard; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.report_dashboard (
    id bigint NOT NULL,
    name character varying(100) NOT NULL,
    code character varying(100) NOT NULL,
    description character varying(500),
    owner_id bigint,
    category_id bigint,
    status smallint DEFAULT 1 NOT NULL,
    version_no integer DEFAULT 1 NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    updated_at timestamp without time zone DEFAULT now() NOT NULL,
    tenant_id bigint DEFAULT 1 NOT NULL
);


--
-- Name: TABLE report_dashboard; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.report_dashboard IS '报表 Dashboard 看板';


--
-- Name: report_dashboard_filter; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.report_dashboard_filter (
    id bigint NOT NULL,
    dashboard_id bigint NOT NULL,
    field_name character varying(100) NOT NULL,
    filter_type character varying(30) NOT NULL,
    default_value jsonb,
    required boolean DEFAULT false NOT NULL,
    config_json jsonb,
    sort_order integer DEFAULT 0 NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    updated_at timestamp without time zone DEFAULT now() NOT NULL,
    tenant_id bigint DEFAULT 1 NOT NULL
);


--
-- Name: TABLE report_dashboard_filter; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.report_dashboard_filter IS 'Dashboard 公共筛选器';


--
-- Name: report_dashboard_filter_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.report_dashboard_filter_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: report_dashboard_filter_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.report_dashboard_filter_id_seq OWNED BY public.report_dashboard_filter.id;


--
-- Name: report_dashboard_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.report_dashboard_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: report_dashboard_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.report_dashboard_id_seq OWNED BY public.report_dashboard.id;


--
-- Name: report_dashboard_widget; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.report_dashboard_widget (
    id bigint NOT NULL,
    dashboard_id bigint NOT NULL,
    widget_type character varying(20) NOT NULL,
    report_id bigint,
    chart_config_id bigint,
    title character varying(200),
    grid_x integer DEFAULT 0 NOT NULL,
    grid_y integer DEFAULT 0 NOT NULL,
    grid_w integer DEFAULT 4 NOT NULL,
    grid_h integer DEFAULT 3 NOT NULL,
    sort_order integer DEFAULT 0 NOT NULL,
    config_json jsonb,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    updated_at timestamp without time zone DEFAULT now() NOT NULL,
    tenant_id bigint DEFAULT 1 NOT NULL,
    CONSTRAINT ck_dashboard_widget_reference CHECK (((report_id IS NOT NULL) OR (chart_config_id IS NOT NULL))),
    CONSTRAINT report_dashboard_widget_grid_h_check CHECK ((grid_h > 0)),
    CONSTRAINT report_dashboard_widget_grid_w_check CHECK ((grid_w > 0)),
    CONSTRAINT report_dashboard_widget_grid_x_check CHECK ((grid_x >= 0)),
    CONSTRAINT report_dashboard_widget_grid_y_check CHECK ((grid_y >= 0)),
    CONSTRAINT report_dashboard_widget_widget_type_check CHECK (((widget_type)::text = ANY ((ARRAY['table'::character varying, 'metric'::character varying, 'bar'::character varying, 'line'::character varying, 'pie'::character varying])::text[])))
);


--
-- Name: TABLE report_dashboard_widget; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.report_dashboard_widget IS 'Dashboard 组件布局及报表/图表引用';


--
-- Name: report_dashboard_widget_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.report_dashboard_widget_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: report_dashboard_widget_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.report_dashboard_widget_id_seq OWNED BY public.report_dashboard_widget.id;


--
-- Name: report_data_scope_rule; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.report_data_scope_rule (
    id bigint NOT NULL,
    dataset_id bigint NOT NULL,
    field_name character varying(100) NOT NULL,
    operator character varying(10) DEFAULT '='::character varying NOT NULL,
    value_expr character varying(200) NOT NULL,
    description character varying(500),
    created_at timestamp without time zone DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamp without time zone,
    role_id bigint,
    logic_op character varying(3) DEFAULT 'AND'::character varying NOT NULL,
    tenant_id bigint DEFAULT 1 NOT NULL
);


--
-- Name: TABLE report_data_scope_rule; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.report_data_scope_rule IS '行级数据权限规则';


--
-- Name: COLUMN report_data_scope_rule.field_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_data_scope_rule.field_name IS '数据集字段名';


--
-- Name: COLUMN report_data_scope_rule.operator; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_data_scope_rule.operator IS '操作符: = (等于), IN (IN列表), LIKE (模糊匹配)';


--
-- Name: COLUMN report_data_scope_rule.value_expr; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_data_scope_rule.value_expr IS '取值表达式: #{userId}, #{deptId}, #{roleCode} 或固定值';


--
-- Name: COLUMN report_data_scope_rule.description; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_data_scope_rule.description IS '规则说明';


--
-- Name: COLUMN report_data_scope_rule.role_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_data_scope_rule.role_id IS '绑定的角色 ID，NULL 表示对所有角色生效';


--
-- Name: COLUMN report_data_scope_rule.logic_op; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_data_scope_rule.logic_op IS '与上一条规则之间的逻辑连接符: AND (默认) 或 OR';


--
-- Name: report_data_scope_rule_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.report_data_scope_rule_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: report_data_scope_rule_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.report_data_scope_rule_id_seq OWNED BY public.report_data_scope_rule.id;


--
-- Name: report_dataset; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.report_dataset (
    id bigint NOT NULL,
    name character varying(100) NOT NULL,
    code character varying(100) NOT NULL,
    datasource_id bigint NOT NULL,
    sql_template text NOT NULL,
    description character varying(500),
    owner_id bigint,
    status smallint DEFAULT 1 NOT NULL,
    version_no integer DEFAULT 1 NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    updated_at timestamp without time zone DEFAULT now() NOT NULL,
    tenant_id bigint DEFAULT 1 NOT NULL,
    source_type character varying(32),
    source_key character varying(100)
);


--
-- Name: TABLE report_dataset; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.report_dataset IS '可复用查询数据集定义';


--
-- Name: COLUMN report_dataset.source_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_dataset.source_type IS '受控数据源类型：DATA_COLLECTION_ASSET 表示采集资产，用户不得修改';


--
-- Name: COLUMN report_dataset.source_key; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_dataset.source_key IS '受控数据源业务键，例如采集资产编码';


--
-- Name: report_dataset_field; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.report_dataset_field (
    id bigint NOT NULL,
    dataset_id bigint NOT NULL,
    field_name character varying(100) NOT NULL,
    field_label character varying(200),
    field_type character varying(30) DEFAULT 'string'::character varying NOT NULL,
    is_dimension boolean DEFAULT false NOT NULL,
    is_measure boolean DEFAULT false NOT NULL,
    is_filterable boolean DEFAULT true NOT NULL,
    mask_rule character varying(50),
    sort_order integer DEFAULT 0 NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    updated_at timestamp without time zone DEFAULT now() NOT NULL,
    tenant_id bigint DEFAULT 1 NOT NULL
);


--
-- Name: TABLE report_dataset_field; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.report_dataset_field IS 'Dataset 字段语义与展示元数据';


--
-- Name: report_dataset_field_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.report_dataset_field_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: report_dataset_field_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.report_dataset_field_id_seq OWNED BY public.report_dataset_field.id;


--
-- Name: report_dataset_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.report_dataset_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: report_dataset_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.report_dataset_id_seq OWNED BY public.report_dataset.id;


--
-- Name: report_dataset_permission; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.report_dataset_permission (
    dataset_id bigint NOT NULL,
    role_id bigint NOT NULL,
    permission_type character varying(30) DEFAULT 'view'::character varying NOT NULL,
    tenant_id bigint DEFAULT 1 NOT NULL
);


--
-- Name: TABLE report_dataset_permission; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.report_dataset_permission IS 'Dataset 角色访问权限预留';


--
-- Name: report_definition; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.report_definition (
    id bigint NOT NULL,
    category_id bigint,
    datasource_id bigint,
    code character varying(50),
    name character varying(100) NOT NULL,
    description character varying(500),
    is_composite boolean DEFAULT false NOT NULL,
    sql_template text,
    status smallint DEFAULT 1 NOT NULL,
    creator_id bigint,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    updated_at timestamp without time zone DEFAULT now() NOT NULL,
    dataset_id bigint,
    metric_ids text,
    tenant_id bigint DEFAULT 1 NOT NULL
);


--
-- Name: report_definition_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.report_definition_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: report_definition_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.report_definition_id_seq OWNED BY public.report_definition.id;


--
-- Name: report_execution_log; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.report_execution_log (
    id bigint NOT NULL,
    report_id bigint NOT NULL,
    report_name character varying(200),
    user_id bigint,
    username character varying(100),
    trigger_type character varying(20) DEFAULT 'manual'::character varying NOT NULL,
    params jsonb,
    sql_template text,
    row_count integer,
    duration_ms integer,
    status character varying(20) NOT NULL,
    error_msg text,
    ip character varying(50),
    executed_at timestamp without time zone DEFAULT now() NOT NULL,
    tenant_id bigint DEFAULT 1 NOT NULL
);


--
-- Name: TABLE report_execution_log; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.report_execution_log IS '报表执行历史 (手动执行)';


--
-- Name: COLUMN report_execution_log.trigger_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_execution_log.trigger_type IS 'manual / schedule / open_api';


--
-- Name: COLUMN report_execution_log.status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_execution_log.status IS 'success / failed';


--
-- Name: report_execution_log_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.report_execution_log_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: report_execution_log_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.report_execution_log_id_seq OWNED BY public.report_execution_log.id;


--
-- Name: report_header_config; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.report_header_config (
    id bigint NOT NULL,
    report_id bigint NOT NULL,
    column_name character varying(100) NOT NULL,
    display_label character varying(100),
    group_name character varying(100),
    parent_group_name character varying(100),
    is_visible boolean DEFAULT true,
    sort_order integer DEFAULT 0,
    creator_id bigint,
    created_at timestamp without time zone DEFAULT now(),
    updated_at timestamp without time zone DEFAULT now(),
    tenant_id bigint DEFAULT 1 NOT NULL
);


--
-- Name: TABLE report_header_config; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.report_header_config IS '报表表头配置（多级分组 + 字段显示隐藏）';


--
-- Name: COLUMN report_header_config.column_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_header_config.column_name IS 'SQL 结果列名';


--
-- Name: COLUMN report_header_config.display_label; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_header_config.display_label IS '自定义显示名称，为空则使用原始列名';


--
-- Name: COLUMN report_header_config.group_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_header_config.group_name IS '分组名称，为空表示不分组';


--
-- Name: COLUMN report_header_config.parent_group_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_header_config.parent_group_name IS '父级分组名称，支持多级嵌套';


--
-- Name: COLUMN report_header_config.is_visible; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_header_config.is_visible IS '是否显示：true=显示，false=隐藏';


--
-- Name: COLUMN report_header_config.sort_order; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_header_config.sort_order IS '排序顺序，值越小越靠前';


--
-- Name: report_header_config_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.report_header_config_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: report_header_config_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.report_header_config_id_seq OWNED BY public.report_header_config.id;


--
-- Name: report_metric; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.report_metric (
    id bigint NOT NULL,
    dataset_id bigint NOT NULL,
    name character varying(100) NOT NULL,
    code character varying(100) NOT NULL,
    expression character varying(500) NOT NULL,
    aggregation character varying(20),
    format_pattern character varying(100),
    description character varying(500),
    owner_id bigint,
    status smallint DEFAULT 1 NOT NULL,
    version_no integer DEFAULT 1 NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    updated_at timestamp without time zone DEFAULT now() NOT NULL,
    tenant_id bigint DEFAULT 1 NOT NULL
);


--
-- Name: TABLE report_metric; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.report_metric IS 'Dataset 上的公共指标定义';


--
-- Name: report_metric_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.report_metric_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: report_metric_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.report_metric_id_seq OWNED BY public.report_metric.id;


--
-- Name: report_param; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.report_param (
    id bigint NOT NULL,
    report_id bigint NOT NULL,
    param_name character varying(50) NOT NULL,
    param_label character varying(50) NOT NULL,
    param_type character varying(20) NOT NULL,
    is_required boolean DEFAULT true NOT NULL,
    default_value character varying(200),
    dict_type character varying(50),
    sort_order integer DEFAULT 0 NOT NULL,
    validation_regex character varying(200),
    dict_code character varying(50),
    manual_options jsonb,
    allow_url_preset boolean DEFAULT true NOT NULL,
    url_locked boolean DEFAULT false NOT NULL,
    tenant_id bigint DEFAULT 1 NOT NULL
);


--
-- Name: COLUMN report_param.dict_code; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_param.dict_code IS '关联的动态字典编码 (为空则用 manual_options 兜底)';


--
-- Name: COLUMN report_param.manual_options; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_param.manual_options IS '手动配置的下拉选项 [{value, label}], dict_code 为空时生效';


--
-- Name: COLUMN report_param.allow_url_preset; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_param.allow_url_preset IS '是否允许被外部 (embed/POST/invokeId) 预填';


--
-- Name: COLUMN report_param.url_locked; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.report_param.url_locked IS 'URL 预填后用户不可改 (前端表单 disabled)';


--
-- Name: report_param_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.report_param_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: report_param_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.report_param_id_seq OWNED BY public.report_param.id;


--
-- Name: seq_sys_tenant; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.seq_sys_tenant
    START WITH 2
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: sys_admin_guard_lock; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sys_admin_guard_lock (
    lock_key character varying(64) NOT NULL,
    updated_at timestamp without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    tenant_id bigint DEFAULT 1 NOT NULL
);


--
-- Name: TABLE sys_admin_guard_lock; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sys_admin_guard_lock IS '跨实例管理操作保护锁';


--
-- Name: COLUMN sys_admin_guard_lock.lock_key; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_admin_guard_lock.lock_key IS 'SUPER_ADMIN_LAST_ACTIVE: 最后活跃超级管理员保护锁';


--
-- Name: sys_department; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sys_department (
    id bigint NOT NULL,
    parent_id bigint DEFAULT 0 NOT NULL,
    name character varying(100) NOT NULL,
    sort_order integer DEFAULT 0 NOT NULL,
    region_code character varying(50),
    tenant_id bigint DEFAULT 1 NOT NULL
);


--
-- Name: COLUMN sys_department.region_code; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_department.region_code IS '部门所属行政区划编码 (用于动态字典 SQL 中 user.regionCode 变量)';


--
-- Name: sys_department_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.sys_department_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: sys_department_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.sys_department_id_seq OWNED BY public.sys_department.id;


--
-- Name: sys_dict; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sys_dict (
    id bigint NOT NULL,
    type_code character varying(50) NOT NULL,
    code character varying(50) NOT NULL,
    label character varying(100) NOT NULL,
    sort_order integer DEFAULT 0 NOT NULL,
    status smallint DEFAULT 1 NOT NULL,
    tenant_id bigint DEFAULT 1 NOT NULL
);


--
-- Name: sys_dict_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.sys_dict_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: sys_dict_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.sys_dict_id_seq OWNED BY public.sys_dict.id;


--
-- Name: sys_dict_type; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sys_dict_type (
    id bigint NOT NULL,
    type_code character varying(50) NOT NULL,
    type_name character varying(100) NOT NULL,
    tenant_id bigint DEFAULT 1 NOT NULL
);


--
-- Name: sys_dict_type_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.sys_dict_type_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: sys_dict_type_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.sys_dict_type_id_seq OWNED BY public.sys_dict_type.id;


--
-- Name: sys_menu; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sys_menu (
    id bigint NOT NULL,
    parent_id bigint,
    code character varying(64) NOT NULL,
    title character varying(64) NOT NULL,
    path character varying(200),
    icon character varying(64) DEFAULT 'Menu'::character varying NOT NULL,
    category character varying(16) DEFAULT 'COMMON'::character varying NOT NULL,
    menu_type character varying(16) DEFAULT 'MENU'::character varying NOT NULL,
    feature_key character varying(64),
    required_roles character varying(1000) DEFAULT ''::character varying NOT NULL,
    platform_only boolean DEFAULT false NOT NULL,
    sort_order integer DEFAULT 0 NOT NULL,
    visible boolean DEFAULT true NOT NULL,
    enabled boolean DEFAULT true NOT NULL,
    builtin boolean DEFAULT false NOT NULL,
    locked_behavior character varying(8) DEFAULT 'LOCK'::character varying NOT NULL,
    remark character varying(200) DEFAULT ''::character varying NOT NULL,
    created_at timestamp without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at timestamp without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    CONSTRAINT ck_menu_category CHECK (((category)::text = ANY ((ARRAY['COMMON'::character varying, 'ADMIN'::character varying, 'VIP'::character varying])::text[]))),
    CONSTRAINT ck_menu_lock CHECK (((locked_behavior)::text = ANY ((ARRAY['LOCK'::character varying, 'HIDE'::character varying])::text[]))),
    CONSTRAINT ck_menu_parent CHECK ((parent_id <> id)),
    CONSTRAINT ck_menu_type CHECK (((menu_type)::text = ANY ((ARRAY['MENU'::character varying, 'DIR'::character varying])::text[])))
);


--
-- Name: sys_menu_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.sys_menu_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: sys_menu_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.sys_menu_id_seq OWNED BY public.sys_menu.id;


--
-- Name: sys_message; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sys_message (
    id bigint NOT NULL,
    user_id bigint NOT NULL,
    title character varying(200) NOT NULL,
    content text NOT NULL,
    level character varying(20) DEFAULT 'INFO'::character varying NOT NULL,
    category character varying(50) DEFAULT 'SYSTEM'::character varying NOT NULL,
    ref_type character varying(50),
    ref_id bigint,
    is_read smallint DEFAULT 0 NOT NULL,
    read_at timestamp without time zone,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    tenant_id bigint DEFAULT 1 NOT NULL
);


--
-- Name: TABLE sys_message; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sys_message IS '站内消息';


--
-- Name: COLUMN sys_message.level; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_message.level IS 'INFO/WARN/ERROR';


--
-- Name: COLUMN sys_message.category; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_message.category IS 'SYSTEM/SCHEDULE/DATASOURCE/REPORT';


--
-- Name: sys_message_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.sys_message_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: sys_message_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.sys_message_id_seq OWNED BY public.sys_message.id;


--
-- Name: sys_role; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sys_role (
    id bigint NOT NULL,
    code character varying(50) NOT NULL,
    name character varying(50) NOT NULL,
    description character varying(200),
    tenant_id bigint DEFAULT 1 NOT NULL
);


--
-- Name: sys_role_category; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sys_role_category (
    role_id bigint NOT NULL,
    category_id bigint NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    tenant_id bigint DEFAULT 1 NOT NULL
);


--
-- Name: TABLE sys_role_category; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sys_role_category IS '角色 -> 分类 授权 (M7-D)';


--
-- Name: sys_role_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.sys_role_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: sys_role_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.sys_role_id_seq OWNED BY public.sys_role.id;


--
-- Name: sys_role_report; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sys_role_report (
    role_id bigint NOT NULL,
    report_id bigint NOT NULL,
    created_at timestamp without time zone DEFAULT CURRENT_TIMESTAMP,
    tenant_id bigint DEFAULT 1 NOT NULL
);


--
-- Name: TABLE sys_role_report; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sys_role_report IS '报表级单独授权 (M7-D): 角色对单个报表的访问权限, 独立于分类授权';


--
-- Name: COLUMN sys_role_report.role_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_role_report.role_id IS '角色 ID';


--
-- Name: COLUMN sys_role_report.report_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_role_report.report_id IS '报表 ID';


--
-- Name: COLUMN sys_role_report.created_at; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_role_report.created_at IS '授权时间';


--
-- Name: sys_tenant; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sys_tenant (
    id bigint DEFAULT nextval('public.seq_sys_tenant'::regclass) NOT NULL,
    code character varying(64) NOT NULL,
    name character varying(100) NOT NULL,
    status smallint DEFAULT 1 NOT NULL,
    created_at timestamp without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    updated_at timestamp without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    lifecycle_status character varying(20) DEFAULT 'ACTIVE'::character varying NOT NULL,
    deregistered_at timestamp without time zone,
    restore_deadline timestamp without time zone,
    deregister_reason character varying(500),
    version integer DEFAULT 0 NOT NULL
);


--
-- Name: TABLE sys_tenant; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.sys_tenant IS '租户注册表；V64 仅建立隔离基础，生命周期运营能力待后续版本补齐';


--
-- Name: COLUMN sys_tenant.code; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_tenant.code IS '租户稳定编码，全局唯一';


--
-- Name: sys_user; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sys_user (
    id bigint NOT NULL,
    username character varying(50) NOT NULL,
    password_hash character varying(100) NOT NULL,
    real_name character varying(50),
    email character varying(100),
    phone character varying(20),
    dept_id bigint,
    status smallint DEFAULT 1 NOT NULL,
    last_login_at timestamp without time zone,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    updated_at timestamp without time zone DEFAULT now() NOT NULL,
    permission_version integer DEFAULT 0 NOT NULL,
    password_change_required boolean DEFAULT false NOT NULL,
    tenant_id bigint DEFAULT 1 NOT NULL,
    auth_source character varying(16) DEFAULT 'PASSWORD'::character varying NOT NULL,
    identity_provider_id bigint,
    scim_external_id character varying(255),
    CONSTRAINT ck_sys_user_auth_source CHECK (((auth_source)::text = ANY ((ARRAY['PASSWORD'::character varying, 'OIDC'::character varying, 'SCIM'::character varying])::text[])))
);


--
-- Name: COLUMN sys_user.permission_version; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_user.permission_version IS '权限版本号: 变更时+1, 用于 JWT 实时校验';


--
-- Name: COLUMN sys_user.password_change_required; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_user.password_change_required IS '为 TRUE 时仅允许查询本人信息和修改密码';


--
-- Name: COLUMN sys_user.auth_source; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_user.auth_source IS '账号认证来源：PASSWORD/OIDC/SCIM；目录账号禁止密码登录与后台重置密码';


--
-- Name: COLUMN sys_user.identity_provider_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_user.identity_provider_id IS 'SCIM 账号所属身份提供方；其他认证来源为空';


--
-- Name: COLUMN sys_user.scim_external_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.sys_user.scim_external_id IS 'SCIM externalId；仅 SCIM 账号使用';


--
-- Name: sys_user_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.sys_user_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: sys_user_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.sys_user_id_seq OWNED BY public.sys_user.id;


--
-- Name: sys_user_role; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sys_user_role (
    user_id bigint NOT NULL,
    role_id bigint NOT NULL,
    tenant_id bigint DEFAULT 1 NOT NULL
);


--
-- Name: user_favorite_report; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.user_favorite_report (
    id bigint NOT NULL,
    user_id bigint NOT NULL,
    report_id bigint NOT NULL,
    sort_order integer DEFAULT 0 NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    tenant_id bigint DEFAULT 1 NOT NULL
);


--
-- Name: TABLE user_favorite_report; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.user_favorite_report IS '用户报表收藏';


--
-- Name: COLUMN user_favorite_report.sort_order; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.user_favorite_report.sort_order IS '排序号 (越小越靠前)';


--
-- Name: user_favorite_report_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.user_favorite_report_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: user_favorite_report_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.user_favorite_report_id_seq OWNED BY public.user_favorite_report.id;


--
-- Name: audit_log id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.audit_log ALTER COLUMN id SET DEFAULT nextval('public.audit_log_id_seq'::regclass);


--
-- Name: composite_report_item id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.composite_report_item ALTER COLUMN id SET DEFAULT nextval('public.composite_report_item_id_seq'::regclass);


--
-- Name: dashboard_share id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.dashboard_share ALTER COLUMN id SET DEFAULT nextval('public.dashboard_share_id_seq'::regclass);


--
-- Name: datasource id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.datasource ALTER COLUMN id SET DEFAULT nextval('public.datasource_id_seq'::regclass);


--
-- Name: dynamic_dict id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.dynamic_dict ALTER COLUMN id SET DEFAULT nextval('public.dynamic_dict_id_seq'::regclass);


--
-- Name: export_task id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.export_task ALTER COLUMN id SET DEFAULT nextval('public.export_task_id_seq'::regclass);


--
-- Name: report_category id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_category ALTER COLUMN id SET DEFAULT nextval('public.report_category_id_seq'::regclass);


--
-- Name: report_chart_config id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_chart_config ALTER COLUMN id SET DEFAULT nextval('public.report_chart_config_id_seq'::regclass);


--
-- Name: report_column_dict id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_column_dict ALTER COLUMN id SET DEFAULT nextval('public.report_column_dict_id_seq'::regclass);


--
-- Name: report_column_style id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_column_style ALTER COLUMN id SET DEFAULT nextval('public.report_column_style_id_seq'::regclass);


--
-- Name: report_dashboard id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_dashboard ALTER COLUMN id SET DEFAULT nextval('public.report_dashboard_id_seq'::regclass);


--
-- Name: report_dashboard_filter id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_dashboard_filter ALTER COLUMN id SET DEFAULT nextval('public.report_dashboard_filter_id_seq'::regclass);


--
-- Name: report_dashboard_widget id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_dashboard_widget ALTER COLUMN id SET DEFAULT nextval('public.report_dashboard_widget_id_seq'::regclass);


--
-- Name: report_data_scope_rule id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_data_scope_rule ALTER COLUMN id SET DEFAULT nextval('public.report_data_scope_rule_id_seq'::regclass);


--
-- Name: report_dataset id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_dataset ALTER COLUMN id SET DEFAULT nextval('public.report_dataset_id_seq'::regclass);


--
-- Name: report_dataset_field id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_dataset_field ALTER COLUMN id SET DEFAULT nextval('public.report_dataset_field_id_seq'::regclass);


--
-- Name: report_definition id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_definition ALTER COLUMN id SET DEFAULT nextval('public.report_definition_id_seq'::regclass);


--
-- Name: report_execution_log id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_execution_log ALTER COLUMN id SET DEFAULT nextval('public.report_execution_log_id_seq'::regclass);


--
-- Name: report_header_config id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_header_config ALTER COLUMN id SET DEFAULT nextval('public.report_header_config_id_seq'::regclass);


--
-- Name: report_metric id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_metric ALTER COLUMN id SET DEFAULT nextval('public.report_metric_id_seq'::regclass);


--
-- Name: report_param id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_param ALTER COLUMN id SET DEFAULT nextval('public.report_param_id_seq'::regclass);


--
-- Name: sys_department id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sys_department ALTER COLUMN id SET DEFAULT nextval('public.sys_department_id_seq'::regclass);


--
-- Name: sys_dict id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sys_dict ALTER COLUMN id SET DEFAULT nextval('public.sys_dict_id_seq'::regclass);


--
-- Name: sys_dict_type id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sys_dict_type ALTER COLUMN id SET DEFAULT nextval('public.sys_dict_type_id_seq'::regclass);


--
-- Name: sys_menu id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sys_menu ALTER COLUMN id SET DEFAULT nextval('public.sys_menu_id_seq'::regclass);


--
-- Name: sys_message id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sys_message ALTER COLUMN id SET DEFAULT nextval('public.sys_message_id_seq'::regclass);


--
-- Name: sys_role id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sys_role ALTER COLUMN id SET DEFAULT nextval('public.sys_role_id_seq'::regclass);


--
-- Name: sys_user id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sys_user ALTER COLUMN id SET DEFAULT nextval('public.sys_user_id_seq'::regclass);


--
-- Name: user_favorite_report id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.user_favorite_report ALTER COLUMN id SET DEFAULT nextval('public.user_favorite_report_id_seq'::regclass);


--
-- Data for Name: audit_log; Type: TABLE DATA; Schema: public; Owner: -
--



--
-- Data for Name: composite_report_item; Type: TABLE DATA; Schema: public; Owner: -
--



--
-- Data for Name: dashboard_share; Type: TABLE DATA; Schema: public; Owner: -
--



--
-- Data for Name: datasource; Type: TABLE DATA; Schema: public; Owner: -
--



--
-- Data for Name: dynamic_dict; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.dynamic_dict (id, code, name, source_type, datasource_id, sql_template, manual_options, cache_seconds, remote_search, keyword_param, tree_mode, tree_id_col, tree_parent_col, tree_label_col, tree_root_value, lazy_threshold, status, remark, created_at, updated_at, cascader_mode, api_url, label_api_url, tenant_id) VALUES (1, 'gender', '性别', 'manual', NULL, NULL, '[{"label": "男", "value": "1"}, {"label": "女", "value": "2"}]', 300, false, 'keyword', false, 'id', 'parent_id', 'name', '0', 500, 1, NULL, '2026-12-03 13:30:59.854827', '2026-12-03 13:30:59.854827', false, NULL, NULL, 1);
INSERT INTO public.dynamic_dict (id, code, name, source_type, datasource_id, sql_template, manual_options, cache_seconds, remote_search, keyword_param, tree_mode, tree_id_col, tree_parent_col, tree_label_col, tree_root_value, lazy_threshold, status, remark, created_at, updated_at, cascader_mode, api_url, label_api_url, tenant_id) VALUES (2, 'relation', '成员关系', 'manual', NULL, NULL, '[{"label": "户主", "value": "holder"}, {"label": "配偶", "value": "spouse"}, {"label": "子女", "value": "child"}, {"label": "父母", "value": "parent"}, {"label": "其他", "value": "other"}]', 300, false, 'keyword', false, 'id', 'parent_id', 'name', '0', 500, 1, NULL, '2026-12-03 13:30:59.854827', '2026-12-03 13:30:59.854827', false, NULL, NULL, 1);


--
-- Data for Name: export_task; Type: TABLE DATA; Schema: public; Owner: -
--



--
-- Data for Name: license_quota_lock; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.license_quota_lock (quota_key, updated_at) VALUES ('users', '2026-12-03 13:31:02.490787');
INSERT INTO public.license_quota_lock (quota_key, updated_at) VALUES ('datasources', '2026-12-03 13:31:02.490787');


--
-- Data for Name: report_category; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.report_category (id, parent_id, name, sort_order, creator_id, created_at, tenant_id) VALUES (1, 0, '未分类', 0, NULL, '2026-12-03 13:30:54.83958', 1);


--
-- Data for Name: report_chart_config; Type: TABLE DATA; Schema: public; Owner: -
--



--
-- Data for Name: report_column_dict; Type: TABLE DATA; Schema: public; Owner: -
--



--
-- Data for Name: report_column_style; Type: TABLE DATA; Schema: public; Owner: -
--



--
-- Data for Name: report_dashboard; Type: TABLE DATA; Schema: public; Owner: -
--



--
-- Data for Name: report_dashboard_filter; Type: TABLE DATA; Schema: public; Owner: -
--



--
-- Data for Name: report_dashboard_widget; Type: TABLE DATA; Schema: public; Owner: -
--



--
-- Data for Name: report_data_scope_rule; Type: TABLE DATA; Schema: public; Owner: -
--



--
-- Data for Name: report_dataset; Type: TABLE DATA; Schema: public; Owner: -
--



--
-- Data for Name: report_dataset_field; Type: TABLE DATA; Schema: public; Owner: -
--



--
-- Data for Name: report_dataset_permission; Type: TABLE DATA; Schema: public; Owner: -
--



--
-- Data for Name: report_definition; Type: TABLE DATA; Schema: public; Owner: -
--



--
-- Data for Name: report_execution_log; Type: TABLE DATA; Schema: public; Owner: -
--



--
-- Data for Name: report_header_config; Type: TABLE DATA; Schema: public; Owner: -
--



--
-- Data for Name: report_metric; Type: TABLE DATA; Schema: public; Owner: -
--



--
-- Data for Name: report_param; Type: TABLE DATA; Schema: public; Owner: -
--



--
-- Data for Name: sys_admin_guard_lock; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.sys_admin_guard_lock (lock_key, updated_at, tenant_id) VALUES ('SUPER_ADMIN_LAST_ACTIVE', '2026-12-03 13:31:02.617932', 1);


--
-- Data for Name: sys_department; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.sys_department (id, parent_id, name, sort_order, region_code, tenant_id) VALUES (1, 0, '默认部门', 0, NULL, 1);


--
-- Data for Name: sys_dict; Type: TABLE DATA; Schema: public; Owner: -
--



--
-- Data for Name: sys_dict_type; Type: TABLE DATA; Schema: public; Owner: -
--



--
-- Data for Name: sys_menu; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.sys_menu (id, parent_id, code, title, path, icon, category, menu_type, feature_key, required_roles, platform_only, sort_order, visible, enabled, builtin, locked_behavior, remark, created_at, updated_at) VALUES (31, NULL, 'grp-workspace', '工作台', NULL, 'Odometer', 'COMMON', 'DIR', NULL, '', false, 20, true, true, true, 'LOCK', '', '2026-12-03 13:31:05.490681', '2026-12-03 13:31:05.490681');
INSERT INTO public.sys_menu (id, parent_id, code, title, path, icon, category, menu_type, feature_key, required_roles, platform_only, sort_order, visible, enabled, builtin, locked_behavior, remark, created_at, updated_at) VALUES (32, NULL, 'grp-report', '报表开发', NULL, 'DataAnalysis', 'ADMIN', 'DIR', NULL, 'SUPER_ADMIN', false, 30, true, true, true, 'LOCK', '', '2026-12-03 13:31:05.490681', '2026-12-03 13:31:05.490681');
INSERT INTO public.sys_menu (id, parent_id, code, title, path, icon, category, menu_type, feature_key, required_roles, platform_only, sort_order, visible, enabled, builtin, locked_behavior, remark, created_at, updated_at) VALUES (33, NULL, 'grp-ops', '运维监控', NULL, 'Monitor', 'ADMIN', 'DIR', NULL, 'SUPER_ADMIN', false, 40, true, true, true, 'LOCK', '', '2026-12-03 13:31:05.490681', '2026-12-03 13:31:05.490681');
INSERT INTO public.sys_menu (id, parent_id, code, title, path, icon, category, menu_type, feature_key, required_roles, platform_only, sort_order, visible, enabled, builtin, locked_behavior, remark, created_at, updated_at) VALUES (34, NULL, 'grp-system', '系统设置', NULL, 'Setting', 'ADMIN', 'DIR', NULL, 'SUPER_ADMIN', false, 50, true, true, true, 'LOCK', '', '2026-12-03 13:31:05.490681', '2026-12-03 13:31:05.490681');
INSERT INTO public.sys_menu (id, parent_id, code, title, path, icon, category, menu_type, feature_key, required_roles, platform_only, sort_order, visible, enabled, builtin, locked_behavior, remark, created_at, updated_at) VALUES (1, NULL, 'home', '首页', '/home', 'HomeFilled', 'COMMON', 'MENU', NULL, '', false, 10, true, true, true, 'LOCK', '', '2026-12-03 13:31:05.319317', '2026-12-03 13:31:05.490681');
INSERT INTO public.sys_menu (id, parent_id, code, title, path, icon, category, menu_type, feature_key, required_roles, platform_only, sort_order, visible, enabled, builtin, locked_behavior, remark, created_at, updated_at) VALUES (2, 31, 'my-reports', '我的报表', '/my-reports', 'Menu', 'COMMON', 'MENU', NULL, '', false, 10, true, true, true, 'LOCK', '', '2026-12-03 13:31:05.319317', '2026-12-03 13:31:05.490681');
INSERT INTO public.sys_menu (id, parent_id, code, title, path, icon, category, menu_type, feature_key, required_roles, platform_only, sort_order, visible, enabled, builtin, locked_behavior, remark, created_at, updated_at) VALUES (3, 31, 'dashboards', '数据看板', '/dashboards', 'DataBoard', 'COMMON', 'MENU', NULL, '', false, 20, true, true, true, 'LOCK', '', '2026-12-03 13:31:05.319317', '2026-12-03 13:31:05.490681');
INSERT INTO public.sys_menu (id, parent_id, code, title, path, icon, category, menu_type, feature_key, required_roles, platform_only, sort_order, visible, enabled, builtin, locked_behavior, remark, created_at, updated_at) VALUES (6, 31, 'messages', '站内消息', '/messages', 'Bell', 'COMMON', 'MENU', NULL, '', false, 50, true, true, true, 'LOCK', '', '2026-12-03 13:31:05.319317', '2026-12-03 13:31:05.490681');
INSERT INTO public.sys_menu (id, parent_id, code, title, path, icon, category, menu_type, feature_key, required_roles, platform_only, sort_order, visible, enabled, builtin, locked_behavior, remark, created_at, updated_at) VALUES (7, 32, 'datasets', '数据集', '/datasets', 'Coin', 'ADMIN', 'MENU', NULL, 'SUPER_ADMIN', false, 10, true, true, true, 'LOCK', '', '2026-12-03 13:31:05.319317', '2026-12-03 13:31:05.490681');
INSERT INTO public.sys_menu (id, parent_id, code, title, path, icon, category, menu_type, feature_key, required_roles, platform_only, sort_order, visible, enabled, builtin, locked_behavior, remark, created_at, updated_at) VALUES (9, 32, 'datasources', '数据源', '/datasources', 'Coin', 'ADMIN', 'MENU', NULL, 'SUPER_ADMIN', false, 20, true, true, true, 'LOCK', '', '2026-12-03 13:31:05.319317', '2026-12-03 13:31:05.490681');
INSERT INTO public.sys_menu (id, parent_id, code, title, path, icon, category, menu_type, feature_key, required_roles, platform_only, sort_order, visible, enabled, builtin, locked_behavior, remark, created_at, updated_at) VALUES (10, 32, 'reports', '报表定义', '/reports', 'Document', 'ADMIN', 'MENU', NULL, 'SUPER_ADMIN', false, 30, true, true, true, 'LOCK', '', '2026-12-03 13:31:05.319317', '2026-12-03 13:31:05.490681');
INSERT INTO public.sys_menu (id, parent_id, code, title, path, icon, category, menu_type, feature_key, required_roles, platform_only, sort_order, visible, enabled, builtin, locked_behavior, remark, created_at, updated_at) VALUES (11, 32, 'categories', '报表分类', '/categories', 'Folder', 'ADMIN', 'MENU', NULL, 'SUPER_ADMIN', false, 40, true, true, true, 'LOCK', '', '2026-12-03 13:31:05.319317', '2026-12-03 13:31:05.490681');
INSERT INTO public.sys_menu (id, parent_id, code, title, path, icon, category, menu_type, feature_key, required_roles, platform_only, sort_order, visible, enabled, builtin, locked_behavior, remark, created_at, updated_at) VALUES (8, 32, 'metrics', '指标中心', '/metrics', 'Histogram', 'ADMIN', 'MENU', NULL, 'SUPER_ADMIN', false, 50, true, true, true, 'LOCK', '', '2026-12-03 13:31:05.319317', '2026-12-03 13:31:05.490681');
INSERT INTO public.sys_menu (id, parent_id, code, title, path, icon, category, menu_type, feature_key, required_roles, platform_only, sort_order, visible, enabled, builtin, locked_behavior, remark, created_at, updated_at) VALUES (12, 32, 'sql-builder', 'SQL 构造器', '/sql-builder', 'Edit', 'ADMIN', 'MENU', NULL, 'SUPER_ADMIN', false, 60, true, true, true, 'LOCK', '', '2026-12-03 13:31:05.319317', '2026-12-03 13:31:05.490681');
INSERT INTO public.sys_menu (id, parent_id, code, title, path, icon, category, menu_type, feature_key, required_roles, platform_only, sort_order, visible, enabled, builtin, locked_behavior, remark, created_at, updated_at) VALUES (18, 33, 'execution-logs', '执行历史', '/execution-logs', 'Histogram', 'ADMIN', 'MENU', NULL, 'SUPER_ADMIN', false, 10, true, true, true, 'LOCK', '', '2026-12-03 13:31:05.319317', '2026-12-03 13:31:05.490681');
INSERT INTO public.sys_menu (id, parent_id, code, title, path, icon, category, menu_type, feature_key, required_roles, platform_only, sort_order, visible, enabled, builtin, locked_behavior, remark, created_at, updated_at) VALUES (19, 33, 'export-tasks', '导出任务', '/export-tasks', 'Download', 'ADMIN', 'MENU', NULL, 'SUPER_ADMIN', false, 20, true, true, true, 'LOCK', '', '2026-12-03 13:31:05.319317', '2026-12-03 13:31:05.490681');
INSERT INTO public.sys_menu (id, parent_id, code, title, path, icon, category, menu_type, feature_key, required_roles, platform_only, sort_order, visible, enabled, builtin, locked_behavior, remark, created_at, updated_at) VALUES (17, 33, 'cache-admin', '查询缓存', '/cache-admin', 'Collection', 'ADMIN', 'MENU', NULL, 'SUPER_ADMIN', false, 30, true, true, true, 'LOCK', '', '2026-12-03 13:31:05.319317', '2026-12-03 13:31:05.490681');
INSERT INTO public.sys_menu (id, parent_id, code, title, path, icon, category, menu_type, feature_key, required_roles, platform_only, sort_order, visible, enabled, builtin, locked_behavior, remark, created_at, updated_at) VALUES (20, 33, 'audit-logs', '审计日志', '/audit-logs', 'Tickets', 'ADMIN', 'MENU', NULL, 'SUPER_ADMIN', false, 40, true, true, true, 'LOCK', '', '2026-12-03 13:31:05.319317', '2026-12-03 13:31:05.490681');
INSERT INTO public.sys_menu (id, parent_id, code, title, path, icon, category, menu_type, feature_key, required_roles, platform_only, sort_order, visible, enabled, builtin, locked_behavior, remark, created_at, updated_at) VALUES (13, 34, 'admin-access', '用户与权限', '/admin/access', 'User', 'ADMIN', 'MENU', NULL, 'SUPER_ADMIN', false, 10, true, true, true, 'LOCK', '', '2026-12-03 13:31:05.319317', '2026-12-03 13:31:05.490681');
INSERT INTO public.sys_menu (id, parent_id, code, title, path, icon, category, menu_type, feature_key, required_roles, platform_only, sort_order, visible, enabled, builtin, locked_behavior, remark, created_at, updated_at) VALUES (15, 34, 'dicts', '字典管理', '/dicts', 'Collection', 'ADMIN', 'MENU', NULL, 'SUPER_ADMIN', false, 30, true, true, true, 'LOCK', '', '2026-12-03 13:31:05.319317', '2026-12-03 13:31:05.490681');
INSERT INTO public.sys_menu (id, parent_id, code, title, path, icon, category, menu_type, feature_key, required_roles, platform_only, sort_order, visible, enabled, builtin, locked_behavior, remark, created_at, updated_at) VALUES (16, 34, 'dynamic-dicts', '参数定义', '/dynamic-dicts', 'Files', 'ADMIN', 'MENU', NULL, 'SUPER_ADMIN', false, 40, true, true, true, 'LOCK', '', '2026-12-03 13:31:05.319317', '2026-12-03 13:31:05.490681');
INSERT INTO public.sys_menu (id, parent_id, code, title, path, icon, category, menu_type, feature_key, required_roles, platform_only, sort_order, visible, enabled, builtin, locked_behavior, remark, created_at, updated_at) VALUES (22, 34, 'admin-menus', '菜单管理', '/admin/menus', 'Operation', 'ADMIN', 'MENU', NULL, 'SUPER_ADMIN', true, 60, true, true, true, 'LOCK', '', '2026-12-03 13:31:05.319317', '2026-12-03 13:31:05.490681');


--
-- Data for Name: sys_message; Type: TABLE DATA; Schema: public; Owner: -
--



--
-- Data for Name: sys_role; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.sys_role (id, code, name, description, tenant_id) VALUES (1, 'SUPER_ADMIN', '超级管理员', '拥有所有权限', 1);
INSERT INTO public.sys_role (id, code, name, description, tenant_id) VALUES (2, 'REPORT_ADMIN', '报表管理员', '可管理数据源、报表定义、用户', 1);
INSERT INTO public.sys_role (id, code, name, description, tenant_id) VALUES (3, 'USER', '普通用户', '可执行被授权的报表', 1);
INSERT INTO public.sys_role (id, code, name, description, tenant_id) VALUES (4, 'PUBLISH_APPROVER', '发布审批人', '可审批报表发布申请，不能审批本人提交', 1);
INSERT INTO public.sys_role (id, code, name, description, tenant_id) VALUES (5, 'PLATFORM_OPERATOR', '平台运营管理员', '跨租户运营、套餐、配额与账目管理', 1);


--
-- Data for Name: sys_role_category; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.sys_role_category (role_id, category_id, created_at, tenant_id) VALUES (2, 1, '2026-12-03 13:30:55.536953', 1);


--
-- Data for Name: sys_role_report; Type: TABLE DATA; Schema: public; Owner: -
--



--
-- Data for Name: sys_tenant; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.sys_tenant (id, code, name, status, created_at, updated_at, lifecycle_status, deregistered_at, restore_deadline, deregister_reason, version) VALUES (1, 'default', '默认租户', 1, '2026-12-03 13:31:02.765249', '2026-12-03 13:31:02.765249', 'ACTIVE', NULL, NULL, NULL, 0);


--
-- Data for Name: sys_user; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.sys_user (id, username, password_hash, real_name, email, phone, dept_id, status, last_login_at, created_at, updated_at, permission_version, password_change_required, tenant_id, auth_source, identity_provider_id, scim_external_id) VALUES (1, 'admin', '$2a$10$DclU5uaikESlCBICUO2G1u16hkLjZvpQ0ue7I3fErOPZIpvyP/tXy', '系统管理员', NULL, NULL, 1, 1, NULL, '2026-12-03 13:30:54.83958', '2026-12-03 13:30:54.83958', 0, true, 1, 'PASSWORD', NULL, NULL);


--
-- Data for Name: sys_user_role; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.sys_user_role (user_id, role_id, tenant_id) VALUES (1, 1, 1);
INSERT INTO public.sys_user_role (user_id, role_id, tenant_id) VALUES (1, 5, 1);


--
-- Data for Name: user_favorite_report; Type: TABLE DATA; Schema: public; Owner: -
--



--
-- Name: audit_log_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.audit_log_id_seq', 1, false);


--
-- Name: composite_report_item_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.composite_report_item_id_seq', 1, false);


--
-- Name: dashboard_share_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.dashboard_share_id_seq', 1, false);


--
-- Name: datasource_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.datasource_id_seq', 1, false);


--
-- Name: dynamic_dict_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.dynamic_dict_id_seq', 2, true);


--
-- Name: export_task_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.export_task_id_seq', 1, false);


--
-- Name: report_category_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.report_category_id_seq', 1, false);


--
-- Name: report_chart_config_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.report_chart_config_id_seq', 1, false);


--
-- Name: report_column_dict_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.report_column_dict_id_seq', 1, false);


--
-- Name: report_column_style_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.report_column_style_id_seq', 1, false);


--
-- Name: report_dashboard_filter_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.report_dashboard_filter_id_seq', 1, false);


--
-- Name: report_dashboard_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.report_dashboard_id_seq', 1, false);


--
-- Name: report_dashboard_widget_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.report_dashboard_widget_id_seq', 1, false);


--
-- Name: report_data_scope_rule_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.report_data_scope_rule_id_seq', 1, false);


--
-- Name: report_dataset_field_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.report_dataset_field_id_seq', 1, false);


--
-- Name: report_dataset_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.report_dataset_id_seq', 1, false);


--
-- Name: report_definition_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.report_definition_id_seq', 1, false);


--
-- Name: report_execution_log_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.report_execution_log_id_seq', 1, false);


--
-- Name: report_header_config_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.report_header_config_id_seq', 1, false);


--
-- Name: report_metric_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.report_metric_id_seq', 1, false);


--
-- Name: report_param_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.report_param_id_seq', 1, false);


--
-- Name: seq_sys_tenant; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.seq_sys_tenant', 1, true);


--
-- Name: sys_department_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.sys_department_id_seq', 1, false);


--
-- Name: sys_dict_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.sys_dict_id_seq', 1, false);


--
-- Name: sys_dict_type_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.sys_dict_type_id_seq', 1, false);


--
-- Name: sys_menu_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.sys_menu_id_seq', 37, true);


--
-- Name: sys_message_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.sys_message_id_seq', 1, false);


--
-- Name: sys_role_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.sys_role_id_seq', 5, true);


--
-- Name: sys_user_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.sys_user_id_seq', 1, true);


--
-- Name: user_favorite_report_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.user_favorite_report_id_seq', 1, false);


--
-- Name: audit_log audit_log_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.audit_log
    ADD CONSTRAINT audit_log_pkey PRIMARY KEY (id);


--
-- Name: composite_report_item composite_report_item_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.composite_report_item
    ADD CONSTRAINT composite_report_item_pkey PRIMARY KEY (id);


--
-- Name: dashboard_share dashboard_share_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.dashboard_share
    ADD CONSTRAINT dashboard_share_pkey PRIMARY KEY (id);


--
-- Name: datasource datasource_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.datasource
    ADD CONSTRAINT datasource_pkey PRIMARY KEY (id);


--
-- Name: dynamic_dict dynamic_dict_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.dynamic_dict
    ADD CONSTRAINT dynamic_dict_pkey PRIMARY KEY (id);


--
-- Name: export_task export_task_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.export_task
    ADD CONSTRAINT export_task_pkey PRIMARY KEY (id);


--
-- Name: license_quota_lock license_quota_lock_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.license_quota_lock
    ADD CONSTRAINT license_quota_lock_pkey PRIMARY KEY (quota_key);


--
-- Name: report_category report_category_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_category
    ADD CONSTRAINT report_category_pkey PRIMARY KEY (id);


--
-- Name: report_chart_config report_chart_config_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_chart_config
    ADD CONSTRAINT report_chart_config_pkey PRIMARY KEY (id);


--
-- Name: report_column_dict report_column_dict_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_column_dict
    ADD CONSTRAINT report_column_dict_pkey PRIMARY KEY (id);


--
-- Name: report_column_style report_column_style_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_column_style
    ADD CONSTRAINT report_column_style_pkey PRIMARY KEY (id);


--
-- Name: report_dashboard_filter report_dashboard_filter_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_dashboard_filter
    ADD CONSTRAINT report_dashboard_filter_pkey PRIMARY KEY (id);


--
-- Name: report_dashboard report_dashboard_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_dashboard
    ADD CONSTRAINT report_dashboard_pkey PRIMARY KEY (id);


--
-- Name: report_dashboard_widget report_dashboard_widget_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_dashboard_widget
    ADD CONSTRAINT report_dashboard_widget_pkey PRIMARY KEY (id);


--
-- Name: report_data_scope_rule report_data_scope_rule_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_data_scope_rule
    ADD CONSTRAINT report_data_scope_rule_pkey PRIMARY KEY (id);


--
-- Name: report_dataset_field report_dataset_field_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_dataset_field
    ADD CONSTRAINT report_dataset_field_pkey PRIMARY KEY (id);


--
-- Name: report_dataset_permission report_dataset_permission_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_dataset_permission
    ADD CONSTRAINT report_dataset_permission_pkey PRIMARY KEY (tenant_id, dataset_id, role_id, permission_type);


--
-- Name: report_dataset report_dataset_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_dataset
    ADD CONSTRAINT report_dataset_pkey PRIMARY KEY (id);


--
-- Name: report_definition report_definition_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_definition
    ADD CONSTRAINT report_definition_pkey PRIMARY KEY (id);


--
-- Name: report_execution_log report_execution_log_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_execution_log
    ADD CONSTRAINT report_execution_log_pkey PRIMARY KEY (id);


--
-- Name: report_header_config report_header_config_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_header_config
    ADD CONSTRAINT report_header_config_pkey PRIMARY KEY (id);


--
-- Name: report_metric report_metric_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_metric
    ADD CONSTRAINT report_metric_pkey PRIMARY KEY (id);


--
-- Name: report_param report_param_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_param
    ADD CONSTRAINT report_param_pkey PRIMARY KEY (id);


--
-- Name: sys_admin_guard_lock sys_admin_guard_lock_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sys_admin_guard_lock
    ADD CONSTRAINT sys_admin_guard_lock_pkey PRIMARY KEY (tenant_id, lock_key);


--
-- Name: sys_department sys_department_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sys_department
    ADD CONSTRAINT sys_department_pkey PRIMARY KEY (id);


--
-- Name: sys_dict sys_dict_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sys_dict
    ADD CONSTRAINT sys_dict_pkey PRIMARY KEY (id);


--
-- Name: sys_dict_type sys_dict_type_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sys_dict_type
    ADD CONSTRAINT sys_dict_type_pkey PRIMARY KEY (id);


--
-- Name: sys_menu sys_menu_code_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sys_menu
    ADD CONSTRAINT sys_menu_code_key UNIQUE (code);


--
-- Name: sys_menu sys_menu_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sys_menu
    ADD CONSTRAINT sys_menu_pkey PRIMARY KEY (id);


--
-- Name: sys_message sys_message_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sys_message
    ADD CONSTRAINT sys_message_pkey PRIMARY KEY (id);


--
-- Name: sys_role_category sys_role_category_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sys_role_category
    ADD CONSTRAINT sys_role_category_pkey PRIMARY KEY (tenant_id, role_id, category_id);


--
-- Name: sys_role sys_role_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sys_role
    ADD CONSTRAINT sys_role_pkey PRIMARY KEY (id);


--
-- Name: sys_role_report sys_role_report_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sys_role_report
    ADD CONSTRAINT sys_role_report_pkey PRIMARY KEY (tenant_id, role_id, report_id);


--
-- Name: sys_tenant sys_tenant_code_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sys_tenant
    ADD CONSTRAINT sys_tenant_code_key UNIQUE (code);


--
-- Name: sys_tenant sys_tenant_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sys_tenant
    ADD CONSTRAINT sys_tenant_pkey PRIMARY KEY (id);


--
-- Name: sys_user sys_user_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sys_user
    ADD CONSTRAINT sys_user_pkey PRIMARY KEY (id);


--
-- Name: sys_user_role sys_user_role_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sys_user_role
    ADD CONSTRAINT sys_user_role_pkey PRIMARY KEY (tenant_id, user_id, role_id);


--
-- Name: user_favorite_report user_favorite_report_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.user_favorite_report
    ADD CONSTRAINT user_favorite_report_pkey PRIMARY KEY (id);


--
-- Name: idx_03299812e08b2691ff41_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_03299812e08b2691ff41_tenant ON public.report_dashboard_filter USING btree (tenant_id);


--
-- Name: idx_0933aa5a0b2d3132e974_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_0933aa5a0b2d3132e974_tenant ON public.sys_role_category USING btree (tenant_id);


--
-- Name: idx_18c9ec2b3489356414c6_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_18c9ec2b3489356414c6_tenant ON public.report_column_dict USING btree (tenant_id);


--
-- Name: idx_1e3068e08d63e7b343b6_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_1e3068e08d63e7b343b6_tenant ON public.sys_user_role USING btree (tenant_id);


--
-- Name: idx_1ea7e575defdf6bc3f26_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_1ea7e575defdf6bc3f26_tenant ON public.datasource USING btree (tenant_id);


--
-- Name: idx_21d309399504c1398446_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_21d309399504c1398446_tenant ON public.sys_dict_type USING btree (tenant_id);


--
-- Name: idx_2dac0bebd7fea2706b3a_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_2dac0bebd7fea2706b3a_tenant ON public.sys_role USING btree (tenant_id);


--
-- Name: idx_3aabcecaad062ba24bf7_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_3aabcecaad062ba24bf7_tenant ON public.sys_dict USING btree (tenant_id);


--
-- Name: idx_49cb9e096d4509143b64_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_49cb9e096d4509143b64_tenant ON public.user_favorite_report USING btree (tenant_id);


--
-- Name: idx_5d333d14aa05e8f44cfd_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_5d333d14aa05e8f44cfd_tenant ON public.report_execution_log USING btree (tenant_id);


--
-- Name: idx_5fd92996eae12f688c7e_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_5fd92996eae12f688c7e_tenant ON public.export_task USING btree (tenant_id);


--
-- Name: idx_632e5c7946e306a6c812_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_632e5c7946e306a6c812_tenant ON public.report_dataset USING btree (tenant_id);


--
-- Name: idx_63385a5ea3eb04064a31_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_63385a5ea3eb04064a31_tenant ON public.sys_role_report USING btree (tenant_id);


--
-- Name: idx_66afd0d15d1a6ad99bd0_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_66afd0d15d1a6ad99bd0_tenant ON public.dashboard_share USING btree (tenant_id);


--
-- Name: idx_66c0a69291cc701b3097_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_66c0a69291cc701b3097_tenant ON public.report_dashboard USING btree (tenant_id);


--
-- Name: idx_7131b278d1ea0c5b53cb_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_7131b278d1ea0c5b53cb_tenant ON public.report_header_config USING btree (tenant_id);


--
-- Name: idx_853865800472d4f9bb70_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_853865800472d4f9bb70_tenant ON public.sys_department USING btree (tenant_id);


--
-- Name: idx_869bc13f32698a1613be_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_869bc13f32698a1613be_tenant ON public.report_category USING btree (tenant_id);


--
-- Name: idx_96bf5173c6e3faae2d13_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_96bf5173c6e3faae2d13_tenant ON public.report_column_style USING btree (tenant_id);


--
-- Name: idx_9db378a25d744b2caa55_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_9db378a25d744b2caa55_tenant ON public.composite_report_item USING btree (tenant_id);


--
-- Name: idx_a5f42c9844d727445ac2_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_a5f42c9844d727445ac2_tenant ON public.sys_message USING btree (tenant_id);


--
-- Name: idx_ade79929369f8fee9dd4_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_ade79929369f8fee9dd4_tenant ON public.report_metric USING btree (tenant_id);


--
-- Name: idx_audit_resource; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_audit_resource ON public.audit_log USING btree (resource_type, resource_id);


--
-- Name: idx_audit_user_time; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_audit_user_time ON public.audit_log USING btree (user_id, created_at DESC);


--
-- Name: idx_b0bdf633f937e004aad7_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_b0bdf633f937e004aad7_tenant ON public.report_dashboard_widget USING btree (tenant_id);


--
-- Name: idx_b2023500bc6838ad7197_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_b2023500bc6838ad7197_tenant ON public.report_chart_config USING btree (tenant_id);


--
-- Name: idx_b9a39436797b3faa7096_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_b9a39436797b3faa7096_tenant ON public.report_data_scope_rule USING btree (tenant_id);


--
-- Name: idx_c8eb9a921d7f9e166f97_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_c8eb9a921d7f9e166f97_tenant ON public.report_dataset_permission USING btree (tenant_id);


--
-- Name: idx_category_parent; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_category_parent ON public.report_category USING btree (parent_id);


--
-- Name: idx_chart_config_report; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_chart_config_report ON public.report_chart_config USING btree (report_id);


--
-- Name: idx_dashboard_category; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_dashboard_category ON public.report_dashboard USING btree (category_id);


--
-- Name: idx_dashboard_filter_dashboard; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_dashboard_filter_dashboard ON public.report_dashboard_filter USING btree (dashboard_id, sort_order, id);


--
-- Name: idx_dashboard_owner; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_dashboard_owner ON public.report_dashboard USING btree (owner_id);


--
-- Name: idx_dashboard_share_dashboard; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_dashboard_share_dashboard ON public.dashboard_share USING btree (dashboard_id);


--
-- Name: idx_dashboard_share_target; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_dashboard_share_target ON public.dashboard_share USING btree (share_type, share_to_id);


--
-- Name: idx_dashboard_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_dashboard_status ON public.report_dashboard USING btree (status);


--
-- Name: idx_dashboard_widget_chart; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_dashboard_widget_chart ON public.report_dashboard_widget USING btree (chart_config_id);


--
-- Name: idx_dashboard_widget_dashboard; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_dashboard_widget_dashboard ON public.report_dashboard_widget USING btree (dashboard_id, sort_order, id);


--
-- Name: idx_dashboard_widget_report; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_dashboard_widget_report ON public.report_dashboard_widget USING btree (report_id);


--
-- Name: idx_dataset_field_dataset; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_dataset_field_dataset ON public.report_dataset_field USING btree (dataset_id, sort_order, id);


--
-- Name: idx_dict_type; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_dict_type ON public.sys_dict USING btree (type_code);


--
-- Name: idx_dynamic_dict_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_dynamic_dict_status ON public.dynamic_dict USING btree (status);


--
-- Name: idx_e921362b60f15520f1da_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_e921362b60f15520f1da_tenant ON public.report_definition USING btree (tenant_id);


--
-- Name: idx_ec0b079cef9fea3e6cc4_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_ec0b079cef9fea3e6cc4_tenant ON public.dynamic_dict USING btree (tenant_id);


--
-- Name: idx_ef57532da60b6024567f_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_ef57532da60b6024567f_tenant ON public.sys_user USING btree (tenant_id);


--
-- Name: idx_exec_log_report; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_exec_log_report ON public.report_execution_log USING btree (report_id);


--
-- Name: idx_exec_log_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_exec_log_status ON public.report_execution_log USING btree (status);


--
-- Name: idx_exec_log_time; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_exec_log_time ON public.report_execution_log USING btree (executed_at DESC);


--
-- Name: idx_export_task_dedup; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_export_task_dedup ON public.export_task USING btree (report_id, param_hash, status);


--
-- Name: idx_export_task_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_export_task_status ON public.export_task USING btree (status);


--
-- Name: idx_export_task_time; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_export_task_time ON public.export_task USING btree (created_at DESC);


--
-- Name: idx_export_task_user; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_export_task_user ON public.export_task USING btree (user_id);


--
-- Name: idx_f6634ed83963d2dd10b4_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_f6634ed83963d2dd10b4_tenant ON public.report_dataset_field USING btree (tenant_id);


--
-- Name: idx_f8ccc35eca80dad19d9d_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_f8ccc35eca80dad19d9d_tenant ON public.audit_log USING btree (tenant_id);


--
-- Name: idx_fecf3caacfa3019990e4_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_fecf3caacfa3019990e4_tenant ON public.report_param USING btree (tenant_id);


--
-- Name: idx_header_config_report; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_header_config_report ON public.report_header_config USING btree (report_id);


--
-- Name: idx_msg_created; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_msg_created ON public.sys_message USING btree (created_at DESC);


--
-- Name: idx_msg_user_unread; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_msg_user_unread ON public.sys_message USING btree (user_id, is_read, created_at DESC);


--
-- Name: idx_rcs_report_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_rcs_report_id ON public.report_column_style USING btree (report_id);


--
-- Name: idx_report_category; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_report_category ON public.report_definition USING btree (category_id);


--
-- Name: idx_report_dataset_datasource; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_report_dataset_datasource ON public.report_dataset USING btree (datasource_id);


--
-- Name: idx_report_dataset_owner; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_report_dataset_owner ON public.report_dataset USING btree (owner_id);


--
-- Name: idx_report_dataset_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_report_dataset_status ON public.report_dataset USING btree (status);


--
-- Name: idx_report_datasource; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_report_datasource ON public.report_definition USING btree (datasource_id);


--
-- Name: idx_report_definition_dataset; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_report_definition_dataset ON public.report_definition USING btree (dataset_id);


--
-- Name: idx_report_metric_dataset; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_report_metric_dataset ON public.report_metric USING btree (dataset_id);


--
-- Name: idx_report_metric_owner; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_report_metric_owner ON public.report_metric USING btree (owner_id);


--
-- Name: idx_report_metric_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_report_metric_status ON public.report_metric USING btree (status);


--
-- Name: idx_report_param_report; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_report_param_report ON public.report_param USING btree (report_id);


--
-- Name: idx_role_category_cat; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_role_category_cat ON public.sys_role_category USING btree (category_id);


--
-- Name: idx_role_category_role; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_role_category_role ON public.sys_role_category USING btree (role_id);


--
-- Name: idx_scope_rule_dataset; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_scope_rule_dataset ON public.report_data_scope_rule USING btree (dataset_id);


--
-- Name: idx_scope_rule_role; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_scope_rule_role ON public.report_data_scope_rule USING btree (role_id);


--
-- Name: idx_sys_department_parent_sort; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sys_department_parent_sort ON public.sys_department USING btree (parent_id, sort_order, id);


--
-- Name: idx_sys_menu_parent; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sys_menu_parent ON public.sys_menu USING btree (parent_id, sort_order);


--
-- Name: idx_sys_menu_path; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sys_menu_path ON public.sys_menu USING btree (path);


--
-- Name: idx_sys_tenant_lifecycle; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sys_tenant_lifecycle ON public.sys_tenant USING btree (lifecycle_status, id);


--
-- Name: idx_sys_user_dept_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sys_user_dept_status ON public.sys_user USING btree (dept_id, status);


--
-- Name: idx_sys_user_identity_provider; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sys_user_identity_provider ON public.sys_user USING btree (tenant_id, identity_provider_id, auth_source);


--
-- Name: idx_sys_user_role_role_user; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sys_user_role_role_user ON public.sys_user_role USING btree (role_id, user_id);


--
-- Name: idx_sys_user_status_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sys_user_status_id ON public.sys_user USING btree (status, id);


--
-- Name: idx_user_favorite_report_user; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_user_favorite_report_user ON public.user_favorite_report USING btree (user_id);


--
-- Name: uk_chart_config_tenant_report_name; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_chart_config_tenant_report_name ON public.report_chart_config USING btree (tenant_id, report_id, name);


--
-- Name: uk_column_dict_tenant_report_col; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_column_dict_tenant_report_col ON public.report_column_dict USING btree (tenant_id, report_id, column_name);


--
-- Name: uk_composite_item_tenant_reports; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_composite_item_tenant_reports ON public.composite_report_item USING btree (tenant_id, composite_report_id, sub_report_id);


--
-- Name: uk_dataset_field_tenant_name; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_dataset_field_tenant_name ON public.report_dataset_field USING btree (tenant_id, dataset_id, field_name);


--
-- Name: uk_dynamic_dict_tenant_code; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_dynamic_dict_tenant_code ON public.dynamic_dict USING btree (tenant_id, code);


--
-- Name: uk_favorite_tenant_user_report; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_favorite_tenant_user_report ON public.user_favorite_report USING btree (tenant_id, user_id, report_id);


--
-- Name: uk_header_config_tenant_report_col; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_header_config_tenant_report_col ON public.report_header_config USING btree (tenant_id, report_id, column_name);


--
-- Name: uk_report_dashboard_tenant_code; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_report_dashboard_tenant_code ON public.report_dashboard USING btree (tenant_id, code);


--
-- Name: uk_report_dataset_tenant_code; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_report_dataset_tenant_code ON public.report_dataset USING btree (tenant_id, code);


--
-- Name: uk_report_definition_tenant_code; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_report_definition_tenant_code ON public.report_definition USING btree (tenant_id, code);


--
-- Name: uk_report_metric_tenant_code; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_report_metric_tenant_code ON public.report_metric USING btree (tenant_id, code);


--
-- Name: uk_sys_dict_type_tenant_code; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_sys_dict_type_tenant_code ON public.sys_dict_type USING btree (tenant_id, type_code);


--
-- Name: uk_sys_role_tenant_code; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_sys_role_tenant_code ON public.sys_role USING btree (tenant_id, code);


--
-- Name: uk_sys_user_scim_external; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_sys_user_scim_external ON public.sys_user USING btree (tenant_id, identity_provider_id, scim_external_id) WHERE (((auth_source)::text = 'SCIM'::text) AND (scim_external_id IS NOT NULL));


--
-- Name: uk_sys_user_username_lower; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uk_sys_user_username_lower ON public.sys_user USING btree (tenant_id, lower((username)::text));


--
-- Name: dashboard_share dashboard_share_dashboard_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.dashboard_share
    ADD CONSTRAINT dashboard_share_dashboard_id_fkey FOREIGN KEY (dashboard_id) REFERENCES public.report_dashboard(id) ON DELETE CASCADE;


--
-- Name: dynamic_dict fk_dynamic_dict_ds; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.dynamic_dict
    ADD CONSTRAINT fk_dynamic_dict_ds FOREIGN KEY (datasource_id) REFERENCES public.datasource(id) ON DELETE SET NULL;


--
-- Name: report_column_style fk_rcs_report; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_column_style
    ADD CONSTRAINT fk_rcs_report FOREIGN KEY (report_id) REFERENCES public.report_definition(id) ON DELETE CASCADE;


--
-- Name: report_chart_config report_chart_config_report_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_chart_config
    ADD CONSTRAINT report_chart_config_report_id_fkey FOREIGN KEY (report_id) REFERENCES public.report_definition(id) ON DELETE CASCADE;


--
-- Name: report_column_dict report_column_dict_report_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_column_dict
    ADD CONSTRAINT report_column_dict_report_id_fkey FOREIGN KEY (report_id) REFERENCES public.report_definition(id) ON DELETE CASCADE;


--
-- Name: report_dashboard report_dashboard_category_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_dashboard
    ADD CONSTRAINT report_dashboard_category_id_fkey FOREIGN KEY (category_id) REFERENCES public.report_category(id) ON DELETE SET NULL;


--
-- Name: report_dashboard_filter report_dashboard_filter_dashboard_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_dashboard_filter
    ADD CONSTRAINT report_dashboard_filter_dashboard_id_fkey FOREIGN KEY (dashboard_id) REFERENCES public.report_dashboard(id) ON DELETE CASCADE;


--
-- Name: report_dashboard report_dashboard_owner_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_dashboard
    ADD CONSTRAINT report_dashboard_owner_id_fkey FOREIGN KEY (owner_id) REFERENCES public.sys_user(id) ON DELETE SET NULL;


--
-- Name: report_dashboard_widget report_dashboard_widget_chart_config_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_dashboard_widget
    ADD CONSTRAINT report_dashboard_widget_chart_config_id_fkey FOREIGN KEY (chart_config_id) REFERENCES public.report_chart_config(id) ON DELETE SET NULL;


--
-- Name: report_dashboard_widget report_dashboard_widget_dashboard_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_dashboard_widget
    ADD CONSTRAINT report_dashboard_widget_dashboard_id_fkey FOREIGN KEY (dashboard_id) REFERENCES public.report_dashboard(id) ON DELETE CASCADE;


--
-- Name: report_dashboard_widget report_dashboard_widget_report_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_dashboard_widget
    ADD CONSTRAINT report_dashboard_widget_report_id_fkey FOREIGN KEY (report_id) REFERENCES public.report_definition(id) ON DELETE CASCADE;


--
-- Name: report_data_scope_rule report_data_scope_rule_dataset_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_data_scope_rule
    ADD CONSTRAINT report_data_scope_rule_dataset_id_fkey FOREIGN KEY (dataset_id) REFERENCES public.report_dataset(id) ON DELETE CASCADE;


--
-- Name: report_data_scope_rule report_data_scope_rule_role_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_data_scope_rule
    ADD CONSTRAINT report_data_scope_rule_role_id_fkey FOREIGN KEY (role_id) REFERENCES public.sys_role(id);


--
-- Name: report_dataset report_dataset_datasource_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_dataset
    ADD CONSTRAINT report_dataset_datasource_id_fkey FOREIGN KEY (datasource_id) REFERENCES public.datasource(id) ON DELETE RESTRICT;


--
-- Name: report_dataset_field report_dataset_field_dataset_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_dataset_field
    ADD CONSTRAINT report_dataset_field_dataset_id_fkey FOREIGN KEY (dataset_id) REFERENCES public.report_dataset(id) ON DELETE CASCADE;


--
-- Name: report_dataset report_dataset_owner_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_dataset
    ADD CONSTRAINT report_dataset_owner_id_fkey FOREIGN KEY (owner_id) REFERENCES public.sys_user(id) ON DELETE SET NULL;


--
-- Name: report_dataset_permission report_dataset_permission_dataset_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_dataset_permission
    ADD CONSTRAINT report_dataset_permission_dataset_id_fkey FOREIGN KEY (dataset_id) REFERENCES public.report_dataset(id) ON DELETE CASCADE;


--
-- Name: report_dataset_permission report_dataset_permission_role_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_dataset_permission
    ADD CONSTRAINT report_dataset_permission_role_id_fkey FOREIGN KEY (role_id) REFERENCES public.sys_role(id) ON DELETE CASCADE;


--
-- Name: report_definition report_definition_dataset_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_definition
    ADD CONSTRAINT report_definition_dataset_id_fkey FOREIGN KEY (dataset_id) REFERENCES public.report_dataset(id) ON DELETE SET NULL;


--
-- Name: report_header_config report_header_config_report_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_header_config
    ADD CONSTRAINT report_header_config_report_id_fkey FOREIGN KEY (report_id) REFERENCES public.report_definition(id) ON DELETE CASCADE;


--
-- Name: report_metric report_metric_dataset_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_metric
    ADD CONSTRAINT report_metric_dataset_id_fkey FOREIGN KEY (dataset_id) REFERENCES public.report_dataset(id) ON DELETE CASCADE;


--
-- Name: report_metric report_metric_owner_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.report_metric
    ADD CONSTRAINT report_metric_owner_id_fkey FOREIGN KEY (owner_id) REFERENCES public.sys_user(id) ON DELETE SET NULL;


--
-- Name: sys_menu sys_menu_parent_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sys_menu
    ADD CONSTRAINT sys_menu_parent_id_fkey FOREIGN KEY (parent_id) REFERENCES public.sys_menu(id);


--
-- Name: sys_message sys_message_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sys_message
    ADD CONSTRAINT sys_message_user_id_fkey FOREIGN KEY (user_id) REFERENCES public.sys_user(id);


--
-- Name: sys_role_category sys_role_category_category_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sys_role_category
    ADD CONSTRAINT sys_role_category_category_id_fkey FOREIGN KEY (category_id) REFERENCES public.report_category(id) ON DELETE CASCADE;


--
-- Name: sys_role_category sys_role_category_role_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sys_role_category
    ADD CONSTRAINT sys_role_category_role_id_fkey FOREIGN KEY (role_id) REFERENCES public.sys_role(id) ON DELETE CASCADE;


--
-- PostgreSQL database dump complete
--



/*
 * Copyright (C) 2026 CustomReport Authors
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Commercial
 */
package com.customreport.unit;

import com.customreport.common.BizException;
import com.customreport.infra.datasource.DynamicDataSourceManager;
import com.customreport.module.dynamicdict.entity.DynamicDict;
import com.customreport.module.dynamicdict.mapper.DynamicDictMapper;
import com.customreport.module.dynamicdict.service.DynamicDictService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import javax.sql.DataSource;
import java.lang.reflect.Method;
import java.util.*;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * DynamicDictService 单元测试 — 纯逻辑验证 (不依赖 DB / HTTP)
 *
 * 覆盖:
 * - pick: 大小写不敏感 Map 查找 (Oracle 大写列名兼容)
 * - findPathInApiTree: 递归树查找 (根/嵌套/懒加载/未找到)
 * - buildTree: 树构建 + 懒加载阈值切换
 * - loadManualOptions: JSON 解析 (含异常)
 * - isRoot / toTreeNode: 树节点工具方法
 * - validate: sourceType / sql / api 校验
 * - getLabelByValue: manual 模式端到端 (树形 fullPath 构建)
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("DynamicDictService — 动态字典核心逻辑")
class DynamicDictServiceTest {

    @Mock
    private DynamicDictMapper dictMapper;

    @Mock
    private ObjectMapper objectMapper;

    @Mock
    private DataSource dataSource;

    @Mock
    private DynamicDataSourceManager dynamicDataSourceManager;

    private DynamicDictService service;

    @BeforeEach
    void setUp() {
        service = new DynamicDictService(dictMapper, objectMapper, dataSource, dynamicDataSourceManager);
    }

    // ===== 反射调用 private 方法 =====

    private Object invokePick(Map<String, Object> row, String key) throws Exception {
        Method m = DynamicDictService.class.getDeclaredMethod("pick", Map.class, String.class);
        m.setAccessible(true);
        return m.invoke(null, row, key);
    }

    @SuppressWarnings("unchecked")
    private List<String> invokeFindPath(String code, List<Map<String, Object>> nodes,
                                        String targetValue, String idCol, String labelCol) throws Exception {
        Method m = DynamicDictService.class.getDeclaredMethod("findPathInApiTree",
                String.class, List.class, String.class, String.class, String.class);
        m.setAccessible(true);
        return (List<String>) m.invoke(service, code, nodes, targetValue, idCol, labelCol);
    }

    private Object invokeBuildTree(DynamicDict d, List<Map<String, Object>> rows, Object parentId) throws Exception {
        Method m = DynamicDictService.class.getDeclaredMethod("buildTree",
                DynamicDict.class, List.class, Object.class);
        m.setAccessible(true);
        return m.invoke(service, d, rows, parentId);
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> invokeLoadManualOptions(DynamicDict d) throws Exception {
        Method m = DynamicDictService.class.getDeclaredMethod("loadManualOptions", DynamicDict.class);
        m.setAccessible(true);
        try {
            return (List<Map<String, Object>>) m.invoke(service, d);
        } catch (java.lang.reflect.InvocationTargetException e) {
            if (e.getCause() instanceof RuntimeException re) throw re;
            throw e;
        }
    }

    private boolean invokeIsRoot(Map<String, Object> row, String parentCol, String rootValue) throws Exception {
        Method m = DynamicDictService.class.getDeclaredMethod("isRoot", Map.class, String.class, String.class);
        m.setAccessible(true);
        return (boolean) m.invoke(service, row, parentCol, rootValue);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> invokeToTreeNode(Map<String, Object> row, String idCol, String labelCol, boolean hasChildren) throws Exception {
        Method m = DynamicDictService.class.getDeclaredMethod("toTreeNode",
                Map.class, String.class, String.class, boolean.class);
        m.setAccessible(true);
        return (Map<String, Object>) m.invoke(service, row, idCol, labelCol, hasChildren);
    }

    // ===== pick: 大小写不敏感 Map 查找 =====

    @Nested
    @DisplayName("pick — 大小写不敏感 Map 查找")
    class PickTest {

        @Test
        @DisplayName("精确匹配")
        void exactMatch() throws Exception {
            Map<String, Object> row = new HashMap<>();
            row.put("aar001", "360000000000");
            assertThat(invokePick(row, "aar001")).isEqualTo("360000000000");
        }

        @Test
        @DisplayName("大小写不敏感: Oracle 大写列名")
        void caseInsensitiveOracle() throws Exception {
            Map<String, Object> row = new HashMap<>();
            row.put("AAR001", "360000000000");
            assertThat(invokePick(row, "aar001")).isEqualTo("360000000000");
            assertThat(invokePick(row, "AAR001")).isEqualTo("360000000000");
            assertThat(invokePick(row, "Aar001")).isEqualTo("360000000000");
        }

        @Test
        @DisplayName("null row 或 null key 返回 null")
        void nullSafety() throws Exception {
            assertThat(invokePick(null, "id")).isNull();
            assertThat(invokePick(new HashMap<>(), null)).isNull();
        }

        @Test
        @DisplayName("key 不存在返回 null")
        void keyNotFound() throws Exception {
            Map<String, Object> row = new HashMap<>();
            row.put("id", 1);
            assertThat(invokePick(row, "name")).isNull();
        }
    }

    // ===== findPathInApiTree: 递归树查找 =====

    @Nested
    @DisplayName("findPathInApiTree — 递归树查找")
    class FindPathInApiTreeTest {

        @Test
        @DisplayName("目标在根层级: 返回单元素路径")
        void targetAtRoot() throws Exception {
            List<Map<String, Object>> nodes = new ArrayList<>();
            nodes.add(node("0", "全国", null, false));
            nodes.add(node("110000000000", "北京市", "0", false));

            List<String> path = invokeFindPath("region", nodes, "110000000000", "value", "label");
            assertThat(path).containsExactly("北京市");
        }

        @Test
        @DisplayName("目标在预加载的嵌套 children 中")
        void targetInPreLoadedChildren() throws Exception {
            // 全国 → 江西省 → 抚州市 (正确嵌套: 全国.children = [江西省], 江西省.children = [抚州市])
            Map<String, Object> fuzhou = node("361000000000", "抚州市", "360000000000", false);
            Map<String, Object> jiangxi = node("360000000000", "江西省", "0", false);
            jiangxi.put("children", List.of(fuzhou));
            Map<String, Object> country = node("0", "全国", null, false);
            country.put("children", List.of(jiangxi));

            List<String> path = invokeFindPath("region", List.of(country), "361000000000", "value", "label");
            assertThat(path).containsExactly("全国", "江西省", "抚州市");
        }

        @Test
        @DisplayName("深层嵌套: 3 层以上路径")
        void deepNesting() throws Exception {
            // 全国 → 江西省 → 抚州市 → 临川区
            Map<String, Object> linchuan = node("361002000000", "临川区", "361000000000", false);
            Map<String, Object> fuzhou = node("361000000000", "抚州市", "360000000000", false);
            fuzhou.put("children", List.of(linchuan));
            Map<String, Object> jiangxi = node("360000000000", "江西省", "0", false);
            jiangxi.put("children", List.of(fuzhou));
            Map<String, Object> country = node("0", "全国", null, false);
            country.put("children", List.of(jiangxi));

            List<String> path = invokeFindPath("region", List.of(country), "361002000000", "value", "label");
            assertThat(path).containsExactly("全国", "江西省", "抚州市", "临川区");
        }

        @Test
        @DisplayName("目标未找到: 返回 null")
        void targetNotFound() throws Exception {
            List<Map<String, Object>> nodes = new ArrayList<>();
            nodes.add(node("0", "全国", null, false));

            List<String> path = invokeFindPath("region", nodes, "999999999999", "value", "label");
            assertThat(path).isNull();
        }

        @Test
        @DisplayName("空节点列表: 返回 null")
        void emptyNodes() throws Exception {
            List<String> path = invokeFindPath("region", new ArrayList<>(), "any", "value", "label");
            assertThat(path).isNull();
        }

        @Test
        @DisplayName("hasChildren=true 但 children 未加载: 触发懒加载")
        void lazyLoadChildren() throws Exception {
            // 全国 hasChildren=true, children 未加载
            // 懒加载返回 [江西省(含抚州市)]
            Map<String, Object> fuzhou = node("361000000000", "抚州市", "360000000000", false);
            Map<String, Object> jiangxi = node("360000000000", "江西省", "0", false);
            jiangxi.put("children", List.of(fuzhou));

            Map<String, Object> country = node("0", "全国", null, true); // hasChildren=true

            // spy service, 拦截 loadOptions 调用
            DynamicDictService spy = spy(service);
            doReturn(List.of(jiangxi)).when(spy).loadOptions("region", "0", null, null);

            Method m = DynamicDictService.class.getDeclaredMethod("findPathInApiTree",
                    String.class, List.class, String.class, String.class, String.class);
            m.setAccessible(true);
            @SuppressWarnings("unchecked")
            List<String> path = (List<String>) m.invoke(spy, "region", List.of(country),
                    "361000000000", "value", "label");

            assertThat(path).containsExactly("全国", "江西省", "抚州市");
        }

        @Test
        @DisplayName("懒加载但子节点中未找到目标: 返回 null")
        void lazyLoadNotFound() throws Exception {
            Map<String, Object> country = node("0", "全国", null, true);

            DynamicDictService spy = spy(service);
            // 懒加载返回江西省 (无抚州)
            Map<String, Object> jiangxi = node("360000000000", "江西省", "0", false);
            doReturn(List.of(jiangxi)).when(spy).loadOptions("region", "0", null, null);

            Method m = DynamicDictService.class.getDeclaredMethod("findPathInApiTree",
                    String.class, List.class, String.class, String.class, String.class);
            m.setAccessible(true);
            @SuppressWarnings("unchecked")
            List<String> path = (List<String>) m.invoke(spy, "region", List.of(country),
                    "999999999999", "value", "label");

            assertThat(path).isNull();
        }

        @Test
        @DisplayName("hasChildren 为字符串 'true' 也能触发懒加载")
        void hasChildrenStringTrue() throws Exception {
            Map<String, Object> country = node("0", "全国", null, false);
            country.put("hasChildren", "true"); // 字符串而非布尔

            Map<String, Object> child = node("110000000000", "北京市", "0", false);

            DynamicDictService spy = spy(service);
            doReturn(List.of(child)).when(spy).loadOptions("region", "0", null, null);

            Method m = DynamicDictService.class.getDeclaredMethod("findPathInApiTree",
                    String.class, List.class, String.class, String.class, String.class);
            m.setAccessible(true);
            @SuppressWarnings("unchecked")
            List<String> path = (List<String>) m.invoke(spy, "region", List.of(country),
                    "110000000000", "value", "label");

            assertThat(path).containsExactly("全国", "北京市");
        }
    }

    // ===== buildTree: 树构建 + 懒加载阈值 =====

    @Nested
    @DisplayName("buildTree — 树构建与懒加载阈值")
    class BuildTreeTest {

        @Test
        @DisplayName("全量构建: rows < 阈值, 构建完整树")
        void fullTreeBuild() throws Exception {
            DynamicDict d = new DynamicDict();
            d.setTreeIdCol("id");
            d.setTreeParentCol("parent_id");
            d.setTreeLabelCol("name");
            d.setTreeRootValue("0");
            d.setLazyThreshold(100);

            List<Map<String, Object>> rows = new ArrayList<>();
            rows.add(row("id", 1, "name", "根1", "parent_id", "0"));
            rows.add(row("id", 2, "name", "子1-1", "parent_id", 1));
            rows.add(row("id", 3, "name", "子1-2", "parent_id", 1));
            rows.add(row("id", 4, "name", "根2", "parent_id", "0"));

            @SuppressWarnings("unchecked")
            List<Map<String, Object>> tree = (List<Map<String, Object>>) invokeBuildTree(d, rows, null);

            assertThat(tree).hasSize(2); // 根1, 根2
            assertThat(tree.get(0).get("label")).isEqualTo("根1");
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> children = (List<Map<String, Object>>) tree.get(0).get("children");
            assertThat(children).hasSize(2);
            assertThat(children.get(0).get("label")).isEqualTo("子1-1");
        }

        @Test
        @DisplayName("懒加载模式: rows > 阈值, 只返回根节点 + hasChildren=true")
        void lazyModeWhenExceedsThreshold() throws Exception {
            DynamicDict d = new DynamicDict();
            d.setTreeIdCol("id");
            d.setTreeParentCol("parent_id");
            d.setTreeLabelCol("name");
            d.setTreeRootValue("0");
            d.setLazyThreshold(2); // 阈值=2

            List<Map<String, Object>> rows = new ArrayList<>();
            rows.add(row("id", 1, "name", "根1", "parent_id", "0"));
            rows.add(row("id", 2, "name", "子1-1", "parent_id", 1));
            rows.add(row("id", 3, "name", "子1-2", "parent_id", 1)); // 3条 > 2

            @SuppressWarnings("unchecked")
            List<Map<String, Object>> tree = (List<Map<String, Object>>) invokeBuildTree(d, rows, null);

            assertThat(tree).hasSize(1); // 只有根1
            assertThat(tree.get(0).get("label")).isEqualTo("根1");
            assertThat(tree.get(0).get("hasChildren")).isEqualTo(true);
            assertThat(tree.get(0).get("children")).isNull(); // 懒加载不带 children
        }

        @Test
        @DisplayName("懒加载模式 parentId!=null: 返回该父的直接子节点")
        void lazyLoadByParentId() throws Exception {
            DynamicDict d = new DynamicDict();
            d.setTreeIdCol("id");
            d.setTreeParentCol("parent_id");
            d.setTreeLabelCol("name");
            d.setTreeRootValue("0");
            d.setLazyThreshold(2);

            List<Map<String, Object>> rows = new ArrayList<>();
            rows.add(row("id", 1, "name", "根1", "parent_id", "0"));
            rows.add(row("id", 2, "name", "子1-1", "parent_id", 1));
            rows.add(row("id", 3, "name", "子1-2", "parent_id", 1));

            @SuppressWarnings("unchecked")
            List<Map<String, Object>> children = (List<Map<String, Object>>) invokeBuildTree(d, rows, 1);

            assertThat(children).hasSize(2);
            assertThat(children.get(0).get("label")).isEqualTo("子1-1");
            assertThat(children.get(1).get("label")).isEqualTo("子1-2");
            assertThat(children.get(0).get("hasChildren")).isEqualTo(true);
        }

        @Test
        @DisplayName("默认列名: idCol/parentCol/labelCol 为 null 时用默认值")
        void defaultColumnNames() throws Exception {
            DynamicDict d = new DynamicDict();
            d.setTreeRootValue("0");
            d.setLazyThreshold(100);
            // idCol/parentCol/labelCol 都为 null → 默认 id / parent_id / name

            List<Map<String, Object>> rows = new ArrayList<>();
            rows.add(row("id", 1, "name", "根1", "parent_id", "0"));

            @SuppressWarnings("unchecked")
            List<Map<String, Object>> tree = (List<Map<String, Object>>) invokeBuildTree(d, rows, null);

            assertThat(tree).hasSize(1);
            assertThat(tree.get(0).get("value")).isEqualTo(1);
            assertThat(tree.get(0).get("label")).isEqualTo("根1");
        }
    }

    // ===== isRoot / toTreeNode =====

    @Nested
    @DisplayName("isRoot / toTreeNode — 树节点工具")
    class TreeNodeUtilsTest {

        @Test
        @DisplayName("isRoot: parent 为 null 返回 true")
        void isRootNullParent() throws Exception {
            Map<String, Object> row = new HashMap<>();
            row.put("parent_id", null);
            assertThat(invokeIsRoot(row, "parent_id", "0")).isTrue();
        }

        @Test
        @DisplayName("isRoot: parent 等于 rootValue 返回 true")
        void isRootEqualsRootValue() throws Exception {
            Map<String, Object> row = new HashMap<>();
            row.put("parent_id", "0");
            assertThat(invokeIsRoot(row, "parent_id", "0")).isTrue();
        }

        @Test
        @DisplayName("isRoot: parent 不等于 rootValue 返回 false")
        void isRootNotRoot() throws Exception {
            Map<String, Object> row = new HashMap<>();
            row.put("parent_id", "1");
            assertThat(invokeIsRoot(row, "parent_id", "0")).isFalse();
        }

        @Test
        @DisplayName("isRoot: rootValue='null' 字符串, parent 为 null 时匹配")
        void isRootRootValueNullString() throws Exception {
            Map<String, Object> row = new HashMap<>();
            row.put("parent_id", null);
            assertThat(invokeIsRoot(row, "parent_id", "null")).isTrue();
        }

        @Test
        @DisplayName("toTreeNode: 保留 row 的其他字段")
        void toTreeNodeKeepsExtraFields() throws Exception {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", 1);
            row.put("name", "节点1");
            row.put("parent_id", "0");
            row.put("extra_field", "保留我");

            Map<String, Object> node = invokeToTreeNode(row, "id", "name", true);

            assertThat(node.get("value")).isEqualTo(1);
            assertThat(node.get("label")).isEqualTo("节点1");
            assertThat(node.get("hasChildren")).isEqualTo(true);
            assertThat(node.get("extra_field")).isEqualTo("保留我");
            // id/name 被替换为 value/label, 不重复
            assertThat(node).doesNotContainKey("id");
            assertThat(node).doesNotContainKey("name");
        }
    }

    // ===== loadManualOptions: JSON 解析 =====

    @Nested
    @DisplayName("loadManualOptions — 手动模式 JSON 解析")
    class LoadManualOptionsTest {

        @Test
        @DisplayName("manualOptions 为 null: 返回空列表")
        void nullManualOptions() throws Exception {
            DynamicDict d = new DynamicDict();
            d.setManualOptions(null);
            assertThat(invokeLoadManualOptions(d)).isEmpty();
        }

        @Test
        @DisplayName("manualOptions 为空字符串: 返回空列表")
        void blankManualOptions() throws Exception {
            DynamicDict d = new DynamicDict();
            d.setManualOptions("");
            assertThat(invokeLoadManualOptions(d)).isEmpty();
        }

        @Test
        @DisplayName("有效 JSON: 返回解析后的列表")
        void validJson() throws Exception {
            DynamicDict d = new DynamicDict();
            d.setCode("gender");
            d.setManualOptions("[{\"value\":1,\"label\":\"男\"},{\"value\":2,\"label\":\"女\"}]");

            List<Map<String, Object>> expected = new ArrayList<>();
            Map<String, Object> m1 = new LinkedHashMap<>();
            m1.put("value", 1);
            m1.put("label", "男");
            Map<String, Object> m2 = new LinkedHashMap<>();
            m2.put("value", 2);
            m2.put("label", "女");
            expected.add(m1);
            expected.add(m2);

            when(objectMapper.readValue(eq(d.getManualOptions()), any(com.fasterxml.jackson.core.type.TypeReference.class)))
                    .thenReturn(expected);

            List<Map<String, Object>> result = invokeLoadManualOptions(d);
            assertThat(result).hasSize(2);
            assertThat(result.get(0).get("label")).isEqualTo("男");
        }

        @Test
        @DisplayName("JSON 解析异常: 抛 BizException")
        void invalidJsonThrowsBizException() throws Exception {
            DynamicDict d = new DynamicDict();
            d.setCode("bad");
            d.setManualOptions("not-a-json");

            when(objectMapper.readValue(any(String.class), any(com.fasterxml.jackson.core.type.TypeReference.class)))
                    .thenThrow(new com.fasterxml.jackson.core.JsonParseException(null, "bad json"));

            assertThatThrownBy(() -> invokeLoadManualOptions(d))
                    .isInstanceOf(BizException.class)
                    .hasMessageContaining("manual_options JSON 解析失败");
        }
    }

    // ===== validate: 校验规则 (通过 create 调用) =====

    @Nested
    @DisplayName("validate — 字典校验规则")
    class ValidateTest {

        @Test
        @DisplayName("编码为空: 抛 BizException")
        void blankCode() {
            DynamicDict d = new DynamicDict();
            d.setCode("");
            d.setName("测试");
            assertThatThrownBy(() -> service.create(d))
                    .isInstanceOf(BizException.class)
                    .hasMessageContaining("字典编码不能为空");
        }

        @Test
        @DisplayName("名称为空: 抛 BizException")
        void blankName() {
            DynamicDict d = new DynamicDict();
            d.setCode("test");
            d.setName("");
            assertThatThrownBy(() -> service.create(d))
                    .isInstanceOf(BizException.class)
                    .hasMessageContaining("字典名称不能为空");
        }

        @Test
        @DisplayName("非法 sourceType: 抛 BizException")
        void invalidSourceType() {
            DynamicDict d = new DynamicDict();
            d.setCode("test");
            d.setName("测试");
            d.setSourceType("invalid");
            assertThatThrownBy(() -> service.create(d))
                    .isInstanceOf(BizException.class)
                    .hasMessageContaining("source_type 必须是 sql / manual / api");
        }

        @Test
        @DisplayName("SQL 模式缺数据源: 抛 BizException")
        void sqlMissingDatasource() {
            DynamicDict d = new DynamicDict();
            d.setCode("test");
            d.setName("测试");
            d.setSourceType("sql");
            d.setSqlTemplate("SELECT 1");
            // datasourceId 为 null
            assertThatThrownBy(() -> service.create(d))
                    .isInstanceOf(BizException.class)
                    .hasMessageContaining("SQL 模式必须选择数据源");
        }

        @Test
        @DisplayName("SQL 模式缺模板: 抛 BizException")
        void sqlMissingTemplate() {
            DynamicDict d = new DynamicDict();
            d.setCode("test");
            d.setName("测试");
            d.setSourceType("sql");
            d.setDatasourceId(1L);
            // sqlTemplate 为 null
            assertThatThrownBy(() -> service.create(d))
                    .isInstanceOf(BizException.class)
                    .hasMessageContaining("SQL 模板不能为空");
        }

        @Test
        @DisplayName("API 模式缺 URL: 抛 BizException")
        void apiMissingUrl() {
            DynamicDict d = new DynamicDict();
            d.setCode("test");
            d.setName("测试");
            d.setSourceType("api");
            // apiUrl 为 null
            assertThatThrownBy(() -> service.create(d))
                    .isInstanceOf(BizException.class)
                    .hasMessageContaining("API 模式必须配置 API URL");
        }

        @Test
        @DisplayName("合法 manual 模式: create 成功, 默认值填充")
        void validManual() {
            DynamicDict d = new DynamicDict();
            d.setCode("gender");
            d.setName("性别");
            d.setSourceType("manual");
            d.setManualOptions("[{\"value\":1,\"label\":\"男\"}]");

            service.create(d);

            assertThat(d.getStatus()).isEqualTo(1);
            assertThat(d.getCacheSeconds()).isEqualTo(300);
            assertThat(d.getLazyThreshold()).isEqualTo(500);
            assertThat(d.getKeywordParam()).isEqualTo("keyword");
            verify(dictMapper).insert(d);
        }

        @Test
        @DisplayName("sourceType 为 null: 跳过校验 (update 场景只改名称)")
        void nullSourceTypeSkipsValidation() {
            DynamicDict d = new DynamicDict();
            d.setCode("test");
            d.setName("只改名称");
            d.setSourceType(null); // update 场景
            service.create(d);
            verify(dictMapper).insert(d);
        }
    }

    // ===== getLabelByValue: manual 模式端到端 =====

    @Nested
    @DisplayName("getLabelByValue — manual 模式标签查询")
    class GetLabelByValueTest {

        @Test
        @DisplayName("树形 manual: 返回 fullPath (从目标到根的父链, 不含根节点本身)")
        void manualTreeFullPath() throws Exception {
            DynamicDict d = new DynamicDict();
            d.setId(1L);
            d.setCode("region");
            d.setName("区划");
            d.setStatus(1);
            d.setSourceType("manual");
            d.setTreeMode(true);
            d.setTreeIdCol("value");
            d.setTreeParentCol("parent");
            d.setTreeLabelCol("label");
            d.setTreeRootValue("0");
            d.setManualOptions("[{\"value\":\"0\",\"label\":\"全国\",\"parent\":\"0\"}," +
                    "{\"value\":\"360000\",\"label\":\"江西省\",\"parent\":\"0\"}," +
                    "{\"value\":\"361000\",\"label\":\"抚州市\",\"parent\":\"360000\"}]");

            when(dictMapper.selectOne(any())).thenReturn(d);

            List<Map<String, Object>> parsed = new ArrayList<>();
            parsed.add(row("value", "0", "label", "全国", "parent", "0"));
            parsed.add(row("value", "360000", "label", "江西省", "parent", "0"));
            parsed.add(row("value", "361000", "label", "抚州市", "parent", "360000"));
            when(objectMapper.readValue(eq(d.getManualOptions()), any(com.fasterxml.jackson.core.type.TypeReference.class)))
                    .thenReturn(parsed);

            Map<String, Object> result = service.getLabelByValue("region", "361000");

            assertThat(result).isNotNull();
            assertThat(result.get("value")).isEqualTo("361000");
            assertThat(result.get("label")).isEqualTo("抚州市");
            // 根节点 "全国" 的 parent="0" 等于 rootValue, 循环中断, 不含在路径中
            assertThat(result.get("fullPath")).isEqualTo("江西省 / 抚州市");
        }

        @Test
        @DisplayName("非树形 manual: 只返回 value + label, 无 fullPath")
        void manualNonTree() throws Exception {
            DynamicDict d = new DynamicDict();
            d.setId(1L);
            d.setCode("gender");
            d.setName("性别");
            d.setStatus(1);
            d.setSourceType("manual");
            d.setTreeMode(false);
            d.setTreeIdCol("value");  // 手动指定列名, 默认是 "id"
            d.setTreeLabelCol("label");
            d.setManualOptions("[{\"value\":1,\"label\":\"男\"},{\"value\":2,\"label\":\"女\"}]");

            when(dictMapper.selectOne(any())).thenReturn(d);

            List<Map<String, Object>> parsed = new ArrayList<>();
            parsed.add(row("value", 1, "label", "男"));
            parsed.add(row("value", 2, "label", "女"));
            when(objectMapper.readValue(eq(d.getManualOptions()), any(com.fasterxml.jackson.core.type.TypeReference.class)))
                    .thenReturn(parsed);

            Map<String, Object> result = service.getLabelByValue("gender", "2");

            assertThat(result).isNotNull();
            assertThat(result.get("value")).isEqualTo("2");
            assertThat(result.get("label")).isEqualTo("女");
            assertThat(result).doesNotContainKey("fullPath");
        }

        @Test
        @DisplayName("value 未找到: 返回 null")
        void valueNotFound() throws Exception {
            DynamicDict d = new DynamicDict();
            d.setId(1L);
            d.setCode("gender");
            d.setName("性别");
            d.setStatus(1);
            d.setSourceType("manual");
            d.setTreeMode(false);
            d.setManualOptions("[{\"value\":1,\"label\":\"男\"}]");

            when(dictMapper.selectOne(any())).thenReturn(d);

            List<Map<String, Object>> parsed = new ArrayList<>();
            parsed.add(row("value", 1, "label", "男"));
            when(objectMapper.readValue(eq(d.getManualOptions()), any(com.fasterxml.jackson.core.type.TypeReference.class)))
                    .thenReturn(parsed);

            Map<String, Object> result = service.getLabelByValue("gender", "999");
            assertThat(result).isNull();
        }

        @Test
        @DisplayName("字典已禁用: 抛 BizException")
        void disabledDict() {
            DynamicDict d = new DynamicDict();
            d.setId(1L);
            d.setCode("disabled");
            d.setName("已禁用");
            d.setStatus(0); // 禁用
            d.setSourceType("manual");

            when(dictMapper.selectOne(any())).thenReturn(d);

            assertThatThrownBy(() -> service.getLabelByValue("disabled", "1"))
                    .isInstanceOf(BizException.class)
                    .hasMessageContaining("字典已禁用");
        }

        @Test
        @DisplayName("value 为 null: 返回 null")
        void nullValue() {
            when(dictMapper.selectOne(any())).thenReturn(null);
            // value=null 在查 dict 之前就返回
            // 但实际上 getByCode 会先调, 这里只测 value null 的快速返回路径
            // 需要让 dictMapper 返回有效字典才能走到 value 检查
            // 但 value=null 在方法开头就 return 了, 不会调 mapper
            Map<String, Object> result = service.getLabelByValue("any", null);
            assertThat(result).isNull();
        }
    }

    // ===== 辅助方法 =====

    /** 构造一个树节点 Map */
    private Map<String, Object> node(String value, String label, String parentId, boolean hasChildren) {
        Map<String, Object> n = new LinkedHashMap<>();
        n.put("value", value);
        n.put("label", label);
        if (parentId != null) n.put("parent_id", parentId);
        if (hasChildren) n.put("hasChildren", true);
        return n;
    }

    /** 构造一行数据 (可变参数 key1, val1, key2, val2, ...) */
    private Map<String, Object> row(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }
}

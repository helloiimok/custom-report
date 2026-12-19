package com.customreport.unit;

import com.customreport.module.columndict.entity.ReportColumnDict;
import com.customreport.module.columndict.mapper.ReportColumnDictMapper;
import com.customreport.module.columndict.service.ReportColumnDictService;
import com.customreport.common.contract.ReportColumnDictConfig;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class ReportColumnDictConfigServiceTest {

    @Test
    void listConfigsKeepsExistingJsonFieldsAndMapperOrder() {
        ReportColumnDict first = config(31L, 9L, "gender", "gender_dict", null, 2);
        ReportColumnDict second = config(32L, 9L, "created", null, "yyyy-MM", 5);
        ReportColumnDictMapper mapper = mock(ReportColumnDictMapper.class);
        when(mapper.selectByReportId(9L)).thenReturn(List.of(first, second));
        ReportColumnDictService service = service(mapper);

        List<ReportColumnDictConfig> actual = service.listConfigs(9L);

        assertThat(actual).containsExactly(
                new ReportColumnDictConfig(31L, 9L, "gender", "gender_dict", null, 2),
                new ReportColumnDictConfig(32L, 9L, "created", null, "yyyy-MM", 5));
    }

    @Test
    void replaceConfigsDeletesOldRowsFiltersInvalidItemsAndResetsOwnershipAndOrder() {
        ReportColumnDictMapper mapper = mock(ReportColumnDictMapper.class);
        ReportColumnDictService service = service(mapper);
        List<ReportColumnDictConfig> items = List.of(
                new ReportColumnDictConfig(700L, 800L, "first", "dict_a", null, 88),
                new ReportColumnDictConfig(701L, 801L, "   ", "dict_b", null, 89),
                new ReportColumnDictConfig(702L, 802L, "no-config", null, null, 90),
                new ReportColumnDictConfig(703L, 803L, "last", null, "yyyy", 91));

        service.replaceConfigs(9L, items);

        verify(mapper).deleteByReportId(9L);
        ArgumentCaptor<ReportColumnDict> inserted = ArgumentCaptor.forClass(ReportColumnDict.class);
        verify(mapper, times(2)).insert(inserted.capture());
        assertThat(inserted.getAllValues()).extracting(ReportColumnDict::getId)
                .containsExactly(null, null);
        assertThat(inserted.getAllValues()).extracting(ReportColumnDict::getReportId)
                .containsExactly(9L, 9L);
        assertThat(inserted.getAllValues()).extracting(ReportColumnDict::getColumnName)
                .containsExactly("first", "last");
        assertThat(inserted.getAllValues()).extracting(ReportColumnDict::getSortOrder)
                .containsExactly(0, 1);
    }

    @Test
    void replaceConfigsWithNullItemsClearsExistingRows() {
        ReportColumnDictMapper mapper = mock(ReportColumnDictMapper.class);
        ReportColumnDictService service = service(mapper);

        service.replaceConfigs(9L, null);

        verify(mapper).deleteByReportId(9L);
        verify(mapper, never()).insert(any(ReportColumnDict.class));
    }

    @Test
    void configJsonRetainsTheExistingSixFieldShape() throws Exception {
        ReportColumnDictConfig config = new ReportColumnDictConfig(
                31L, 9L, "gender", "gender_dict", null, 2);

        assertThat(new ObjectMapper().writeValueAsString(config))
                .isEqualTo("{\"id\":31,\"reportId\":9,\"columnName\":\"gender\",\"dictCode\":\"gender_dict\",\"dateFormat\":null,\"sortOrder\":2}");
    }

    private static ReportColumnDictService service(ReportColumnDictMapper mapper) {
        return new ReportColumnDictService(mapper, null, new ObjectMapper());
    }

    private static ReportColumnDict config(Long id, Long reportId, String columnName,
                                           String dictCode, String dateFormat, Integer sortOrder) {
        ReportColumnDict result = new ReportColumnDict();
        result.setId(id);
        result.setReportId(reportId);
        result.setColumnName(columnName);
        result.setDictCode(dictCode);
        result.setDateFormat(dateFormat);
        result.setSortOrder(sortOrder);
        return result;
    }
}

package com.uuorb.journal.controller;

import com.uuorb.journal.controller.vo.ChartsDataNode;
import com.uuorb.journal.controller.vo.DailyStatsNode;
import com.uuorb.journal.controller.vo.Result;
import com.uuorb.journal.mapper.ChartsMapper;
import com.uuorb.journal.service.ActivityService;
import com.uuorb.journal.service.ExpenseService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChartsControllerTest {

    @Mock
    private ChartsMapper chartsMapper;

    @Mock
    private ActivityService activityService;

    @Mock
    private ExpenseService expenseService;

    @InjectMocks
    private ChartsController controller;

    @Test
    void getCalendarUsesMonthBoundaries() {
        DailyStatsNode node =
                new DailyStatsNode("2026-12-12", BigDecimal.TEN, BigDecimal.ONE);
        when(activityService.hasQueryPermission(any())).thenReturn(true);
        when(chartsMapper.queryCalendar(
                eq("activity"),
                eq(LocalDateTime.of(2026, 12, 1, 0, 0)),
                eq(LocalDateTime.of(2027, 1, 1, 0, 0))
        )).thenReturn(List.of(node));

        Result result = controller.getCalendar("activity", "2026-12", "user");

        assertEquals(0, result.getCode());
        assertEquals(List.of(node), result.getData());
    }

    @Test
    void getCalendarRejectsInvalidMonthBeforeQuerying() {
        when(activityService.hasQueryPermission(any())).thenReturn(true);

        Result result = controller.getCalendar("activity", "2026-13", "user");

        assertEquals(-400, result.getCode());
        verify(chartsMapper, never()).queryCalendar(any(), any(), any());
    }

    @Test
    void getCalendarRejectsInaccessibleActivity() {
        when(activityService.hasQueryPermission(any())).thenReturn(false);

        Result result = controller.getCalendar("activity", "2026-12", "user");

        assertEquals(405, result.getCode());
        verify(chartsMapper, never()).queryCalendar(any(), any(), any());
    }

    @Test
    void getLastWeekChartsFillsMissingDays() {
        LocalDate startDate = LocalDate.now().minusDays(13);
        String firstDay = ChartsController.orderedDayNames(startDate).get(0);
        ChartsDataNode monday = new ChartsDataNode();
        monday.setName(firstDay);
        monday.setValue(BigDecimal.ONE);
        when(activityService.hasQueryPermission(any())).thenReturn(true);
        when(chartsMapper.queryLastWeek(eq("activity"), any(), any()))
            .thenReturn(List.of(monday));

        Result result = controller.getLastWeekCharts("activity", "user");

        assertEquals(0, result.getCode());
        assertEquals(7, ((List<?>) result.getData()).size());
        assertEquals(firstDay, ((ChartsDataNode) ((List<?>) result.getData()).get(0)).getName());
    }

    @Test
    void getWeeklyChartsAlwaysReturnsSevenChronologicalZeroFilledDays() {
        when(chartsMapper.queryWeekly(eq("activity"), any(), any())).thenReturn(List.of());

        Result result = controller.getWeeklyCharts("activity");

        assertEquals(0, result.getCode());
        List<ChartsDataNode> data = (List<ChartsDataNode>) result.getData();
        assertEquals(7, data.size());
        assertEquals(
            ChartsController.orderedDayNames(LocalDate.now().minusDays(6)),
            data.stream().map(ChartsDataNode::getName).toList()
        );
        assertTrue(data.stream().allMatch(item -> BigDecimal.ZERO.compareTo(item.getValue()) == 0));
    }
}

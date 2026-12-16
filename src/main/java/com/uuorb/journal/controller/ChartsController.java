package com.uuorb.journal.controller;

import com.alibaba.excel.EasyExcel;
import com.alibaba.fastjson.JSON;
import com.github.pagehelper.PageInfo;
import com.uuorb.journal.annotation.Authorization;
import com.uuorb.journal.annotation.Log;
import com.uuorb.journal.annotation.UserId;
import com.uuorb.journal.controller.vo.ChartsDataNode;
import com.uuorb.journal.controller.vo.Result;
import com.uuorb.journal.mapper.ChartsMapper;
import com.uuorb.journal.model.Expense;
import com.uuorb.journal.model.Activity;
import com.uuorb.journal.service.ActivityService;
import com.uuorb.journal.service.ExpenseService;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.*;

@Slf4j
@RestController
@RequestMapping("/charts")
public class ChartsController {

    @Resource
    ChartsMapper chartsMapper;
    @Resource
    ExpenseService expenseService;
    @Resource
    ActivityService activityService;

    private static final List<String> WEEKDAY_NAMES =
        List.of("周一", "周二", "周三", "周四", "周五", "周六", "周日");

    static List<String> orderedDayNames(LocalDate startDate) {
        List<String> result = new ArrayList<>(7);
        for (int i = 0; i < 7; i++) {
            LocalDate date = startDate.plusDays(i);
            result.add(WEEKDAY_NAMES.get(date.getDayOfWeek().getValue() - 1));
        }
        return result;
    }

    private List<ChartsDataNode> completeWeek(
        List<ChartsDataNode> source,
        List<String> orderedDays
    ) {
        List<ChartsDataNode> result =
            source == null ? new ArrayList<>() : new ArrayList<>(source);
        for (String day : orderedDays) {
            if (result.stream().noneMatch(item -> day.equals(item.getName()))) {
                ChartsDataNode missing = new ChartsDataNode();
                missing.setName(day);
                missing.setValue(BigDecimal.ZERO);
                result.add(missing);
            }
        }
        result.sort(Comparator.comparingInt(item -> orderedDays.indexOf(item.getName())));
        return result;
    }

    @Log

    @Authorization
    @GetMapping("/weekly/{activityId}")
    Result getWeeklyCharts(@PathVariable("activityId") String activityId) {
        getInfo(activityId);
        LocalDate today = LocalDate.now();
        LocalDate startDate = today.minusDays(6);
        List<String> orderedDays = orderedDayNames(startDate);
        List<ChartsDataNode> chartsDataNodes = chartsMapper.queryWeekly(
            activityId,
            startDate.atStartOfDay(),
            today.plusDays(1).atStartOfDay()
        );
        return Result.ok(completeWeek(chartsDataNodes, orderedDays));
    }

    private static void getInfo(String activityId) {
        log.info("查看可视化：activity:{}", activityId);
    }
    @Log

    @Authorization
    @GetMapping("/weekly/income/{activityId}")
    Result getWeeklyChartsIncome(@PathVariable("activityId") String activityId) {
        getInfo(activityId);
        LocalDate today = LocalDate.now();
        LocalDate startDate = today.minusDays(6);
        List<String> orderedDays = orderedDayNames(startDate);
        List<ChartsDataNode> chartsDataNodes = chartsMapper.queryWeeklyIncome(
            activityId,
            startDate.atStartOfDay(),
            today.plusDays(1).atStartOfDay()
        );
        return Result.ok(completeWeek(chartsDataNodes, orderedDays));
    }

    @Log

    @Authorization
    @GetMapping("/weekly/type/{activityId}")
    Result getWeeklyChartsGroupByType(@PathVariable("activityId") String activityId) {
        getInfo(activityId);

        LocalDate today = LocalDate.now();
        LocalDate startDate = today.minusDays(6);
        List<ChartsDataNode> chartsDataNodes = chartsMapper.queryGroupByType(
            activityId,
            startDate.atStartOfDay(),
            today.plusDays(1).atStartOfDay()
        );

        return Result.ok(chartsDataNodes);
    }

    @Authorization
    @GetMapping("/weekly/lastWeek/{activityId}")
    Result getLastWeekCharts(
            @PathVariable("activityId") String activityId,
            @UserId String userId
    ) {
        Result<Void> permissionError = checkPermission(activityId, userId);
        if (permissionError != null) {
            return permissionError;
        }

        getInfo(activityId);
        LocalDate today = LocalDate.now();
        LocalDate startDate = today.minusDays(13);
        List<ChartsDataNode> data = chartsMapper.queryLastWeek(
            activityId,
            startDate.atStartOfDay(),
            today.minusDays(6).atStartOfDay()
        );
        return Result.ok(completeWeek(data, orderedDayNames(startDate)));
    }

    @Authorization
    @GetMapping("/calendar/{activityId}")
    Result getCalendar(
            @PathVariable("activityId") String activityId,
            @RequestParam("month") String month,
            @UserId String userId
    ) {
        Result<Void> permissionError = checkPermission(activityId, userId);
        if (permissionError != null) {
            return permissionError;
        }

        YearMonth yearMonth;
        try {
            yearMonth = YearMonth.parse(month);
        } catch (DateTimeParseException e) {
            return Result.paramValidError("month 格式应为 yyyy-MM");
        }

        LocalDateTime startTime = yearMonth.atDay(1).atStartOfDay();
        LocalDateTime endTime = yearMonth.plusMonths(1).atDay(1).atStartOfDay();
        return Result.ok(chartsMapper.queryCalendar(activityId, startTime, endTime));
    }

    private Result<Void> checkPermission(String activityId, String userId) {
        Activity query = Activity.builder().activityId(activityId).userId(userId).build();
        if (!activityService.hasQueryPermission(query)) {
            return Result.error(com.uuorb.journal.constant.ResultStatus.NOT_OWN_RESOURCE);
        }
        return null;
    }

    @Log

    @Authorization
    @GetMapping("/export/{activityId}")
    public void exportExcel(HttpServletResponse response, @PathVariable("activityId") String activityId) throws IOException {//, @UserId String userId) {
        List list = expenseService.queryListUnlimited(activityId);
        // 这里注意 有同学反应使用swagger 会导致各种问题，请直接用浏览器或者用postman
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setCharacterEncoding("utf-8");
        // 这里URLEncoder.encode可以防止中文乱码 当然和easyexcel没有关系
        String fileName = URLEncoder.encode("测试", StandardCharsets.UTF_8).replaceAll("\\+", "%20");
        response.setHeader("Content-disposition", "attachment;filename*=utf-8''" + fileName + ".xlsx");
        EasyExcel.write(response.getOutputStream(), Expense.class).sheet("模板").doWrite(list);
    }

    @Log


    @GetMapping("/test")
    public String test() {
        List list = expenseService.queryListUnlimited("aca120b534f3b04eb8");
        return JSON.toJSONString(list);
    }


}

package com.uuorb.journal.controller;

import com.github.pagehelper.PageInfo;
import com.uuorb.journal.annotation.Authorization;
import com.uuorb.journal.annotation.Log;
import com.uuorb.journal.annotation.UserId;
import com.uuorb.journal.constant.ResultStatus;
import com.uuorb.journal.controller.vo.ExpenseCustomTypeVO;
import com.uuorb.journal.controller.vo.ExpenseMergeRequest;
import com.uuorb.journal.controller.vo.ExpenseMergeSuggestionVO;
import com.uuorb.journal.controller.vo.Result;
import com.uuorb.journal.exception.CustomException;
import com.uuorb.journal.model.Activity;
import com.uuorb.journal.model.Expense;
import com.uuorb.journal.model.User;
import com.uuorb.journal.service.ActivityService;
import com.uuorb.journal.service.ExpenseService;
import com.uuorb.journal.service.ExpenseTaxonomyService;
import com.uuorb.journal.service.UserService;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

@RestController
@RequestMapping("/expense")
public class ExpenseController {

    @Resource
    UserService userService;

    @Resource
    ExpenseService expenseService;

    @Resource
    ActivityService activityService;

    @Resource
    ExpenseTaxonomyService expenseTaxonomyService;

    @Log
    @Authorization
    @DeleteMapping("{expenseId}/{activityId}")
    Result deleteExpense(@PathVariable("expenseId") String expenseId,
                         @PathVariable("activityId") String activityId,
                         @UserId String userId) {
        // 原先既没有鉴权也没有归属校验，任何人知道这两个 id 就能删别人的账单
        Activity query = Activity.builder().activityId(activityId).userId(userId).build();
        if (!activityService.hasQueryPermission(query)) {
            return Result.error(ResultStatus.NOT_OWN_RESOURCE);
        }

        expenseService.deleteExpense(expenseId, activityId);

        return Result.ok();
    }


    /**
     * 获取自己的账单列表
     * @param activityId: 账本id
     * @param pageNum: 分页页码
     * @param userId: 用户ID，从header中取jwt解析
     * @return 账单列表
     */
    @Log
    @GetMapping("/list/{activityId}")
    Result<PageInfo<Expense>> getActivityExpenseList(
            @PathVariable("activityId") String activityId,
            @RequestParam(value = "pageNum", required = false) Integer pageNum,
            @RequestParam(value = "keyword", required = false) String keyword,
            @UserId String userId) {

        Activity query = Activity.builder().activityId(activityId).userId(userId).build();

        // 判断有没有查询权限
        boolean hasPermission = activityService.hasQueryPermission(query);
        if (!hasPermission) {
            return Result.error(ResultStatus.NOT_OWN_RESOURCE);
        }

        if (pageNum == null) {
            pageNum = 1;
        }

        // 查询
        PageInfo<Expense> pageInfo =
            expenseService.queryList(activityId, pageNum, keyword);

        return Result.ok(pageInfo);
    }

    @Log
    @Authorization
    @GetMapping("/list/{activityId}/type")
    Result<List<Expense>> getExpenseListByType(
        @PathVariable("activityId") String activityId,
        @RequestParam("type") String type,
        @UserId String userId
    ) {
        if (!hasActivityPermission(activityId, userId)) {
            return Result.error(ResultStatus.NOT_OWN_RESOURCE);
        }
        if (type == null || type.trim().isEmpty()) {
            return Result.error(ResultStatus.PARAM_VALID);
        }
        return Result.ok(expenseService.queryByType(activityId, type));
    }

    @Log
    @Authorization
    @GetMapping("/list/{activityId}/date")
    Result<List<Expense>> getExpenseListByDate(
        @PathVariable("activityId") String activityId,
        @RequestParam("date") String date,
        @UserId String userId
    ) {
        if (!hasActivityPermission(activityId, userId)) {
            return Result.error(ResultStatus.NOT_OWN_RESOURCE);
        }
        LocalDate parsedDate;
        try {
            parsedDate = LocalDate.parse(date);
        } catch (DateTimeParseException e) {
            return Result.error(ResultStatus.PARAM_VALID);
        }
        return Result.ok(expenseService.queryByDate(activityId, parsedDate));
    }

    @Log
    @Authorization
    @GetMapping("/all")
    Result<List<Expense>> getAllAccessibleExpenses(@UserId String userId) {
        return Result.ok(expenseService.queryAllAccessible(userId));
    }

    @Authorization
    @GetMapping("/custom/type/list")
    Result<List<ExpenseCustomTypeVO>> listCustomTypes(@UserId String userId) {
        return Result.ok(expenseTaxonomyService.listCustomTypes(userId));
    }

    @Authorization
    @PostMapping("/custom/type")
    Result<ExpenseCustomTypeVO> createCustomType(
        @RequestBody(required = false) ExpenseCustomTypeVO request,
        @UserId String userId
    ) throws CustomException {
        if (request == null) {
            return Result.error(ResultStatus.PARAM_VALID);
        }
        return Result.ok(expenseTaxonomyService.createCustomType(userId, request));
    }

    @Authorization
    @DeleteMapping("/custom/type")
    Result<Void> deleteCustomType(
        @RequestParam("id") Integer id,
        @UserId String userId
    ) throws CustomException {
        expenseTaxonomyService.deleteCustomType(userId, id);
        return Result.ok();
    }

    @Authorization
    @GetMapping("/merge/suggest")
    Result<List<ExpenseMergeSuggestionVO>> mergeSuggestions(@UserId String userId) {
        return Result.ok(expenseTaxonomyService.suggestions(userId));
    }

    @Authorization
    @PostMapping("/merge")
    Result<Integer> merge(
        @RequestBody(required = false) ExpenseMergeRequest request,
        @UserId String userId
    ) throws CustomException {
        if (request == null) {
            return Result.error(ResultStatus.PARAM_VALID);
        }
        return Result.ok(expenseTaxonomyService.merge(userId, request));
    }

    @Authorization
    @Log
    @PostMapping
    Result insert(@RequestBody Expense expense, @UserId String userId) {
        if (expense == null
            || expense.getActivityId() == null
            || expense.getActivityId().trim().isEmpty()
            || expense.getType() == null
            || expense.getType().trim().isEmpty()
            || expense.getLabel() == null
            || expense.getLabel().trim().isEmpty()
            || expense.getPrice() <= 0
            || (expense.getPositive() != 0 && expense.getPositive() != 1)) {
            return Result.error(ResultStatus.PARAM_VALID);
        }
        if (!hasActivityPermission(expense.getActivityId(), userId)) {
            return Result.error(ResultStatus.NOT_OWN_RESOURCE);
        }
        expense.setUserId(userId);
        expenseService.insertExpenseAndCalcRemainingBudget(expense);
        return Result.ok(expense);
    }

    @Authorization
    @Log
    @PostMapping("/current")
    Result insertCurrent(@RequestBody Expense expense, @UserId String userId) {
        expense.setUserId(userId);

        User user = userService.getUserByUserId(userId);

        String currentActivityId = user.getCurrentActivityId();

        if (currentActivityId == null) {
            return Result.error(ResultStatus.NOT_OWN_RESOURCE);
        } else {
            expense.setActivityId(user.getCurrentActivityId());
            expenseService.insertExpenseAndCalcRemainingBudget(expense);
        }

        return Result.ok(expense);
    }

    @Log
    @PatchMapping
    Result update(@RequestBody Expense expense, @UserId String userId) {
        String expenseId = expense.getExpenseId();
        String activityId = expense.getActivityId();
        // 1. 判断是否有expenseId和activityId
        if (expenseId == null
            || expenseId.trim().isEmpty()
            || activityId == null
            || activityId.trim().isEmpty()) {
            return Result.error(ResultStatus.PRIMARY_ID_MISS);
        }

        // 2. 判断活动是否存在
        Activity activity = activityService.queryActivityByActivityId(activityId);
        if (activity == null) {
            return Result.error(ResultStatus.RESOURCE_NOT_FOUND);
        }

        // 3. 判断有没有查询权限
        expense.setUserId(userId);

        Activity query = Activity.builder().activityId(expense.getActivityId()).userId(userId).build();
        boolean hasPermission = activityService.hasQueryPermission(query);
        if (!hasPermission) {
            return Result.error(ResultStatus.NOT_OWN_RESOURCE);
        }
        // 4. 判断expense是否是自己的
        // todo: 这个应该是配置项，先放开了
        //        try {
        //            expenseService.checkIsOwner(expense);
        //        } catch (CustomException e) {
        //            return Result.error(e.getCustomErrEnum());
        //        }

        expenseService.update(expense);

        return Result.ok();
    }

    private boolean hasActivityPermission(String activityId, String userId) {
        return activityService.hasQueryPermission(
            Activity.builder().activityId(activityId).userId(userId).build()
        );
    }
}

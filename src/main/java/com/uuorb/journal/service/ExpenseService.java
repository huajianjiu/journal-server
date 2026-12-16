package com.uuorb.journal.service;

import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import com.uuorb.journal.constant.ResultStatus;
import com.uuorb.journal.exception.CustomException;
import com.uuorb.journal.mapper.ExpenseMapper;
import com.uuorb.journal.model.Expense;
import com.uuorb.journal.util.IDUtil;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

@Service
public class ExpenseService {

    @Resource
    ActivityService activityService;

    @Resource
    ExpenseMapper expenseMapper;

    public PageInfo queryList(String activityId, Integer pageNum) {
        return queryList(activityId, pageNum, null);
    }

    public PageInfo queryList(String activityId, Integer pageNum, String keyword) {
        PageHelper.startPage(pageNum, 20);
        List<Expense> expenseList =
            expenseMapper.queryList(activityId, normalizeKeyword(keyword));
        return new PageInfo<>(expenseList);
    }

    public List<Expense> queryListUnlimited(String activityId) {
        return expenseMapper.queryList(activityId, null);
    }

    public List<Expense> queryByType(String activityId, String type) {
        return expenseMapper.queryByType(activityId, type.trim());
    }

    public List<Expense> queryByDate(String activityId, LocalDate date) {
        return expenseMapper.queryByDate(activityId, date);
    }

    public List<Expense> queryAllAccessible(String userId) {
        return expenseMapper.queryAllAccessible(userId);
    }

    public Expense queryById(String expenseId) {
        return expenseMapper.queryById(expenseId);
    }

    @Transactional(rollbackFor = Exception.class)
    public void insertExpenseAndCalcRemainingBudget(Expense expense) {
        insertExpense(expense);
        activityService.refreshActivityRemainingBudget(expense.getActivityId());
    }

    @Transactional(rollbackFor = Exception.class)
    public void insertExpensesAndCalcRemainingBudget(List<Expense> expenses) {
        if (expenses == null || expenses.isEmpty()) {
            return;
        }
        for (Expense expense : expenses) {
            insertExpense(expense);
        }
        // 同一批账单一次刷新预算，且任一插入失败时整批回滚。
        activityService.refreshActivityRemainingBudget(expenses.get(0).getActivityId());
    }

    private void insertExpense(Expense expense) {
        expense.setExpenseId(IDUtil.expenseId());
        expenseMapper.insert(expense);
    }

    public void update(Expense expense) {
        expenseMapper.update(expense);
        //todo: 需要重新算一遍activity的余额
        activityService.refreshActivityRemainingBudget(expense.getActivityId());
    }

    public void checkIsOwner(Expense expense) throws CustomException {
        Integer count = expenseMapper.count(expense);
        if (count <= 0) {
            throw new CustomException(ResultStatus.RESOURCE_NOT_FOUND);
        }
    }

    public void deleteExpense(String expenseId, String activityId) {
        expenseMapper.delete(expenseId);
        activityService.refreshActivityRemainingBudget(activityId);

    }

    private String normalizeKeyword(String keyword) {
        return keyword == null || keyword.trim().isEmpty() ? null : keyword.trim();
    }

    // todo: 删除
}

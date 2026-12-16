package com.uuorb.journal.service;

import com.uuorb.journal.mapper.ExpenseMapper;
import com.uuorb.journal.model.Expense;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class ExpenseServiceTest {

    @Mock
    private ExpenseMapper expenseMapper;

    @Mock
    private ActivityService activityService;

    @InjectMocks
    private ExpenseService expenseService;

    @Test
    void batchInsertAssignsIdsAndRefreshesBudgetOnceAfterAllRows() {
        Expense breakfast = Expense.builder().activityId("activity").label("早餐").build();
        Expense taxi = Expense.builder().activityId("activity").label("打车").build();

        expenseService.insertExpensesAndCalcRemainingBudget(List.of(breakfast, taxi));

        assertNotNull(breakfast.getExpenseId());
        assertNotNull(taxi.getExpenseId());
        assertNotEquals(breakfast.getExpenseId(), taxi.getExpenseId());
        InOrder order = inOrder(expenseMapper, activityService);
        order.verify(expenseMapper).insert(breakfast);
        order.verify(expenseMapper).insert(taxi);
        order.verify(activityService).refreshActivityRemainingBudget("activity");
        verify(expenseMapper, times(2)).insert(any());
    }

    @Test
    void batchInsertDoesNotRefreshBudgetWhenListIsEmpty() {
        expenseService.insertExpensesAndCalcRemainingBudget(List.of());

        verify(expenseMapper, never()).insert(any());
        verify(activityService, never()).refreshActivityRemainingBudget(any());
    }
}

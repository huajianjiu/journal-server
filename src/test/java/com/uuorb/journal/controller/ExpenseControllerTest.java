package com.uuorb.journal.controller;

import com.github.pagehelper.PageInfo;
import com.uuorb.journal.constant.ResultStatus;
import com.uuorb.journal.controller.vo.ExpenseCustomTypeVO;
import com.uuorb.journal.controller.vo.ExpenseMergeRequest;
import com.uuorb.journal.controller.vo.ExpenseMergeSuggestionVO;
import com.uuorb.journal.controller.vo.Result;
import com.uuorb.journal.model.Expense;
import com.uuorb.journal.service.ActivityService;
import com.uuorb.journal.service.ExpenseService;
import com.uuorb.journal.service.ExpenseTaxonomyService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ExpenseControllerTest {

    @Mock
    private ExpenseService expenseService;

    @Mock
    private ExpenseTaxonomyService expenseTaxonomyService;

    @Mock
    private ActivityService activityService;

    @InjectMocks
    private ExpenseController controller;

    @Test
    void keywordIsPassedToPagedQuery() {
        when(activityService.hasQueryPermission(any())).thenReturn(true);
        when(expenseService.queryList("activity", 2, "午餐"))
            .thenReturn(new PageInfo<>());

        Result<PageInfo<Expense>> result =
            controller.getActivityExpenseList("activity", 2, "午餐", "user");

        assertEquals(0, result.getCode());
        verify(expenseService).queryList("activity", 2, "午餐");
    }

    @Test
    void typeAndDateQueriesRejectCrossActivityAccess() {
        when(activityService.hasQueryPermission(any())).thenReturn(false);

        assertEquals(ResultStatus.NOT_OWN_RESOURCE.getCode(),
            controller.getExpenseListByType("activity", "餐饮", "user").getCode());
        assertEquals(ResultStatus.NOT_OWN_RESOURCE.getCode(),
            controller.getExpenseListByDate("activity", "2026-12-12", "user").getCode());
        verify(expenseService, never()).queryByType(anyString(), anyString());
        verify(expenseService, never()).queryByDate(any(), any());
    }

    @Test
    void invalidDateReturnsParameterError() {
        when(activityService.hasQueryPermission(any())).thenReturn(true);

        assertEquals(401,
            controller.getExpenseListByDate("activity", "bad-date", "user").getCode());
    }

    @Test
    void createExpenseUsesJwtUserAndReturnsGeneratedId() {
        Expense expense = Expense.builder()
            .activityId("activity")
            .type("交通")
            .label("打车")
            .price(20)
            .positive(0)
            .build();
        when(activityService.hasQueryPermission(any())).thenReturn(true);
        doAnswer(invocation -> {
            Expense inserted = invocation.getArgument(0);
            inserted.setExpenseId("created-expense");
            return null;
        }).when(expenseService).insertExpenseAndCalcRemainingBudget(any());

        Result<Expense> result = controller.insert(expense, "jwt-user");

        assertEquals(0, result.getCode());
        assertEquals("jwt-user", result.getData().getUserId());
        assertEquals("created-expense", result.getData().getExpenseId());
    }

    @Test
    void createExpenseRejectsCrossActivityAccess() {
        Expense expense = Expense.builder()
            .activityId("private")
            .type("交通")
            .label("打车")
            .price(20)
            .positive(0)
            .build();
        when(activityService.hasQueryPermission(any())).thenReturn(false);

        Result result = controller.insert(expense, "user");

        assertEquals(ResultStatus.NOT_OWN_RESOURCE.getCode(), result.getCode());
        verify(expenseService, never()).insertExpenseAndCalcRemainingBudget(any());
    }

    @Test
    void patchExpenseRejectsBlankExpenseId() {
        Expense expense = Expense.builder()
            .expenseId("")
            .activityId("activity")
            .build();

        Result result = controller.update(expense, "user");

        assertEquals(ResultStatus.PRIMARY_ID_MISS.getCode(), result.getCode());
        verify(expenseService, never()).update(any());
    }

    @Test
    void customTypesAndAccessibleExpensesUseServiceScope() throws Exception {
        ExpenseCustomTypeVO type = ExpenseCustomTypeVO.builder()
            .id(1).typeName("宠物").type("expense").build();
        when(expenseTaxonomyService.listCustomTypes("user")).thenReturn(List.of(type));
        when(expenseTaxonomyService.createCustomType("user", type)).thenReturn(type);
        when(expenseService.queryAllAccessible("user")).thenReturn(List.of());

        assertEquals(0, controller.listCustomTypes("user").getCode());
        assertEquals(0, controller.createCustomType(type, "user").getCode());
        assertEquals(0, controller.deleteCustomType(1, "user").getCode());
        assertEquals(List.of(), controller.getAllAccessibleExpenses("user").getData());
    }

    @Test
    void mergeEndpointsReturnServiceData() throws Exception {
        ExpenseMergeRequest request = new ExpenseMergeRequest();
        request.setTargetType("餐饮");
        request.setSourceTypes(List.of(" 餐饮 "));
        when(expenseTaxonomyService.suggestions("user"))
            .thenReturn(List.of(ExpenseMergeSuggestionVO.builder().id("id").build()));
        when(expenseTaxonomyService.merge("user", request)).thenReturn(3);

        assertEquals(1, controller.mergeSuggestions("user").getData().size());
        assertEquals(3, controller.merge(request, "user").getData());
    }
}

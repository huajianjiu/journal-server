package com.uuorb.journal.service;

import com.uuorb.journal.constant.ResultStatus;
import com.uuorb.journal.controller.vo.ExpenseCustomTypeVO;
import com.uuorb.journal.controller.vo.ExpenseMergeRequest;
import com.uuorb.journal.controller.vo.ExpenseMergeSuggestionVO;
import com.uuorb.journal.exception.CustomException;
import com.uuorb.journal.mapper.ExpenseMapper;
import com.uuorb.journal.mapper.ExpenseTypeMapper;
import com.uuorb.journal.model.Expense;
import com.uuorb.journal.model.ExpenseCustomType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ExpenseTaxonomyServiceTest {

    @Mock
    private ExpenseTypeMapper typeMapper;

    @Mock
    private ExpenseMapper expenseMapper;

    @InjectMocks
    private ExpenseTaxonomyService service;

    @Test
    void customTypeListFiltersDeletedAndUsesJwtScope() {
        ExpenseCustomType active = customType(1, "user", "咖啡", "expense", null);
        ExpenseCustomType builtInDuplicate = customType(
            3, "user", "宠 物", "expense", null
        );
        ExpenseCustomType deleted = customType(
            2, "user", "旧分类", "expense", LocalDateTime.now()
        );
        when(typeMapper.selectByUserId("user"))
            .thenReturn(List.of(active, builtInDuplicate, deleted));

        List<ExpenseCustomTypeVO> result = service.listCustomTypes("user");

        assertEquals(1, result.size());
        assertEquals("咖啡", result.get(0).getTypeName());
        verify(typeMapper).selectByUserId("user");
    }

    @Test
    void createCustomTypeBackfillsIdAndRejectsNormalizedDuplicate() throws Exception {
        when(typeMapper.selectByUserId("user")).thenReturn(List.of());
        when(typeMapper.insert(any(ExpenseCustomType.class))).thenAnswer(invocation -> {
            ExpenseCustomType inserted = invocation.getArgument(0);
            inserted.setId(12);
            return 1;
        });

        ExpenseCustomTypeVO created = service.createCustomType(
            "user",
            ExpenseCustomTypeVO.builder().typeName(" 咖 啡 ").type("expense").build()
        );

        assertEquals(12, created.getId());
        assertEquals("咖啡", created.getTypeName());

        when(typeMapper.selectByUserId("user")).thenReturn(List.of(
            customType(12, "user", "咖 啡", "expense", null)
        ));
        CustomException error = assertThrows(
            CustomException.class,
            () -> service.createCustomType(
                "user",
                ExpenseCustomTypeVO.builder().typeName("咖啡").type("expense").build()
            )
        );
        assertEquals(ResultStatus.EXPENSE_TYPE_DUPLICATE, error.getCustomErrEnum());
    }

    @Test
    void createCustomTypeRejectsBuiltInNameAfterWhitespaceNormalization() {
        CustomException error = assertThrows(
            CustomException.class,
            () -> service.createCustomType(
                "user",
                ExpenseCustomTypeVO.builder()
                    .typeName("宠 物")
                    .type("expense")
                    .build()
            )
        );

        assertEquals(ResultStatus.EXPENSE_TYPE_DUPLICATE, error.getCustomErrEnum());
        verify(typeMapper, never()).insert(any());
    }

    @Test
    void customTypeValidationAndCrossUserDeleteAreRejected() {
        assertEquals(ResultStatus.PARAM_VALID,
            assertThrows(CustomException.class, () -> service.createCustomType(
                "user",
                ExpenseCustomTypeVO.builder().typeName(" ").type("expense").build()
            )).getCustomErrEnum());
        assertEquals(ResultStatus.PARAM_VALID,
            assertThrows(CustomException.class, () -> service.createCustomType(
                "user",
                ExpenseCustomTypeVO.builder().typeName("分类").type("other").build()
            )).getCustomErrEnum());

        when(typeMapper.softDeleteByIdAndUserId(8, "user")).thenReturn(0);
        assertEquals(ResultStatus.NOT_OWN_RESOURCE,
            assertThrows(CustomException.class,
                () -> service.deleteCustomType("user", 8)).getCustomErrEnum());
    }

    @Test
    void suggestionsGroupNormalizedAccessibleCategoriesWithPreviews() {
        when(expenseMapper.queryAllAccessible("user")).thenReturn(List.of(
            expense("1", "餐饮", "午餐", 20),
            expense("2", " 餐饮 ", "晚餐", 30),
            expense("3", "交通", "地铁", 5)
        ));

        List<ExpenseMergeSuggestionVO> result = service.suggestions("user");

        assertEquals(1, result.size());
        assertEquals(2, result.get(0).getCandidates().size());
        assertEquals(2, result.get(0).getCandidates().stream()
            .mapToInt(ExpenseMergeSuggestionVO.Candidate::getCount).sum());
        assertEquals(1, result.get(0).getCandidates().get(0)
            .getPreviewItems().size());
    }

    @Test
    void mergeDeduplicatesSourcesAndScopesUpdateToJwtUser() throws Exception {
        when(expenseMapper.updateTypeForAccessibleActivities(
            eq("user"),
            eq("餐饮"),
            any()
        )).thenReturn(2);
        ExpenseMergeRequest request = new ExpenseMergeRequest();
        request.setTargetType("餐饮");
        request.setSourceTypes(List.of("餐饮", " 餐饮 ", "餐饮"));

        int updated = service.merge("user", request);

        assertEquals(2, updated);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<String>> captor = ArgumentCaptor.forClass(List.class);
        verify(expenseMapper).updateTypeForAccessibleActivities(
            eq("user"), eq("餐饮"), captor.capture()
        );
        assertEquals(List.of("餐饮", " 餐饮 "), captor.getValue());
    }

    @Test
    void mergeRejectsNonNormalizedSourcesWithoutWriting() {
        ExpenseMergeRequest request = new ExpenseMergeRequest();
        request.setTargetType("餐饮");
        request.setSourceTypes(List.of("交通"));

        CustomException error = assertThrows(
            CustomException.class,
            () -> service.merge("user", request)
        );

        assertEquals(ResultStatus.PARAM_VALID, error.getCustomErrEnum());
        verify(expenseMapper, never()).updateTypeForAccessibleActivities(
            anyString(), anyString(), any()
        );
    }

    private ExpenseCustomType customType(
        int id,
        String userId,
        String typeName,
        String type,
        LocalDateTime deletedAt
    ) {
        return ExpenseCustomType.builder()
            .id(id)
            .userId(userId)
            .typeName(typeName)
            .type(type)
            .deletedAt(deletedAt)
            .build();
    }

    private Expense expense(String id, String type, String label, double price) {
        return Expense.builder()
            .expenseId(id)
            .type(type)
            .label(label)
            .price(price)
            .positive(0)
            .build();
    }
}

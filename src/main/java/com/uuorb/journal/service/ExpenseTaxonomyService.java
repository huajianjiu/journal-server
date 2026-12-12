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
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class ExpenseTaxonomyService {

    private static final Set<String> DIRECTIONS = Set.of("expense", "income");
    private static final Set<String> BUILT_IN_EXPENSE_TYPES = Set.of(
        "美食", "服装", "娱乐", "燃料", "房租", "投资", "宠物", "化妆品",
        "药品", "电话费", "购物", "烟酒", "学习", "旅游", "交通", "其他"
    );
    private static final Set<String> BUILT_IN_INCOME_TYPES = Set.of(
        "工资", "生活费", "副业", "奖金", "理财", "红包", "其他"
    );

    private final ExpenseTypeMapper typeMapper;
    private final ExpenseMapper expenseMapper;

    public ExpenseTaxonomyService(
        ExpenseTypeMapper typeMapper,
        ExpenseMapper expenseMapper
    ) {
        this.typeMapper = typeMapper;
        this.expenseMapper = expenseMapper;
    }

    public List<ExpenseCustomTypeVO> listCustomTypes(String userId) {
        return typeMapper.selectByUserId(userId).stream()
            .filter(item -> item.getDeletedAt() == null)
            .filter(item -> !isBuiltInType(item.getType(), item.getTypeName()))
            .map(item -> ExpenseCustomTypeVO.builder()
                .id(item.getId())
                .typeName(item.getTypeName())
                .type(item.getType())
                .build())
            .toList();
    }

    public ExpenseCustomTypeVO createCustomType(
        String userId,
        ExpenseCustomTypeVO request
    ) throws CustomException {
        if (request == null) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }
        String typeName = required(request.getTypeName(), 64).replaceAll("\\s+", "");
        String type = required(request.getType(), 16).toLowerCase(Locale.ROOT);
        if (!DIRECTIONS.contains(type)) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }
        String normalized = normalize(typeName);
        boolean builtInDuplicate = isBuiltInType(type, typeName);
        boolean duplicate = typeMapper.selectByUserId(userId).stream()
            .anyMatch(item -> type.equals(item.getType())
                && normalized.equals(normalize(item.getTypeName())));
        if (builtInDuplicate || duplicate) {
            throw new CustomException(ResultStatus.EXPENSE_TYPE_DUPLICATE);
        }

        ExpenseCustomType customType = ExpenseCustomType.builder()
            .userId(userId)
            .typeName(typeName)
            .type(type)
            .build();
        typeMapper.insert(customType);
        return ExpenseCustomTypeVO.builder()
            .id(customType.getId())
            .typeName(customType.getTypeName())
            .type(customType.getType())
            .build();
    }

    public void deleteCustomType(String userId, Integer id) throws CustomException {
        if (id == null || id <= 0) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }
        if (typeMapper.softDeleteByIdAndUserId(id, userId) == 0) {
            throw new CustomException(ResultStatus.NOT_OWN_RESOURCE);
        }
    }

    public List<ExpenseMergeSuggestionVO> suggestions(String userId) {
        List<Expense> expenses = expenseMapper.queryAllAccessible(userId);
        Map<String, Map<String, List<Expense>>> grouped = new LinkedHashMap<>();
        for (Expense expense : expenses) {
            String sourceName = expense.getType() == null ? "" : expense.getType();
            String normalized = normalize(sourceName);
            if (normalized.isEmpty()) {
                continue;
            }
            grouped.computeIfAbsent(normalized, ignored -> new LinkedHashMap<>())
                .computeIfAbsent(sourceName, ignored -> new ArrayList<>())
                .add(expense);
        }

        List<ExpenseMergeSuggestionVO> suggestions = new ArrayList<>();
        for (Map.Entry<String, Map<String, List<Expense>>> group : grouped.entrySet()) {
            if (group.getValue().size() < 2) {
                continue;
            }
            List<ExpenseMergeSuggestionVO.Candidate> candidates = group.getValue()
                .entrySet().stream()
                .map(entry -> ExpenseMergeSuggestionVO.Candidate.builder()
                    .sourceName(entry.getKey())
                    .count(entry.getValue().size())
                    .previewItems(entry.getValue().subList(
                        0, Math.min(3, entry.getValue().size())
                    ))
                    .build())
                .sorted(Comparator.comparing(
                    ExpenseMergeSuggestionVO.Candidate::getCount
                ).reversed())
                .toList();
            String targetName = candidates.stream()
                .max(Comparator.comparing(ExpenseMergeSuggestionVO.Candidate::getCount)
                    .thenComparing(candidate -> -candidate.getSourceName().length()))
                .map(ExpenseMergeSuggestionVO.Candidate::getSourceName)
                .orElse("");
            suggestions.add(ExpenseMergeSuggestionVO.builder()
                .id(UUID.nameUUIDFromBytes(
                    group.getKey().getBytes(StandardCharsets.UTF_8)
                ).toString())
                .targetName(targetName)
                .reason("规范化后为同一分类")
                .candidates(candidates)
                .build());
        }
        return suggestions;
    }

    public int merge(String userId, ExpenseMergeRequest request) throws CustomException {
        if (request == null) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }
        String targetType = required(request.getTargetType(), 64);
        if (request.getSourceTypes() == null || request.getSourceTypes().isEmpty()) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }
        String targetNormalized = normalize(targetType);
        LinkedHashSet<String> sourceTypes = new LinkedHashSet<>();
        for (String source : request.getSourceTypes()) {
            String normalizedSource = required(source, 64);
            if (!targetNormalized.equals(normalize(normalizedSource))) {
                throw new CustomException(ResultStatus.PARAM_VALID);
            }
            sourceTypes.add(source);
        }
        if (sourceTypes.isEmpty()) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }
        return expenseMapper.updateTypeForAccessibleActivities(
            userId,
            targetType,
            new ArrayList<>(sourceTypes)
        );
    }

    private String normalize(String value) {
        return value == null
            ? ""
            : value.trim().replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }

    private boolean isBuiltInType(String type, String typeName) {
        Set<String> builtInTypes = "expense".equals(type)
            ? BUILT_IN_EXPENSE_TYPES
            : BUILT_IN_INCOME_TYPES;
        String normalized = normalize(typeName);
        return builtInTypes.stream()
            .anyMatch(item -> normalized.equals(normalize(item)));
    }

    private String required(String value, int maxLength) throws CustomException {
        if (value == null || value.trim().isEmpty()) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }
        String normalized = value.trim();
        if (normalized.length() > maxLength) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }
        return normalized;
    }
}

package com.uuorb.journal.controller.vo;

import com.uuorb.journal.model.Expense;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExpenseMergeSuggestionVO {

    private String id;
    private String targetName;
    private String reason;
    private List<Candidate> candidates;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Candidate {
        private String sourceName;
        private Integer count;
        private List<Expense> previewItems;
    }
}

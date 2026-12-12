package com.uuorb.journal.controller.vo;

import lombok.Data;

import java.util.List;

@Data
public class ExpenseMergeRequest {

    private String targetType;
    private List<String> sourceTypes;
}

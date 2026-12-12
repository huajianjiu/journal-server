package com.uuorb.journal.controller.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExpenseCustomTypeVO {

    private Integer id;
    private String typeName;
    private String type;
}

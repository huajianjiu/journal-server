package com.uuorb.journal.controller.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChecklistTemplateItemVO {

    private Integer id;
    private Integer templateId;
    private Integer itemId;
    private Integer quantity;
    private String category;
    private String itemName;
    private String userId;
    private String img;
}

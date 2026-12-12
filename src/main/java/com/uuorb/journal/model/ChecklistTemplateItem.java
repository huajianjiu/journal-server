package com.uuorb.journal.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChecklistTemplateItem {

    private Integer id;
    private Integer templateId;
    private Integer itemId;
    private String itemName;
    private String category;
    private String img;
    private Integer quantity;
    private Integer indexOrder;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    private LocalDateTime deletedAt;
}

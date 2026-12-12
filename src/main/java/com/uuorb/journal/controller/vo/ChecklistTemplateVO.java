package com.uuorb.journal.controller.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChecklistTemplateVO {

    private Integer id;
    private String userId;
    private String name;
    private String description;
    private String category;
    private String createTime;
    private Integer itemCount;
    private List<ChecklistTemplateItemVO> itemList;
}

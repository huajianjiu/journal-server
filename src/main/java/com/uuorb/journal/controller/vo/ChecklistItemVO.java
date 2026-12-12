package com.uuorb.journal.controller.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChecklistItemVO {

    private Integer id;
    private String userId;
    private String name;
    private String category;
    private String icon;
    private String img;
    private String createTime;
}

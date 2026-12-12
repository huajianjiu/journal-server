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
public class TripChecklistVO {

    private Integer id;
    private String name;
    private Boolean current;
    private List<TripChecklistItemVO> itemList;
}

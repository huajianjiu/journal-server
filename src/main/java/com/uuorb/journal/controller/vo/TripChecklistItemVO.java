package com.uuorb.journal.controller.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TripChecklistItemVO {

    private Integer id;
    private Integer tripId;
    private String itemName;
    private Boolean isPacked;
    private Integer quantity;
}

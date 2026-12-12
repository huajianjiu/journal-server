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
public class ChecklistTripItem {

    private Integer id;
    private Integer tripId;
    private String itemName;
    private Integer quantity;
    private Boolean packed;
    private Integer indexOrder;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    private LocalDateTime deletedAt;
}

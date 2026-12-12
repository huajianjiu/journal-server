package com.uuorb.journal.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Travel {

    private Integer id;
    private String userId;
    private String type;
    private String status;
    private String transportNumber;
    private String transportDuration;
    private String depCity;
    private String depStation;
    private LocalTime depTime;
    private LocalDate depDate;
    private String depGate;
    private String arrCity;
    private String arrStation;
    private LocalTime arrTime;
    private Integer dayDiff;
    private String seatClass;
    private String seatDetail;
    private String remark;
    private Integer indexOrder;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    private LocalDateTime deletedAt;
}

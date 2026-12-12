package com.uuorb.journal.controller.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class DailyStatsNode {
    private String date;
    private BigDecimal expense;
    private BigDecimal income;
}

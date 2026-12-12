package com.uuorb.journal.controller.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class QwenAsrSessionVO {

    private String token;
    private Long expiresAt;
    private String workspaceId;
    private String wsUrl;
    private String model;
}

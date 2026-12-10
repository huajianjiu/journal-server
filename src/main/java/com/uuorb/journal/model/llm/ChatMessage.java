package com.uuorb.journal.model.llm;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 通用对话消息（OpenAI 兼容格式）。
 */
@NoArgsConstructor
@AllArgsConstructor
@Data
@Builder
public class ChatMessage {

    private String role;

    private String content;

}

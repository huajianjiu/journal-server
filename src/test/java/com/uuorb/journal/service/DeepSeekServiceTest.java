package com.uuorb.journal.service;

import com.uuorb.journal.model.AIConfig;
import com.uuorb.journal.model.llm.ChatMessage;
import com.uuorb.journal.util.DeepSeekUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DeepSeekServiceTest {

    @Mock
    private DeepSeekUtils deepSeekUtils;

    @InjectMocks
    private DeepSeekService service;

    @Test
    void chatUsesPersonaAndPlainTextMode() {
        ReflectionTestUtils.setField(service, "model", "deepseek-flash");
        when(deepSeekUtils.chat(
            eq("deepseek-flash"),
            anyList(),
            eq(false)
        )).thenReturn(new ChatMessage("assistant", "先休息一下吧。"));
        AIConfig config = new AIConfig();
        config.setRelationship("朋友");
        config.setSalutation("小张");
        config.setPersonality("温和");

        String reply = service.chat("今天有点累", config);

        assertEquals("先休息一下吧。", reply);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ChatMessage>> messagesCaptor =
            ArgumentCaptor.forClass(List.class);
        verify(deepSeekUtils).chat(
            eq("deepseek-flash"),
            messagesCaptor.capture(),
            eq(false)
        );
        List<ChatMessage> messages = messagesCaptor.getValue();
        assertEquals(2, messages.size());
        assertTrue(messages.get(0).getContent().contains("角色"));
        assertTrue(messages.get(0).getContent().contains("朋友"));
        assertTrue(messages.get(0).getContent().contains("小张"));
        assertTrue(messages.get(0).getContent().contains("温和"));
        assertEquals("今天有点累", messages.get(1).getContent());
    }

}

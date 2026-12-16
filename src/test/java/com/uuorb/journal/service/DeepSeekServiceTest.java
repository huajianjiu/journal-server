package com.uuorb.journal.service;

import com.uuorb.journal.model.AIConfig;
import com.uuorb.journal.model.Expense;
import com.uuorb.journal.model.llm.ChatMessage;
import com.uuorb.journal.util.DeepSeekUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.text.SimpleDateFormat;
import java.time.LocalDateTime;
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

    @Test
    void formatExpensesParsesMultipleBillsAndKeepsTheirOccurrenceTimes() {
        ReflectionTestUtils.setField(service, "model", "deepseek-flash");
        when(deepSeekUtils.chat(
            eq("deepseek-flash"),
            anyList(),
            eq(true)
        )).thenReturn(new ChatMessage("assistant", """
            {
              "expenses": [
                {"type":"美食","price":15,"label":"早餐","positive":0,"expenseTime":"2026-12-14 08:30:00"},
                {"type":"交通","price":32,"label":"打车","positive":0,"expenseTime":"2026-12-15 12:00:00"}
              ]
            }
            """));

        List<Expense> result = service.formatExpenses("前天早餐15，昨天打车32");

        assertEquals(2, result.size());
        assertEquals("早餐", result.get(0).getLabel());
        assertEquals(15, result.get(0).getPrice());
        assertEquals("打车", result.get(1).getLabel());
        SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        assertEquals("2026-12-14 08:30:00", formatter.format(result.get(0).getExpenseTime()));
        assertEquals("2026-12-15 12:00:00", formatter.format(result.get(1).getExpenseTime()));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ChatMessage>> messagesCaptor =
            ArgumentCaptor.forClass(List.class);
        verify(deepSeekUtils).chat(
            eq("deepseek-flash"),
            messagesCaptor.capture(),
            eq(true)
        );
        String prompt = messagesCaptor.getValue().get(0).getContent();
        assertTrue(prompt.contains("{\"expenses\""));
        assertTrue(prompt.contains("逐笔拆分"));
        assertTrue(prompt.contains("实际发生的时间"));
        String examplePrompt = DeepSeekService.buildFormatPrompt(
            LocalDateTime.of(2026, 12, 16, 15, 0)
        );
        assertTrue(examplePrompt.contains("\"expenseTime\":\"2026-12-14 15:00:00\""));
        assertTrue(examplePrompt.contains("\"expenseTime\":\"2026-12-15 15:00:00\""));
        assertTrue(examplePrompt.contains("\"expenseTime\":\"2026-12-16 15:00:00\""));
    }

    @Test
    void formatExpensesAcceptsLegacySingleObjectAndEmptyArray() {
        Expense single = DeepSeekService.parseExpenses(
            "{\"type\":\"交通\",\"price\":20,\"label\":\"打车\",\"positive\":0}"
        ).get(0);

        assertEquals("打车", single.getLabel());
        assertTrue(DeepSeekService.parseExpenses("{\"expenses\":[]}").isEmpty());
    }

}

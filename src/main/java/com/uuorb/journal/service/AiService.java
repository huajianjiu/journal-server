package com.uuorb.journal.service;

import com.uuorb.journal.model.AIConfig;
import com.uuorb.journal.model.EngelExpense;
import com.uuorb.journal.model.Expense;

import java.io.OutputStream;
import java.util.List;

public interface AiService {

    List<Expense> formatExpenses(String naturalSentence);

    String inferExpenseType(String naturalSentence, List<String> categories);

    String chat(String sentence, AIConfig config);

    String praise(String sentence);

    String praise(String sentence, AIConfig config);

    String greet(AIConfig aiConfig);

    String generateImage(String model, String description, String role);

    void praiseStream(String sentence, AIConfig config, OutputStream outputStream);

    String tts(String sentence, AIConfig aiConfig);

    void engelExplain(List<EngelExpense> expenseList, OutputStream outputStream);
}

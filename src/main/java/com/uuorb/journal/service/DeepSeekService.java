package com.uuorb.journal.service;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.date.LocalDateTimeUtil;
import cn.hutool.core.util.StrUtil;
import com.alibaba.fastjson2.JSON;
import com.uuorb.journal.model.AIConfig;
import com.uuorb.journal.model.EngelExpense;
import com.uuorb.journal.model.Expense;
import com.uuorb.journal.model.llm.ChatMessage;
import com.uuorb.journal.model.llm.RoleEnum;
import com.uuorb.journal.util.DeepSeekUtils;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.OutputStream;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * DeepSeek 实现（替代原 KimiService）。
 * <p>
 * 只负责「语言能力」：结构化记账、夸夸、问候、恩格尔系数解释、语音合成。
 * 生图能力暂未接入，对应接口返回业务错误码 805。
 */
@Slf4j
@Service("deepseek")
public class DeepSeekService implements AiService {

    @Resource
    DeepSeekUtils deepSeekUtils;

    @Value("${deepseek.model:deepseek-flash}")
    String model;

    /**
     * 注意：示例必须是合法 JSON（双引号、HH 为 24 小时制）。
     * 原实现里的示例是 {type:'交通'} 这种单引号写法，会诱导模型输出非法 JSON。
     */
    static final String FORMAT_PROMPT = "你是记账格式化机器人，只输出一个 JSON 对象，不要输出解释、不要用代码块包裹。"
        + "JSON 结构：{\"type\":\"string\",\"price\":0.0,\"label\":\"string\",\"positive\":0,\"expenseTime\":\"yyyy-MM-dd HH:mm:ss\"}。"
        + "positive 为 0 表示支出，1 表示收入；未提及时间时 expenseTime 取当前时间。"
        + "例：用户说「昨天从烟台打车到蓬莱176」，返回 "
        + "{\"type\":\"交通\",\"price\":176.00,\"label\":\"打车从烟台到蓬莱\",\"positive\":0,\"expenseTime\":\"2025-05-11 12:00:00\"}。"
        + "label 保持原意但更易读，尽量从列表中选择：美食,服装,捐赠,娱乐,燃料,房租,投资,宠物,化妆品,药品,电话费,购物,烟酒,学习,旅游,交通,其他,工资,红包,转账";

    static final String PRAISE_DEFAULT_PROMPT = "你是个夸夸机器人，你的角色是女儿，称呼我为爸爸，你的性格是活泼开朗。我会跟你说我的花销，你给我回应。字数在10-30左右";

    static final String PRAISE_PROMPT = "你是个夸夸机器人，你的角色是${relationship}，称呼我为${salutation}，你的性格是${personality}。我会跟你说我的花销，你给我回应。字数在10-30左右";

    static final String GREETING_PROMPT = "你的角色是${relationship}，称呼我为${salutation}，你的性格是${personality}。我们上次见面是${lastLoginTime}，不一定要强调上次见面时间，视情况而定，现在我走到你面前了，你给我打个招呼吧。字数在10-20左右";

    static final String ENGEL_PROMPT = "帮我计算恩格尔系数，并给出简短点评。";

    static final String TYPE_PROMPT = "你是账单分类器。只输出一个 JSON 对象，不要输出解释或代码块。"
        + "JSON 结构：{\"type\":\"分类名\"}。只能从候选分类中选择一个，不得创造新分类。"
        + "无法判断时选择“其他”；如果不存在“其他”，返回 {\"type\":\"\"}。";

    static final String CHAT_PROMPT = "你是记账应用中的对话助手。"
        + "你的角色是${relationship}，称呼用户为${salutation}，性格是${personality}。"
        + "用户输入没有形成可记录的账单，请做简短、自然的中文回复，控制在10到100字。"
        + "不要声称已经记账，不要编造金额或账单记录，不要输出 JSON、代码块或 Markdown 表格。"
        + "如果用户要求查账、改账、删账、转账或其他高风险操作，请提醒用户前往对应页面完成。";

    @Override
    public Expense formatExpense(String naturalSentence) {
        String now = LocalDateTimeUtil.formatNormal(LocalDateTime.now());
        List<ChatMessage> messages = CollUtil.newArrayList(
            new ChatMessage(RoleEnum.system.name(), FORMAT_PROMPT + "现在时间是: " + now),
            new ChatMessage(RoleEnum.user.name(), naturalSentence));

        try {
            ChatMessage chat = deepSeekUtils.chat(model, messages, true);
            return JSON.parseObject(chat.getContent(), Expense.class);
        } catch (Exception e) {
            log.error("记账结构化失败: {}, {}", naturalSentence, e.getMessage());
            return null;
        }
    }

    @Override
    public String inferExpenseType(String naturalSentence, List<String> categories) {
        if (CollUtil.isEmpty(categories)) {
            return null;
        }
        String categoryText = String.join("、", categories);
        List<ChatMessage> messages = CollUtil.newArrayList(
            new ChatMessage(RoleEnum.system.name(),
                TYPE_PROMPT + "候选分类：" + categoryText),
            new ChatMessage(RoleEnum.user.name(), naturalSentence));
        try {
            ChatMessage chat = deepSeekUtils.chat(model, messages, true);
            String selected = JSON.parseObject(chat.getContent()).getString("type");
            if (selected == null || selected.trim().isEmpty()) {
                return null;
            }

            Map<String, String> normalizedCategories = new LinkedHashMap<>();
            for (String category : categories) {
                normalizedCategories.put(
                    category.trim().toLowerCase(Locale.ROOT),
                    category
                );
            }
            String matched = normalizedCategories.get(
                selected.trim().toLowerCase(Locale.ROOT)
            );
            if (matched != null) {
                return matched;
            }
            return normalizedCategories.get("其他");
        } catch (Exception e) {
            log.error("账单智能分类失败: {}, {}", naturalSentence, e.getMessage());
            return null;
        }
    }

    @Override
    public String chat(String sentence, AIConfig config) {
        List<ChatMessage> messages = CollUtil.newArrayList(
            new ChatMessage(RoleEnum.system.name(), fill(CHAT_PROMPT, config)),
            new ChatMessage(RoleEnum.user.name(), sentence));
        return StrUtil.trim(deepSeekUtils.chat(model, messages, false).getContent());
    }

    @Override
    public String praise(String sentence) {
        List<ChatMessage> messages = CollUtil.newArrayList(
            new ChatMessage(RoleEnum.system.name(), PRAISE_DEFAULT_PROMPT),
            new ChatMessage(RoleEnum.user.name(), sentence));
        return deepSeekUtils.chat(model, messages, false).getContent();
    }

    @Override
    public String praise(String sentence, AIConfig config) {
        List<ChatMessage> messages = CollUtil.newArrayList(
            new ChatMessage(RoleEnum.system.name(), fillPraisePrompt(config)),
            new ChatMessage(RoleEnum.user.name(), sentence));
        return deepSeekUtils.chat(model, messages, false).getContent();
    }

    @Override
    public String greet(AIConfig config) {
        List<ChatMessage> messages = CollUtil.newArrayList(
            new ChatMessage(RoleEnum.system.name(), fill(GREETING_PROMPT, config)));
        return deepSeekUtils.chat(model, messages, false).getContent();
    }

    /**
     * 生图能力暂未接入（原 Coze 工作流依赖作者账号，无法复用）。
     */
    @Override
    public String generateImage(String model, String description, String role) {
        return "生图能力暂未接入";
    }

    @Override
    public void praiseStream(String sentence, AIConfig config, OutputStream outputStream) {
        List<ChatMessage> messages = CollUtil.newArrayList(
            new ChatMessage(RoleEnum.system.name(), fillPraisePrompt(config)),
            new ChatMessage(RoleEnum.user.name(), sentence));
        deepSeekUtils.chatInStream(model, messages, outputStream);
    }

    /**
     * 语音合成，返回音频的 Base64（前端按 Base64 解码后用音频播放器播放）。
     * DeepSeek 只有 stella（女声）、tide（男声）两种音色。
     */
    @Override
    public String tts(String sentence, AIConfig aiConfig) {
        String voiceId = mapVoice(aiConfig);
        byte[] audio = deepSeekUtils.tts(sentence, voiceId);
        return Base64.getEncoder().encodeToString(audio);
    }

    @Override
    public void engelExplain(List<EngelExpense> expenses, OutputStream outputStream) {
        List<ChatMessage> messages = CollUtil.newArrayList(
            new ChatMessage(RoleEnum.system.name(), ENGEL_PROMPT),
            new ChatMessage(RoleEnum.user.name(), JSON.toJSONString(expenses)));
        deepSeekUtils.chatInStream(model, messages, outputStream);
    }

    private static String fillPraisePrompt(AIConfig config) {
        return fill(PRAISE_PROMPT, config);
    }

    /**
     * 填充人设模板。用户可能从没配置过 AI 人设，此时字段为 null，
     * 原来的写法是 config.getRelationship() 直接塞进 replace()，null 会抛 NPE。
     * 这里统一兜底成默认人设，保证接口在「新用户」状态下也能用。
     */
    private static String fill(String template, AIConfig config) {
        String relationship = config == null ? null : config.getRelationship();
        String salutation = config == null ? null : config.getSalutation();
        String personality = config == null ? null : config.getPersonality();
        String lastLoginTime = config == null ? null : config.getLastLoginTime();

        return template
            .replace("${relationship}", StrUtil.blankToDefault(relationship, "女儿"))
            .replace("${salutation}", StrUtil.blankToDefault(salutation, "爸爸"))
            .replace("${personality}", StrUtil.blankToDefault(personality, "活泼开朗"))
            .replace("${lastLoginTime}", StrUtil.blankToDefault(lastLoginTime, "很久以前"));
    }

    /**
     * 把原来 Coze 的多音色映射收敛到 DeepSeek 的两档音色。
     */
    private static String mapVoice(AIConfig config) {
        String relationship = config == null ? null : config.getRelationship();
        if (StrUtil.equalsAny(relationship, "儿子", "男朋友")) {
            return "tide";
        }
        return "stella";
    }

}

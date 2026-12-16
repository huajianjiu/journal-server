package com.uuorb.journal.controller;

import com.huaban.analysis.jieba.JiebaSegmenter;
import com.huaban.analysis.jieba.SegToken;
import com.uuorb.journal.annotation.Authorization;
import com.uuorb.journal.annotation.Log;
import com.uuorb.journal.annotation.UserId;
import com.uuorb.journal.controller.vo.QwenAsrSessionVO;
import com.uuorb.journal.controller.vo.Result;
import com.uuorb.journal.controller.vo.TravelVO;
import com.uuorb.journal.constant.ResultStatus;
import com.uuorb.journal.exception.CustomException;
import com.uuorb.journal.mapper.ExpenseMapper;
import com.uuorb.journal.model.AIConfig;
import com.uuorb.journal.model.Activity;
import com.uuorb.journal.model.EngelExpense;
import com.uuorb.journal.model.Expense;
import com.uuorb.journal.model.User;
import com.uuorb.journal.service.ActivityService;
import com.uuorb.journal.service.AiService;
import com.uuorb.journal.service.ExpenseService;
import com.uuorb.journal.service.ExpenseTaxonomyService;
import com.uuorb.journal.service.QwenAsrSessionService;
import com.uuorb.journal.service.TravelImageParseService;
import com.uuorb.journal.service.UserService;
import com.uuorb.journal.util.ImageTypeDetector;
import com.uuorb.journal.util.RedisUtil;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;

import static com.uuorb.journal.constant.ResultStatus.AI_FORMAT_ERROR;
import static com.uuorb.journal.constant.ResultStatus.AI_CHAT_ERROR;
import static com.uuorb.journal.constant.ResultStatus.AI_IMAGE_UNAVAILABLE;
import static com.uuorb.journal.constant.ResultStatus.AI_RATE_LIMITED;
import static com.uuorb.journal.constant.ResultStatus.AI_TTS_ERROR;
import static com.uuorb.journal.constant.ResultStatus.NOT_OWN_RESOURCE;

@Slf4j
@RestController
@RequestMapping("/ai")
public class AIController {

    static final long MAX_IMAGE_BYTES = 10L * 1024 * 1024;
    private static final int IMAGE_PARSE_LIMIT_PER_MINUTE = 5;
    private static final int TYPE_LIMIT_PER_MINUTE = 20;
    private static final int CHAT_LIMIT_PER_MINUTE = 20;
    private static final int ASR_LIMIT_PER_MINUTE = 5;
    private static final DateTimeFormatter MINUTE_FORMATTER =
        DateTimeFormatter.ofPattern("yyyyMMddHHmm");
    private static final List<String> BUILT_IN_EXPENSE_TYPES = List.of(
        "美食", "服装", "娱乐", "燃料", "房租", "投资", "宠物", "化妆品",
        "药品", "电话费", "购物", "烟酒", "学习", "旅游", "交通", "其他"
    );
    private static final List<String> BUILT_IN_INCOME_TYPES = List.of(
        "工资", "生活费", "副业", "奖金", "理财", "红包", "其他"
    );

    @Resource(name = "deepseek")
    AiService deepSeekService;

    @Resource
    ExpenseService expenseService;

    @Resource
    ExpenseTaxonomyService expenseTaxonomyService;

    @Resource
    UserService userService;

    @Resource
    ActivityService activityService;

    @Resource
    ExpenseMapper expenseMapper;

    @Resource
    TravelImageParseService travelImageParseService;

    @Resource
    QwenAsrSessionService qwenAsrSessionService;

    @Resource
    RedisUtil redisUtil;

    /**
     * 账本归属校验：只有账本创建者或成员才能读写该账本。
     * 之前这些接口要么完全公开，要么只校验了 token 没校验归属，
     * 任何人都能拿别人的 activityId 读数据甚至往里记账。
     */
    private boolean hasQueryPermission(String activityId, String userId) {
        if (activityId == null || userId == null) {
            return false;
        }
        return activityService.hasQueryPermission(
            Activity.builder().activityId(activityId).userId(userId).build());
    }

    /**
     * @param sentence
     * @param activityId
     * @param userId
     * @return
     */
    @Log
    @Authorization
    @GetMapping("/format")
    Result<List<Expense>> format(
        @RequestParam String sentence,
        @RequestParam String activityId,
        @UserId String userId
    ) {
        log.info("==> 结构化:{} ", sentence);

        if (!hasQueryPermission(activityId, userId)) {
            return Result.error(NOT_OWN_RESOURCE);
        }

        List<Expense> expenses = deepSeekService.formatExpenses(sentence);

        if (expenses == null || expenses.isEmpty()) {
            log.error("结构化失败：{}", sentence);
            return Result.error(AI_FORMAT_ERROR);
        }
        if (!expenses.stream().allMatch(this::isValidExpense)) {
            log.warn("结构化结果不是有效账单，转入对话兜底");
            return Result.error(AI_FORMAT_ERROR);
        }

        // 每笔保留模型识别出的实际发生时间；只有确实没有时间时才使用当前时间。
        Date now = new Date();
        for (Expense expense : expenses) {
            expense.setActivityId(activityId);
            expense.setUserId(userId);
            if (expense.getExpenseTime() == null) {
                expense.setExpenseTime(now);
            }
            expense.setCreateTime(now);
            expense.setUpdateTime(now);
        }

        // 同步整批入库：任一失败则整批回滚，避免部分记账却提示成功。
        try {
            expenseService.insertExpensesAndCalcRemainingBudget(expenses);
        } catch (Exception e) {
            log.error("结构化记账入库失败: activityId={}, userId={}, sentence={}",
                activityId, userId, sentence, e);
            return Result.error(AI_FORMAT_ERROR);
        }

        return Result.ok(expenses);
    }

    private boolean isValidExpense(Expense expense) {
        return expense != null
            && Double.isFinite(expense.getPrice())
            && expense.getPrice() > 0
            && expense.getType() != null
            && !expense.getType().trim().isEmpty()
            && expense.getLabel() != null
            && !expense.getLabel().trim().isEmpty()
            && expense.getPositive() != null
            && (expense.getPositive() == 0 || expense.getPositive() == 1);
    }

    @Log
    @Authorization
    @GetMapping("/type")
    Result<String> inferExpenseType(
        @RequestParam("sentence") String sentence,
        @UserId String userId
    ) {
        String label = sentence == null ? "" : sentence.trim();
        if (label.isEmpty() || label.length() > 200) {
            return Result.error(ResultStatus.PARAM_VALID);
        }

        String minute = LocalDateTime.now().format(MINUTE_FORMATTER);
        String rateKey = "journal::ai::type::" + userId + "::" + minute;
        Long count = redisUtil.incr(rateKey, 1L);
        if (count == 1L) {
            redisUtil.expire(rateKey, 65L);
        }
        if (count > TYPE_LIMIT_PER_MINUTE) {
            return Result.error(ResultStatus.AI_RATE_LIMITED);
        }

        LinkedHashSet<String> categories = new LinkedHashSet<>(BUILT_IN_EXPENSE_TYPES);
        categories.addAll(BUILT_IN_INCOME_TYPES);
        expenseTaxonomyService.listCustomTypes(userId)
            .forEach(item -> categories.add(item.getTypeName()));

        String type = deepSeekService.inferExpenseType(
            label,
            categories.stream().toList()
        );
        if (type == null) {
            return Result.error(ResultStatus.AI_FORMAT_ERROR);
        }
        return Result.ok(type);
    }

    /**
     * 非记账内容的同步对话兜底。刻意不使用 @Log，避免用户原话进入接口日志。
     */
    @Authorization
    @GetMapping("/chat")
    Result<String> chat(
        @RequestParam("sentence") String sentence,
        @RequestParam(value = "activityId", required = false) String activityId,
        @UserId String userId
    ) {
        String text = sentence == null ? "" : sentence.trim();
        if (text.isEmpty() || text.length() > 500) {
            return Result.error(ResultStatus.PARAM_VALID);
        }

        if (activityId != null
            && !activityId.trim().isEmpty()
            && !hasQueryPermission(activityId.trim(), userId)) {
            return Result.error(NOT_OWN_RESOURCE);
        }

        String minute = LocalDateTime.now().format(MINUTE_FORMATTER);
        String rateKey = "journal::ai::chat::" + userId + "::" + minute;
        Long count = redisUtil.incr(rateKey, 1L);
        if (count == 1L) {
            redisUtil.expire(rateKey, 65L);
        }
        if (count > CHAT_LIMIT_PER_MINUTE) {
            return Result.error(AI_RATE_LIMITED);
        }

        User user = userService.getUserByUserId(userId);
        AIConfig config = user == null ? null : AIConfig.of(user);
        try {
            String reply = deepSeekService.chat(text, config);
            if (reply == null || reply.trim().isEmpty()) {
                return Result.error(AI_CHAT_ERROR);
            }
            return Result.ok(reply.trim());
        } catch (Exception e) {
            log.error(
                "AI 对话失败: userId={}, errorType={}",
                userId,
                e.getClass().getSimpleName()
            );
            return Result.error(AI_CHAT_ERROR);
        }
    }

    @Authorization
    @GetMapping("/asr/session")
    Result<QwenAsrSessionVO> asrSession(@UserId String userId) {
        String minute = LocalDateTime.now().format(MINUTE_FORMATTER);
        String rateKey = "journal::ai::asr::session::" + userId + "::" + minute;
        Long count = redisUtil.incr(rateKey, 1L);
        if (count == 1L) {
            redisUtil.expire(rateKey, 65L);
        }
        if (count > ASR_LIMIT_PER_MINUTE) {
            return Result.error(AI_RATE_LIMITED);
        }

        try {
            return Result.ok(qwenAsrSessionService.createSession());
        } catch (Exception e) {
            log.error(
                "创建 Qwen ASR 会话失败: userId={}, errorType={}",
                userId,
                e.getClass().getSimpleName()
            );
            return Result.error(ResultStatus.AI_ASR_ERROR);
        }
    }

    @Log
    @Authorization
    @GetMapping("/praise")
    Result<String> praise(@RequestParam String sentence) {
        // 找到自己的AI关系
        String response = deepSeekService.praise(sentence);
        return Result.ok(response);
    }

    @Log
    @Authorization
    @GetMapping("/praise/advance")
    Result<String> praiseAdvance(@RequestParam String sentence, @RequestParam String activityId,
        @UserId String userId) {
        // 找到自己的AI关系
        User userProfile = userService.getUserByUserId(userId);
        AIConfig aiConfig = AIConfig.of(userProfile);
        // todo: 关系，称呼，性格
        String response = deepSeekService.praise(sentence, aiConfig);
        return Result.ok(response);
    }

    /**
     * 流式返回
     *
     * @param sentence
     * @param userId
     * @return
     */
    @Log
    @Authorization
    @GetMapping("/praise/stream")
    ResponseEntity<StreamingResponseBody> praiseStream(@RequestParam String sentence, @UserId String userId) {
        // 找到自己的AI关系
        User userProfile = userService.getUserByUserId(userId);
        AIConfig aiConfig = AIConfig.of(userProfile);
        return ResponseEntity.ok()
            .header("content-type", MediaType.TEXT_EVENT_STREAM_VALUE + ";charset=UTF-8")
            .body(outputStream -> {
                try {
                    deepSeekService.praiseStream(sentence, aiConfig, outputStream);
                } catch (Exception e) {
                    // 处理异常
                    log.error("夸夸失败:{},{}", sentence, e.getMessage());
                }
            });
    }

    @Log
    @Authorization
    @GetMapping("/engel/{activityId}")
    ResponseEntity<StreamingResponseBody> engel(@PathVariable String activityId, @UserId String userId) {
        return buildEngelResponse(activityId, userId);
    }

    @Log
    @Authorization
    @GetMapping("/judge")
    ResponseEntity<StreamingResponseBody> judge(
        @RequestParam("activityId") String activityId,
        @UserId String userId
    ) {
        return buildEngelResponse(activityId, userId);
    }

    private ResponseEntity<StreamingResponseBody> buildEngelResponse(
        String activityId,
        String userId
    ) {
        // 原先完全公开且不校验归属，任何人拿到 activityId 就能读走别人账本的消费结构
        if (!hasQueryPermission(activityId, userId)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }

        List<EngelExpense> expenseList = expenseMapper.queryListBrief(activityId);
        return ResponseEntity.ok()
            .header("content-type", MediaType.TEXT_EVENT_STREAM_VALUE + ";charset=UTF-8")
            .body(outputStream -> {
                try {
                    deepSeekService.engelExplain(expenseList, outputStream);
                } catch (Exception e) {
                    // todo: 处理异常
                    log.error(e.getMessage());
                }
            });
    }

    @Log
    @Authorization
    @GetMapping("/tts")
    Result<String> tts(@RequestParam String sentence, @RequestParam String activityId, @UserId String userId) {
        // 带上鉴权：TTS 走的是付费接口，公开等于把 API 余额挂在公网上
        if (!hasQueryPermission(activityId, userId)) {
            return Result.error(NOT_OWN_RESOURCE);
        }

        // 找到自己的AI关系
        User userProfile = userService.getUserByUserId(userId);
        AIConfig aiConfig = AIConfig.of(userProfile);

        try {
            return Result.ok(deepSeekService.tts(sentence, aiConfig));
        } catch (Exception e) {
            log.error("语音合成失败: {}", e.getMessage());
            return Result.error(AI_TTS_ERROR);
        }
    }

    /**
     * 生图能力暂未接入：原实现依赖 Coze 工作流，而工作流属于原作者账号无法复用。
     * 这里保留接口、返回明确的业务错误，避免前端拿到 500。
     */
    @Log
    @Authorization
    @GetMapping("/image")
    Result<String> generateImage(@RequestParam String model, @RequestParam String description,
        @RequestParam String role) {
        return Result.error(AI_IMAGE_UNAVAILABLE);
    }

    /**
     * 行程截图只生成草稿，不写数据库。刻意不使用 @Log，避免上传内容进入接口日志。
     */
    @Authorization
    @PostMapping(value = "/parse", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    Result<TravelVO> parseTravel(
        @RequestPart(value = "file", required = false) MultipartFile file,
        @UserId String userId
    ) {
        if (file == null) {
            return Result.error(ResultStatus.PARAM_VALID.getCode(), "请选择行程截图");
        }
        if (file.isEmpty()) {
            return Result.error(ResultStatus.PARAM_VALID.getCode(), "图片内容为空");
        }
        if (file.getSize() > MAX_IMAGE_BYTES) {
            return Result.error(ResultStatus.FILE_TOO_LARGE.getCode(), "图片过大，请压缩后重试");
        }

        byte[] imageBytes;
        try {
            imageBytes = file.getBytes();
        } catch (IOException e) {
            log.warn("读取行程图片失败: userId={}", userId);
            return Result.error(ResultStatus.AI_FORMAT_ERROR.getCode(), "图片读取失败，请重试");
        }
        String mimeType = ImageTypeDetector.detectMimeType(imageBytes);
        if (mimeType == null) {
            return Result.error(ResultStatus.PARAM_VALID.getCode(),
                "请选择 JPEG、PNG、GIF 或 WebP 图片");
        }

        try {
            checkImageParseRateLimit(userId);
        } catch (CustomException e) {
            return Result.error(e.getCustomErrEnum());
        }

        long startedAt = System.nanoTime();
        try {
            TravelVO travel = travelImageParseService.parse(imageBytes, mimeType);
            log.info("行程图片解析成功: userId={}, size={}, elapsedMs={}",
                userId, imageBytes.length, elapsedMillis(startedAt));
            return Result.ok(travel);
        } catch (CustomException e) {
            log.info("行程图片解析失败: userId={}, size={}, elapsedMs={}, code={}",
                userId, imageBytes.length, elapsedMillis(startedAt), e.getCustomErrEnum().getCode());
            return Result.error(e.getCustomErrEnum());
        } catch (Exception e) {
            log.warn("行程图片解析异常: userId={}, size={}, elapsedMs={}, reason={}",
                userId, imageBytes.length, elapsedMillis(startedAt), e.getClass().getSimpleName());
            return Result.error(ResultStatus.AI_TRAVEL_PARSE_FAILED);
        }
    }

    private void checkImageParseRateLimit(String userId) throws CustomException {
        String key = "travel:parse:" + userId + ":" + MINUTE_FORMATTER.format(LocalDateTime.now());
        try {
            long count = redisUtil.incr(key, 1);
            if (count == 1) {
                redisUtil.expire(key, 65);
            }
            if (count > IMAGE_PARSE_LIMIT_PER_MINUTE) {
                throw new CustomException(AI_RATE_LIMITED);
            }
        } catch (CustomException e) {
            throw e;
        } catch (Exception e) {
            log.warn("行程图片限流组件异常: userId={}, reason={}", userId, e.getClass().getSimpleName());
            throw new CustomException(ResultStatus.AI_TRAVEL_PARSE_FAILED);
        }
    }

    private long elapsedMillis(long startedAt) {
        return (System.nanoTime() - startedAt) / 1_000_000;
    }

    @Log
    @Authorization
    @GetMapping("/greeting")
    Result<String> praiseAdvance(@UserId String userId) {
        // 找到自己的AI关系
        User userProfile = userService.getUserByUserId(userId);
        AIConfig aiConfig = AIConfig.of(userProfile);

        // todo: 关系，称呼，性格
        String response = deepSeekService.greet(aiConfig);
        return Result.ok(response);
    }

    @GetMapping("/format/local")
    Result<List<SegToken>> formatLocal(@RequestParam("sentence") String sentence) {
        List<SegToken> process = new JiebaSegmenter().process(sentence, JiebaSegmenter.SegMode.INDEX);
        return Result.ok(process);
    }
}

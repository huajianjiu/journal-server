package com.uuorb.journal.controller;

import cn.hutool.core.date.DateTime;
import com.huaban.analysis.jieba.JiebaSegmenter;
import com.huaban.analysis.jieba.SegToken;
import com.uuorb.journal.annotation.Authorization;
import com.uuorb.journal.annotation.Log;
import com.uuorb.journal.annotation.UserId;
import com.uuorb.journal.controller.vo.Result;
import com.uuorb.journal.mapper.ExpenseMapper;
import com.uuorb.journal.model.AIConfig;
import com.uuorb.journal.model.Activity;
import com.uuorb.journal.model.EngelExpense;
import com.uuorb.journal.model.Expense;
import com.uuorb.journal.model.User;
import com.uuorb.journal.service.ActivityService;
import com.uuorb.journal.service.AiService;
import com.uuorb.journal.service.ExpenseService;
import com.uuorb.journal.service.UserService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.util.List;

import static com.uuorb.journal.constant.ResultStatus.AI_FORMAT_ERROR;
import static com.uuorb.journal.constant.ResultStatus.AI_IMAGE_UNAVAILABLE;
import static com.uuorb.journal.constant.ResultStatus.AI_TTS_ERROR;
import static com.uuorb.journal.constant.ResultStatus.NOT_OWN_RESOURCE;

@Slf4j
@RestController
@RequestMapping("/ai")
public class AIController {

    @Resource(name = "deepseek")
    AiService deepSeekService;

    @Resource
    ExpenseService expenseService;

    @Resource
    UserService userService;

    @Resource
    ActivityService activityService;

    @Resource
    ExpenseMapper expenseMapper;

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
    Result<Expense> format(@RequestParam String sentence, @RequestParam String activityId, @UserId String userId) {
        log.info("==> 结构化:{} ", sentence);

        if (!hasQueryPermission(activityId, userId)) {
            return Result.error(NOT_OWN_RESOURCE);
        }

        Expense expense = deepSeekService.formatExpense(sentence);

        if (expense == null) {
            log.error("结构化失败：{}", sentence);
            return Result.error(AI_FORMAT_ERROR);
        }

        // 填充前端所需的参数
        expense.setActivityId(activityId);
        expense.setUserId(userId);
        expense.setCreateTime(new DateTime());
        expense.setUpdateTime(new DateTime());

        // 插入DB：同步执行，失败必须让前端知道，不能像之前那样异步静默失败却显示记账成功
        try {
            expenseService.insertExpenseAndCalcRemainingBudget(expense);
        } catch (Exception e) {
            log.error("结构化记账入库失败: activityId={}, userId={}, sentence={}",
                activityId, userId, sentence, e);
            return Result.error(AI_FORMAT_ERROR);
        }

        return Result.ok(expense);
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

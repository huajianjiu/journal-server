package com.uuorb.journal.controller;

import com.uuorb.journal.constant.ResultStatus;
import com.uuorb.journal.controller.vo.ExpenseCustomTypeVO;
import com.uuorb.journal.controller.vo.QwenAsrSessionVO;
import com.uuorb.journal.controller.vo.Result;
import com.uuorb.journal.controller.vo.TravelVO;
import com.uuorb.journal.exception.CustomException;
import com.uuorb.journal.mapper.ExpenseMapper;
import com.uuorb.journal.model.AIConfig;
import com.uuorb.journal.model.Expense;
import com.uuorb.journal.model.User;
import com.uuorb.journal.service.ActivityService;
import com.uuorb.journal.service.AiService;
import com.uuorb.journal.service.ExpenseService;
import com.uuorb.journal.service.ExpenseTaxonomyService;
import com.uuorb.journal.service.QwenAsrSessionService;
import com.uuorb.journal.service.TravelImageParseService;
import com.uuorb.journal.service.UserService;
import com.uuorb.journal.util.RedisUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AIControllerTest {

    @Mock
    private AiService deepSeekService;

    @Mock
    private ExpenseTaxonomyService expenseTaxonomyService;

    @Mock
    private ActivityService activityService;

    @Mock
    private ExpenseMapper expenseMapper;

    @Mock
    private TravelImageParseService travelImageParseService;

    @Mock
    private ExpenseService expenseService;

    @Mock
    private UserService userService;

    @Mock
    private QwenAsrSessionService qwenAsrSessionService;

    @Mock
    private RedisUtil redisUtil;

    @InjectMocks
    private AIController controller;

    @Test
    void missingFileReturnsSelectImageError() throws Exception {
        Result<TravelVO> result = controller.parseTravel(null, "user");

        assertEquals(401, result.getCode());
        assertEquals("请选择行程截图", result.getMsg());
        verify(travelImageParseService, never()).parse(any(), anyString());
    }

    @Test
    void emptyFileReturnsEmptyImageError() {
        MockMultipartFile file = new MockMultipartFile("file", "empty.jpg", "image/jpeg", new byte[0]);

        Result<TravelVO> result = controller.parseTravel(file, "user");

        assertEquals(401, result.getCode());
        assertEquals("图片内容为空", result.getMsg());
    }

    @Test
    void oversizedFileIsRejectedBeforeModelCall() throws Exception {
        byte[] bytes = new byte[(int) AIController.MAX_IMAGE_BYTES + 1];
        MockMultipartFile file = new MockMultipartFile("file", "large.jpg", "image/jpeg", bytes);

        Result<TravelVO> result = controller.parseTravel(file, "user");

        assertEquals(413, result.getCode());
        assertEquals("图片过大，请压缩后重试", result.getMsg());
        verify(travelImageParseService, never()).parse(any(), anyString());
    }

    @Test
    void unsupportedMagicIsRejectedEvenWhenMimeClaimsJpeg() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
            "file", "fake.jpg", "image/jpeg", "not-an-image".getBytes()
        );

        Result<TravelVO> result = controller.parseTravel(file, "user");

        assertEquals(401, result.getCode());
        assertEquals("请选择 JPEG、PNG、GIF 或 WebP 图片", result.getMsg());
        verify(travelImageParseService, never()).parse(any(), anyString());
    }

    @Test
    void validImageIsParsedAndRateLimitedByUser() throws Exception {
        MockMultipartFile file = jpegFile();
        TravelVO travel = TravelVO.builder().type("Train").status("Pending").build();
        when(redisUtil.incr(anyString(), eq(1L))).thenReturn(1L);
        when(travelImageParseService.parse(any(byte[].class), eq("image/jpeg"))).thenReturn(travel);

        Result<TravelVO> result = controller.parseTravel(file, "user");

        assertEquals(0, result.getCode());
        assertEquals(travel, result.getData());
        verify(redisUtil).incr(anyString(), eq(1L));
        verify(redisUtil).expire(anyString(), eq(65L));
        verify(travelImageParseService).parse(any(byte[].class), eq("image/jpeg"));
    }

    @Test
    void sixthRequestInMinuteIsRejectedWithoutCallingModel() throws Exception {
        MockMultipartFile file = jpegFile();
        when(redisUtil.incr(anyString(), eq(1L))).thenReturn(6L);

        Result<TravelVO> result = controller.parseTravel(file, "user");

        assertEquals(ResultStatus.AI_RATE_LIMITED.getCode(), result.getCode());
        assertEquals(ResultStatus.AI_RATE_LIMITED.getMsg(), result.getMsg());
        verify(travelImageParseService, never()).parse(any(), anyString());
    }

    @Test
    void modelFailureReturnsBusinessError() throws Exception {
        MockMultipartFile file = jpegFile();
        when(redisUtil.incr(anyString(), eq(1L))).thenReturn(1L);
        when(travelImageParseService.parse(any(byte[].class), eq("image/jpeg")))
            .thenThrow(new CustomException(ResultStatus.AI_FORMAT_ERROR));

        Result<TravelVO> result = controller.parseTravel(file, "user");

        assertEquals(ResultStatus.AI_FORMAT_ERROR.getCode(), result.getCode());
    }

    @Test
    void expenseTypeUsesBuiltInAndCustomCategories() {
        when(redisUtil.incr(anyString(), eq(1L))).thenReturn(1L);
        when(expenseTaxonomyService.listCustomTypes("user")).thenReturn(List.of(
            ExpenseCustomTypeVO.builder()
                .id(1)
                .typeName("咖啡")
                .type("expense")
                .build()
        ));
        when(deepSeekService.inferExpenseType(eq("咖啡"), any())).thenReturn("咖啡");

        Result<String> result = controller.inferExpenseType(" 咖啡 ", "user");

        assertEquals(0, result.getCode());
        assertEquals("咖啡", result.getData());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<String>> categoriesCaptor =
            ArgumentCaptor.forClass(List.class);
        verify(deepSeekService).inferExpenseType(eq("咖啡"), categoriesCaptor.capture());
        assertTrue(categoriesCaptor.getValue().contains("交通"));
        assertTrue(categoriesCaptor.getValue().contains("工资"));
        assertTrue(categoriesCaptor.getValue().contains("咖啡"));
    }

    @Test
    void expenseTypeRejectsBlankLabelWithoutCallingModel() {
        Result<String> result = controller.inferExpenseType("  ", "user");

        assertEquals(ResultStatus.PARAM_VALID.getCode(), result.getCode());
        verify(deepSeekService, never()).inferExpenseType(anyString(), any());
    }

    @Test
    void expenseTypeReturnsBusinessErrorWhenModelCannotClassify() {
        when(redisUtil.incr(anyString(), eq(1L))).thenReturn(1L);
        when(expenseTaxonomyService.listCustomTypes("user")).thenReturn(List.of());
        when(deepSeekService.inferExpenseType(eq("未知"), any())).thenReturn(null);

        Result<String> result = controller.inferExpenseType("未知", "user");

        assertEquals(ResultStatus.AI_FORMAT_ERROR.getCode(), result.getCode());
    }

    @Test
    void judgeStreamsExpenseStructureAnalysis() throws Exception {
        when(activityService.hasQueryPermission(any())).thenReturn(true);
        when(expenseMapper.queryListBrief("activity")).thenReturn(List.of());

        ResponseEntity<StreamingResponseBody> response =
            controller.judge("activity", "member");

        assertEquals(200, response.getStatusCode().value());
        assertTrue(response.getHeaders().getContentType().isCompatibleWith(
            MediaType.TEXT_EVENT_STREAM
        ));
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        response.getBody().writeTo(output);
        verify(deepSeekService).engelExplain(eq(List.of()), any());
    }

    @Test
    void judgeRejectsCrossActivityAccess() {
        when(activityService.hasQueryPermission(any())).thenReturn(false);

        ResponseEntity<StreamingResponseBody> response =
            controller.judge("private", "outsider");

        assertEquals(403, response.getStatusCode().value());
        verify(expenseMapper, never()).queryListBrief(anyString());
        verify(deepSeekService, never()).engelExplain(any(), any());
    }

    @Test
    void nonBillingTextWithZeroAmountIsRejectedBeforeInsert() {
        when(activityService.hasQueryPermission(any())).thenReturn(true);
        when(deepSeekService.formatExpenses("你好")).thenReturn(
            List.of(Expense.builder()
                .type("其他")
                .label("问候")
                .price(0)
                .positive(0)
                .build())
        );

        Result<List<Expense>> result = controller.format("你好", "activity", "user");

        assertEquals(ResultStatus.AI_FORMAT_ERROR.getCode(), result.getCode());
        verify(expenseService, never()).insertExpensesAndCalcRemainingBudget(any());
    }

    @Test
    void validFormattedExpenseIsInserted() {
        when(activityService.hasQueryPermission(any())).thenReturn(true);
        Expense formatted = Expense.builder()
            .type("交通")
            .label("打车")
            .price(20)
            .positive(0)
            .build();
        when(deepSeekService.formatExpenses("打车20元")).thenReturn(List.of(formatted));

        Result<List<Expense>> result =
            controller.format("打车20元", "activity", "user");

        assertEquals(0, result.getCode());
        assertEquals(1, result.getData().size());
        assertEquals("user", result.getData().get(0).getUserId());
        assertEquals("activity", result.getData().get(0).getActivityId());
        verify(expenseService).insertExpensesAndCalcRemainingBudget(List.of(formatted));
    }

    @Test
    void multipleFormattedExpensesAreInsertedTogetherWithTheirOccurrenceTimes() {
        when(activityService.hasQueryPermission(any())).thenReturn(true);
        Date breakfastTime = Date.from(Instant.parse("2026-12-14T00:30:00Z"));
        Date taxiTime = Date.from(Instant.parse("2026-12-15T04:00:00Z"));
        Expense breakfast = Expense.builder()
            .type("美食")
            .label("早餐")
            .price(15)
            .positive(0)
            .expenseTime(breakfastTime)
            .build();
        Expense taxi = Expense.builder()
            .type("交通")
            .label("打车")
            .price(32)
            .positive(0)
            .expenseTime(taxiTime)
            .build();
        when(deepSeekService.formatExpenses("前天早餐15，昨天打车32"))
            .thenReturn(List.of(breakfast, taxi));

        Result<List<Expense>> result =
            controller.format("前天早餐15，昨天打车32", "activity", "user");

        assertEquals(0, result.getCode());
        assertEquals(2, result.getData().size());
        assertEquals(breakfastTime, result.getData().get(0).getExpenseTime());
        assertEquals(taxiTime, result.getData().get(1).getExpenseTime());
        verify(expenseService).insertExpensesAndCalcRemainingBudget(List.of(breakfast, taxi));
        verify(expenseService, never()).insertExpenseAndCalcRemainingBudget(any());
    }

    @Test
    void invalidItemRejectsTheWholeBatchBeforeInsert() {
        when(activityService.hasQueryPermission(any())).thenReturn(true);
        Expense valid = Expense.builder()
            .type("美食")
            .label("早餐")
            .price(15)
            .positive(0)
            .build();
        Expense invalid = Expense.builder()
            .type("交通")
            .label("打车")
            .price(0)
            .positive(0)
            .build();
        when(deepSeekService.formatExpenses("早餐15，打车")).thenReturn(List.of(valid, invalid));

        Result<List<Expense>> result =
            controller.format("早餐15，打车", "activity", "user");

        assertEquals(ResultStatus.AI_FORMAT_ERROR.getCode(), result.getCode());
        verify(expenseService, never()).insertExpensesAndCalcRemainingBudget(any());
    }

    @Test
    void chatUsesUserPersonaAndNeverWritesExpense() {
        when(redisUtil.incr(anyString(), eq(1L))).thenReturn(1L);
        User user = User.builder()
            .userId("user")
            .relationship("朋友")
            .salutation("小张")
            .personality("温和")
            .build();
        when(userService.getUserByUserId("user")).thenReturn(user);
        when(deepSeekService.chat(eq("今天有点累"), any(AIConfig.class)))
            .thenReturn("那就先休息一下，别把所有事都压在今天。");

        Result<String> result = controller.chat(" 今天有点累 ", null, "user");

        assertEquals(0, result.getCode());
        assertEquals("那就先休息一下，别把所有事都压在今天。", result.getData());
        ArgumentCaptor<AIConfig> configCaptor = ArgumentCaptor.forClass(AIConfig.class);
        verify(deepSeekService).chat(eq("今天有点累"), configCaptor.capture());
        assertEquals("朋友", configCaptor.getValue().getRelationship());
        assertEquals("小张", configCaptor.getValue().getSalutation());
        assertEquals("温和", configCaptor.getValue().getPersonality());
        verify(activityService, never()).hasQueryPermission(any());
        verifyNoInteractions(expenseService);
    }

    @Test
    void chatValidatesInputAndActivityPermission() {
        assertEquals(
            ResultStatus.PARAM_VALID.getCode(),
            controller.chat(" ", null, "user").getCode()
        );
        assertEquals(
            ResultStatus.PARAM_VALID.getCode(),
            controller.chat("a".repeat(501), null, "user").getCode()
        );

        when(activityService.hasQueryPermission(any())).thenReturn(false);
        Result<String> forbidden = controller.chat("你好", "private", "user");

        assertEquals(ResultStatus.NOT_OWN_RESOURCE.getCode(), forbidden.getCode());
        verify(deepSeekService, never()).chat(anyString(), any());
    }

    @Test
    void chatRateLimitStopsProviderCall() {
        when(redisUtil.incr(anyString(), eq(1L))).thenReturn(21L);

        Result<String> result = controller.chat("你好", null, "user");

        assertEquals(ResultStatus.AI_RATE_LIMITED.getCode(), result.getCode());
        verify(deepSeekService, never()).chat(anyString(), any());
    }

    @Test
    void chatProviderFailureReturnsBusinessError() {
        when(redisUtil.incr(anyString(), eq(1L))).thenReturn(1L);
        when(userService.getUserByUserId("user")).thenReturn(null);
        when(deepSeekService.chat(eq("你好"), any()))
            .thenThrow(new IllegalStateException("provider down"));

        Result<String> result = controller.chat("你好", null, "user");

        assertEquals(ResultStatus.AI_CHAT_ERROR.getCode(), result.getCode());
        assertEquals(ResultStatus.AI_CHAT_ERROR.getMsg(), result.getMsg());
    }

    @Test
    void chatRejectsBlankProviderReply() {
        when(redisUtil.incr(anyString(), eq(1L))).thenReturn(1L);
        when(userService.getUserByUserId("user")).thenReturn(null);
        when(deepSeekService.chat(eq("你好"), any())).thenReturn("  ");

        Result<String> result = controller.chat("你好", null, "user");

        assertEquals(ResultStatus.AI_CHAT_ERROR.getCode(), result.getCode());
    }

    @Test
    void asrSessionReturnsTemporaryWebSocketCredentials() throws Exception {
        QwenAsrSessionVO session = QwenAsrSessionVO.builder()
            .token("st-test")
            .expiresAt(123L)
            .workspaceId("workspace")
            .wsUrl("wss://example/realtime")
            .model("qwen3-asr-flash-realtime")
            .build();
        when(redisUtil.incr(anyString(), eq(1L))).thenReturn(1L);
        when(qwenAsrSessionService.createSession()).thenReturn(session);

        Result<QwenAsrSessionVO> result = controller.asrSession("user");

        assertEquals(0, result.getCode());
        assertEquals("st-test", result.getData().getToken());
        verify(qwenAsrSessionService).createSession();
        verifyNoInteractions(expenseService);
    }

    @Test
    void asrSessionIsRateLimitedByUser() throws Exception {
        when(redisUtil.incr(anyString(), eq(1L))).thenReturn(6L);

        Result<QwenAsrSessionVO> result = controller.asrSession("user");

        assertEquals(ResultStatus.AI_RATE_LIMITED.getCode(), result.getCode());
        verify(qwenAsrSessionService, never()).createSession();
    }

    @Test
    void asrSessionProviderFailureReturnsBusinessError() throws Exception {
        when(redisUtil.incr(anyString(), eq(1L))).thenReturn(1L);
        when(qwenAsrSessionService.createSession())
            .thenThrow(new IllegalStateException("provider down"));

        Result<QwenAsrSessionVO> result = controller.asrSession("user");

        assertEquals(ResultStatus.AI_ASR_ERROR.getCode(), result.getCode());
    }

    private MockMultipartFile jpegFile() {
        return new MockMultipartFile(
            "file",
            "trip.jpg",
            "image/jpeg",
            new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x01}
        );
    }

}

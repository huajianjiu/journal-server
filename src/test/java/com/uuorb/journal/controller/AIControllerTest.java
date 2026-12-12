package com.uuorb.journal.controller;

import com.uuorb.journal.constant.ResultStatus;
import com.uuorb.journal.controller.vo.ExpenseCustomTypeVO;
import com.uuorb.journal.controller.vo.Result;
import com.uuorb.journal.controller.vo.TravelVO;
import com.uuorb.journal.exception.CustomException;
import com.uuorb.journal.mapper.ExpenseMapper;
import com.uuorb.journal.service.ActivityService;
import com.uuorb.journal.service.AiService;
import com.uuorb.journal.service.ExpenseTaxonomyService;
import com.uuorb.journal.service.TravelImageParseService;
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
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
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

    private MockMultipartFile jpegFile() {
        return new MockMultipartFile(
            "file",
            "trip.jpg",
            "image/jpeg",
            new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x01}
        );
    }
}

package com.uuorb.journal.controller;

import com.uuorb.journal.constant.ResultStatus;
import com.uuorb.journal.controller.vo.Result;
import com.uuorb.journal.controller.vo.TravelVO;
import com.uuorb.journal.exception.CustomException;
import com.uuorb.journal.service.TravelImageParseService;
import com.uuorb.journal.util.RedisUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AIControllerTest {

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

    private MockMultipartFile jpegFile() {
        return new MockMultipartFile(
            "file",
            "trip.jpg",
            "image/jpeg",
            new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x01}
        );
    }
}

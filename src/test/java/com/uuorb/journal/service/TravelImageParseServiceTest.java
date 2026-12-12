package com.uuorb.journal.service;

import com.uuorb.journal.constant.ResultStatus;
import com.uuorb.journal.controller.vo.TravelVO;
import com.uuorb.journal.exception.CustomException;
import com.uuorb.journal.model.llm.ChatMessage;
import com.uuorb.journal.util.DeepSeekUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.AdditionalMatchers.aryEq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TravelImageParseServiceTest {

    @Mock
    private DeepSeekUtils deepSeekUtils;

    private TravelImageParseService service;

    @BeforeEach
    void setUp() {
        service = new TravelImageParseService(deepSeekUtils, "deepseek-flash");
    }

    @Test
    void parsesTrainJsonAndNormalizesNestedContract() throws Exception {
        whenModelReturns("""
            {
              "type": "Train",
              "transport": {"number": " G1234 ", "duration": "2小时18分"},
              "departure": {
                "city": "上海",
                "station_airport": "虹桥站",
                "time": "8:05",
                "date": "2026年12月20日",
                "gate_platform": "8A"
              },
              "arrival": {
                "city": "北京",
                "station_airport": "北京南站",
                "time": "次日 12：30",
                "day_diff": 9
              },
              "finance": {"seat_class": "二等座", "seat_detail": "12车05A"},
              "meta": {"remark": "带身份证"}
            }
            """);

        TravelVO result = service.parse(new byte[]{1}, "image/jpeg");

        assertEquals("Train", result.getType());
        assertEquals("Pending", result.getStatus());
        assertEquals("G1234", result.getTransport().getNumber());
        assertEquals("08:05", result.getDeparture().getTime());
        assertEquals("2026-12-20", result.getDeparture().getDate());
        assertEquals("12:30", result.getArrival().getTime());
        assertEquals(1, result.getArrival().getDayDiff());
        assertNull(result.getId());
        assertNull(result.getIndexOrder());
        verify(deepSeekUtils).chatVision(
            eq("deepseek-flash"),
            anyString(),
            aryEq(new byte[]{1}),
            eq("image/jpeg")
        );
    }

    @Test
    void parsesMarkdownWrappedFlightJson() throws Exception {
        whenModelReturns("""
            ```json
            {
              "type": "Flight",
              "transport": {"number": "MU5101"},
              "departure": {"city": "上海", "date": "2026/12/21", "time": "09:10"},
              "arrival": {"city": "北京", "time": "11:25", "day_diff": 0}
            }
            ```
            """);

        TravelVO result = service.parse(new byte[]{2}, "image/png");

        assertEquals("Flight", result.getType());
        assertEquals("2026-12-21", result.getDeparture().getDate());
        assertEquals("MU5101", result.getTransport().getNumber());
    }

    @Test
    void invalidDatesTimesAndDayDiffBecomeSafeDefaults() throws Exception {
        whenModelReturns("""
            {
              "type": "Bus",
              "transport": {"number": "A1"},
              "departure": {"city": "上海", "date": "2026-02-30", "time": "25:99"},
              "arrival": {"city": "苏州", "time": "no-time", "day_diff": -2}
            }
            """);

        TravelVO result = service.parse(new byte[]{3}, "image/webp");

        assertEquals("Train", result.getType());
        assertEquals("", result.getDeparture().getDate());
        assertEquals("", result.getDeparture().getTime());
        assertEquals("", result.getArrival().getTime());
        assertEquals(0, result.getArrival().getDayDiff());
    }

    @Test
    void missingFieldsStillReturnPartialDraft() throws Exception {
        whenModelReturns("""
            {
              "departure": {"city": "杭州"},
              "arrival": {"city": "南京"}
            }
            """);

        TravelVO result = service.parse(new byte[]{4}, "image/gif");

        assertEquals("Train", result.getType());
        assertEquals("", result.getTransport().getNumber());
        assertEquals("杭州", result.getDeparture().getCity());
        assertEquals("", result.getDeparture().getDate());
        assertEquals("南京", result.getArrival().getCity());
    }

    @Test
    void allEmptyFactFieldsReturnNotRecognizedError() {
        whenModelReturns("""
            {
              "type": "",
              "transport": {"number": ""},
              "departure": {"city": "", "date": "", "time": ""},
              "arrival": {"city": "", "time": ""}
            }
            """);

        CustomException error = assertThrows(
            CustomException.class,
            () -> service.parse(new byte[]{5}, "image/jpeg")
        );

        assertEquals(ResultStatus.AI_TRAVEL_NOT_RECOGNIZED, error.getCustomErrEnum());
    }

    @Test
    void deepSeekExceptionReturnsBusinessErrorWithoutLeakingContent() {
        when(deepSeekUtils.chatVision(anyString(), anyString(), any(byte[].class), anyString()))
            .thenThrow(new IllegalStateException("provider failed"));

        CustomException error = assertThrows(
            CustomException.class,
            () -> service.parse(new byte[]{6}, "image/jpeg")
        );

        assertEquals(ResultStatus.AI_TRAVEL_PARSE_FAILED, error.getCustomErrEnum());
    }

    private void whenModelReturns(String content) {
        when(deepSeekUtils.chatVision(
            eq("deepseek-flash"),
            anyString(),
            any(byte[].class),
            anyString()
        )).thenReturn(new ChatMessage("assistant", content));
    }
}

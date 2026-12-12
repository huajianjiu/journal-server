package com.uuorb.journal.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.uuorb.journal.controller.vo.Result;
import com.uuorb.journal.controller.vo.TravelVO;
import com.uuorb.journal.service.TravelService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TravelControllerTest {

    @Mock
    private TravelService service;

    @InjectMocks
    private TravelController controller;

    @Test
    void listReturnsArrayDataAndKeepsNestedJsonContract() throws Exception {
        TravelVO travel = validTravel(12);
        when(service.list("jwt-user")).thenReturn(List.of(travel));

        Result<List<TravelVO>> result = controller.list("jwt-user");

        assertEquals(0, result.getCode());
        assertTrue(result.getData() instanceof List);
        assertEquals(12, result.getData().get(0).getId());
        String json = new ObjectMapper().writeValueAsString(result.getData().get(0));
        assertTrue(json.contains("\"index_order\":0"));
        assertTrue(json.contains("\"transport\""));
        assertTrue(json.contains("\"station_airport\""));
        assertTrue(json.contains("\"gate_platform\""));
        assertTrue(json.contains("\"day_diff\""));
        assertTrue(json.contains("\"seat_class\""));
        assertTrue(json.contains("\"meta\""));
    }

    @Test
    void saveReturnsCreatedTravelWithGeneratedId() throws Exception {
        TravelVO request = validTravel(null);
        TravelVO created = validTravel(12);
        when(service.create("jwt-user", request)).thenReturn(created);

        Result<TravelVO> result = controller.save("jwt-user", request);

        assertEquals(0, result.getCode());
        assertEquals(12, result.getData().getId());
        verify(service).create("jwt-user", request);
    }

    @Test
    void editReturnsUpdatedTravel() throws Exception {
        TravelVO request = validTravel(12);
        when(service.update("jwt-user", request)).thenReturn(request);

        Result<TravelVO> result = controller.edit("jwt-user", request);

        assertEquals(0, result.getCode());
        assertEquals(12, result.getData().getId());
    }

    @Test
    void editWithoutIdReturnsParameterError() throws Exception {
        Result<TravelVO> result = controller.edit("jwt-user", validTravel(null));

        assertEquals(401, result.getCode());
        verify(service, never()).update("jwt-user", validTravel(null));
    }

    @Test
    void reorderAndDeleteReturnNullData() throws Exception {
        List<TravelVO> ordered = List.of(validTravel(1), validTravel(2));

        Result<Void> reorderResult = controller.reorder("jwt-user", ordered);
        Result<Void> deleteResult = controller.delete("jwt-user", 1);

        assertEquals(0, reorderResult.getCode());
        assertNull(reorderResult.getData());
        assertEquals(0, deleteResult.getCode());
        assertNull(deleteResult.getData());
        verify(service).reorder("jwt-user", ordered);
        verify(service).delete("jwt-user", 1);
    }

    @Test
    void deleteWithoutPathIdReturnsParameterError() throws Exception {
        Result<Void> result = controller.delete("jwt-user", null);

        assertEquals(401, result.getCode());
        verify(service, never()).delete("jwt-user", null);
    }

    private TravelVO validTravel(Integer id) {
        return TravelVO.builder()
                .id(id)
                .type("Train")
                .status("Pending")
                .indexOrder(0)
                .transport(TravelVO.TransportVO.builder()
                        .number("G1234")
                        .duration("2小时18分")
                        .build())
                .departure(TravelVO.DepartureVO.builder()
                        .city("上海")
                        .stationAirport("虹桥站")
                        .time("08:15")
                        .date("2026-12-20")
                        .gatePlatform("8A")
                        .build())
                .arrival(TravelVO.ArrivalVO.builder()
                        .city("北京")
                        .stationAirport("北京南站")
                        .time("10:33")
                        .dayDiff(0)
                        .build())
                .finance(TravelVO.FinanceVO.builder()
                        .seatClass("二等座")
                        .seatDetail("12车05A")
                        .build())
                .meta(TravelVO.MetaVO.builder().remark("带身份证").build())
                .build();
    }
}

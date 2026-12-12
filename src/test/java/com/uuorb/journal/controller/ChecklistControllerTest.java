package com.uuorb.journal.controller;

import com.uuorb.journal.controller.vo.ChecklistItemVO;
import com.uuorb.journal.controller.vo.Result;
import com.uuorb.journal.controller.vo.TripChecklistVO;
import com.uuorb.journal.service.ChecklistService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChecklistControllerTest {

    @Mock
    private ChecklistService service;

    @InjectMocks
    private ChecklistController controller;

    @Test
    void tripListReturnsArrayAndCurrentCanReturnNullWithSuccessCode() {
        TripChecklistVO trip = trip(1, true);
        when(service.listTrips("user")).thenReturn(List.of(trip));
        when(service.currentTrip("user")).thenReturn(null);

        Result<List<TripChecklistVO>> listResult = controller.listTrips("user");
        Result<TripChecklistVO> currentResult = controller.currentTrip("user");

        assertEquals(0, listResult.getCode());
        assertEquals(List.of(trip), listResult.getData());
        assertEquals(0, currentResult.getCode());
        assertNull(currentResult.getData());
    }

    @Test
    void detailAndCreateUseJwtUser() throws Exception {
        TripChecklistVO request = TripChecklistVO.builder().name("出差").build();
        TripChecklistVO created = trip(12, true);
        when(service.getTrip("user", 12)).thenReturn(created);
        when(service.createTrip("user", request)).thenReturn(created);

        Result<TripChecklistVO> detailResult = controller.tripDetail("user", 12);
        Result<TripChecklistVO> createResult = controller.createTrip("user", request);

        assertEquals(0, detailResult.getCode());
        assertEquals(12, detailResult.getData().getId());
        assertEquals(0, createResult.getCode());
        verify(service).getTrip("user", 12);
        verify(service).createTrip("user", request);
    }

    @Test
    void missingBodiesAndIdsReturnParameterErrors() throws Exception {
        Result<TripChecklistVO> createResult = controller.createTrip("user", null);
        Result<TripChecklistVO> detailResult = controller.tripDetail("user", null);
        Result<ChecklistItemVO> addResult = controller.addItem("user", null);
        Result<ChecklistItemVO> updateResult = controller.updateItem("user", null);
        Result<Void> deleteResult = controller.deleteItem("user", null);

        assertEquals(401, createResult.getCode());
        assertEquals(401, detailResult.getCode());
        assertEquals(401, addResult.getCode());
        assertEquals(401, updateResult.getCode());
        assertEquals(401, deleteResult.getCode());
        verify(service, never()).createTrip("user", null);
    }

    @Test
    void itemRoutesReturnServiceResults() throws Exception {
        ChecklistItemVO item = ChecklistItemVO.builder()
            .id(31)
            .userId("user")
            .name("身份证")
            .category("证件")
            .createTime("2026-12-12 18:00:00")
            .build();
        ChecklistItemVO request = ChecklistItemVO.builder()
            .name("身份证")
            .category("证件")
            .build();
        when(service.listItems("user")).thenReturn(List.of(item));
        when(service.createItem("user", request)).thenReturn(item);
        when(service.updateItem("user", item)).thenReturn(item);

        Result<List<ChecklistItemVO>> listResult = controller.listItems("user");
        Result<ChecklistItemVO> addResult = controller.addItem("user", request);
        Result<ChecklistItemVO> updateResult = controller.updateItem("user", item);
        Result<Void> deleteResult = controller.deleteItem("user", 31);

        assertEquals(0, listResult.getCode());
        assertEquals(31, listResult.getData().get(0).getId());
        assertEquals(0, addResult.getCode());
        assertEquals(0, updateResult.getCode());
        assertEquals(0, deleteResult.getCode());
        assertTrue(listResult.getData().get(0).getUserId().equals("user"));
        verify(service).deleteItem("user", 31);
    }

    private TripChecklistVO trip(int id, boolean current) {
        return TripChecklistVO.builder()
            .id(id)
            .name("清单")
            .current(current)
            .itemList(List.of())
            .build();
    }
}

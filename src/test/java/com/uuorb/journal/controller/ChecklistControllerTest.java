package com.uuorb.journal.controller;

import com.uuorb.journal.controller.vo.ChecklistItemVO;
import com.uuorb.journal.controller.vo.ChecklistTemplateVO;
import com.uuorb.journal.controller.vo.Result;
import com.uuorb.journal.controller.vo.TemplateInstantiateVO;
import com.uuorb.journal.controller.vo.TripChecklistItemVO;
import com.uuorb.journal.controller.vo.TripChecklistVO;
import com.uuorb.journal.service.ChecklistService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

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

    @Test
    void completeTripRoutesDelegateToService() throws Exception {
        TripChecklistVO request = trip(12, true);
        TripChecklistItemVO item = TripChecklistItemVO.builder()
            .id(31).tripId(12).itemName("身份证").quantity(1).isPacked(true).build();
        TemplateInstantiateVO instantiate = new TemplateInstantiateVO();
        instantiate.setSourceTemplateId(5);
        instantiate.setName("上海出差");
        when(service.updateTrip("user", request)).thenReturn(request);
        when(service.toggleTripItem("user", 31, true)).thenReturn(item);
        when(service.switchCurrentTrip("user", 12)).thenReturn(request);
        when(service.instantiateTemplate("user", instantiate)).thenReturn(request);

        assertEquals(0, controller.updateTrip("user", request).getCode());
        assertEquals(0, controller.toggleTripItem("user", 31, true).getCode());
        assertEquals(0, controller.switchCurrentTrip("user", 12).getCode());
        assertEquals(0, controller.deleteTrip("user", 12).getCode());
        assertEquals(0, controller.instantiateTemplate("user", instantiate).getCode());
    }

    @Test
    void templateRoutesDelegateToService() throws Exception {
        ChecklistTemplateVO template = ChecklistTemplateVO.builder()
            .id(5)
            .userId("user")
            .name("周末")
            .category("旅行")
            .itemCount(0)
            .itemList(List.of())
            .build();
        when(service.listTemplates("user")).thenReturn(List.of(template));
        when(service.createTemplate("user", template)).thenReturn(template);
        when(service.updateTemplate("user", template)).thenReturn(template);
        when(service.copyTemplate("user", 5, "副本")).thenReturn(template);

        assertEquals(0, controller.listTemplates("user").getCode());
        assertEquals(0, controller.createTemplate("user", template).getCode());
        assertEquals(0, controller.updateTemplate("user", template).getCode());
        assertEquals(0, controller.deleteTemplate("user", 5).getCode());
        assertEquals(0,
            controller.copyTemplate("user", 5, Map.of("newTemplateName", "副本")).getCode());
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

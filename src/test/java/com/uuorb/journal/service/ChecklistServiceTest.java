package com.uuorb.journal.service;

import com.uuorb.journal.constant.ResultStatus;
import com.uuorb.journal.controller.vo.ChecklistItemVO;
import com.uuorb.journal.controller.vo.TripChecklistVO;
import com.uuorb.journal.exception.CustomException;
import com.uuorb.journal.mapper.ChecklistItemMapper;
import com.uuorb.journal.mapper.ChecklistTripMapper;
import com.uuorb.journal.model.ChecklistItem;
import com.uuorb.journal.model.ChecklistTrip;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChecklistServiceTest {

    @Mock
    private ChecklistTripMapper tripMapper;

    @Mock
    private ChecklistItemMapper itemMapper;

    @InjectMocks
    private ChecklistService service;

    @Test
    void emptyTripListAndMissingCurrentAreNormalStates() {
        when(tripMapper.selectByUserId("user")).thenReturn(List.of());
        when(tripMapper.selectCurrentByUserId("user")).thenReturn(null);

        assertTrue(service.listTrips("user").isEmpty());
        assertNull(service.currentTrip("user"));
    }

    @Test
    void firstTripLocksUserRowAndBecomesCurrentWithGeneratedId() throws Exception {
        when(tripMapper.lockUserRow("user")).thenReturn(1);
        when(tripMapper.countActiveByUserId("user")).thenReturn(0);
        when(tripMapper.insert(any(ChecklistTrip.class))).thenAnswer(invocation -> {
            ChecklistTrip inserted = invocation.getArgument(0);
            inserted.setId(12);
            return 1;
        });

        TripChecklistVO result =
            service.createTrip("user", TripChecklistVO.builder().name(" 出差 ").build());

        ArgumentCaptor<ChecklistTrip> captor = ArgumentCaptor.forClass(ChecklistTrip.class);
        verify(tripMapper).lockUserRow("user");
        verify(tripMapper).insert(captor.capture());
        assertEquals(12, result.getId());
        assertEquals("出差", result.getName());
        assertTrue(result.getCurrent());
        assertTrue(result.getItemList().isEmpty());
        assertTrue(captor.getValue().getCurrent());
        assertEquals("user", captor.getValue().getUserId());
    }

    @Test
    void secondTripIsNotCurrent() throws Exception {
        when(tripMapper.lockUserRow("user")).thenReturn(1);
        when(tripMapper.countActiveByUserId("user")).thenReturn(1);
        when(tripMapper.insert(any(ChecklistTrip.class))).thenAnswer(invocation -> {
            ChecklistTrip inserted = invocation.getArgument(0);
            inserted.setId(13);
            return 1;
        });

        TripChecklistVO result =
            service.createTrip("user", TripChecklistVO.builder().name("周末").build());

        assertFalse(result.getCurrent());
    }

    @Test
    void tripDetailRejectsAnotherUsersId() {
        when(tripMapper.selectByIdAndUserId(8, "user")).thenReturn(null);

        CustomException error = assertThrows(
            CustomException.class,
            () -> service.getTrip("user", 8)
        );

        assertEquals(ResultStatus.NOT_OWN_RESOURCE, error.getCustomErrEnum());
    }

    @Test
    void tripListFiltersSoftDeletedRowsDefensively() {
        ChecklistTrip active = ChecklistTrip.builder()
            .id(1).userId("user").name("active").current(true).build();
        ChecklistTrip deleted = ChecklistTrip.builder()
            .id(2).userId("user").name("deleted").current(false)
            .deletedAt(LocalDateTime.now()).build();
        when(tripMapper.selectByUserId("user")).thenReturn(List.of(active, deleted));

        List<TripChecklistVO> result = service.listTrips("user");

        assertEquals(1, result.size());
        assertEquals(1, result.get(0).getId());
    }

    @Test
    void createsItemWithRealIdAndDefaultCategory() throws Exception {
        ChecklistItem persisted = ChecklistItem.builder()
            .id(31)
            .userId("user")
            .name("身份证")
            .category("其它")
            .createTime(LocalDateTime.of(2026, 12, 12, 18, 0))
            .build();
        when(itemMapper.insert(any(ChecklistItem.class))).thenAnswer(invocation -> {
            ChecklistItem inserted = invocation.getArgument(0);
            inserted.setId(31);
            return 1;
        });
        when(itemMapper.selectByIdAndUserId(31, "user")).thenReturn(persisted);

        ChecklistItemVO result = service.createItem(
            "user",
            ChecklistItemVO.builder().name(" 身份证 ").category("  ").build()
        );

        assertEquals(31, result.getId());
        assertEquals("user", result.getUserId());
        assertEquals("身份证", result.getName());
        assertEquals("其它", result.getCategory());
        assertEquals("2026-12-12 18:00:00", result.getCreateTime());
    }

    @Test
    void itemListFiltersSoftDeletedRowsDefensively() {
        ChecklistItem active = ChecklistItem.builder()
            .id(1).userId("user").name("active").category("证件").build();
        ChecklistItem deleted = ChecklistItem.builder()
            .id(2).userId("user").name("deleted").category("证件")
            .deletedAt(LocalDateTime.now()).build();
        when(itemMapper.selectByUserId("user")).thenReturn(List.of(active, deleted));

        List<ChecklistItemVO> result = service.listItems("user");

        assertEquals(1, result.size());
        assertEquals(1, result.get(0).getId());
    }

    @Test
    void updateRejectsAnotherUsersItem() {
        ChecklistItemVO request = ChecklistItemVO.builder()
            .id(8).name("护照").category("证件").build();
        when(itemMapper.updateByIdAndUserId(any(ChecklistItem.class))).thenReturn(0);

        CustomException error = assertThrows(
            CustomException.class,
            () -> service.updateItem("user", request)
        );

        assertEquals(ResultStatus.NOT_OWN_RESOURCE, error.getCustomErrEnum());
        verify(itemMapper, never()).selectByIdAndUserId(anyInt(), anyString());
    }

    @Test
    void deleteRejectsAnotherUsersItem() {
        when(itemMapper.softDeleteByIdAndUserId(8, "user")).thenReturn(0);

        CustomException error = assertThrows(
            CustomException.class,
            () -> service.deleteItem("user", 8)
        );

        assertEquals(ResultStatus.NOT_OWN_RESOURCE, error.getCustomErrEnum());
    }

    @Test
    void blankTripAndItemNamesAreRejected() {
        CustomException tripError = assertThrows(
            CustomException.class,
            () -> service.createTrip("user", TripChecklistVO.builder().name("   ").build())
        );
        CustomException itemError = assertThrows(
            CustomException.class,
            () -> service.createItem("user", ChecklistItemVO.builder().name(" ").build())
        );

        assertEquals(ResultStatus.PARAM_VALID, tripError.getCustomErrEnum());
        assertEquals(ResultStatus.PARAM_VALID, itemError.getCustomErrEnum());
        verify(tripMapper, never()).lockUserRow(anyString());
    }
}

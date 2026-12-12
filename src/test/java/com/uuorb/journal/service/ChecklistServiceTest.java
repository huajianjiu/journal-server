package com.uuorb.journal.service;

import com.uuorb.journal.constant.ResultStatus;
import com.uuorb.journal.controller.vo.ChecklistItemVO;
import com.uuorb.journal.controller.vo.ChecklistTemplateItemVO;
import com.uuorb.journal.controller.vo.ChecklistTemplateVO;
import com.uuorb.journal.controller.vo.TemplateInstantiateVO;
import com.uuorb.journal.controller.vo.TripChecklistItemVO;
import com.uuorb.journal.controller.vo.TripChecklistVO;
import com.uuorb.journal.exception.CustomException;
import com.uuorb.journal.mapper.ChecklistItemMapper;
import com.uuorb.journal.mapper.ChecklistTemplateItemMapper;
import com.uuorb.journal.mapper.ChecklistTemplateMapper;
import com.uuorb.journal.mapper.ChecklistTripItemMapper;
import com.uuorb.journal.mapper.ChecklistTripMapper;
import com.uuorb.journal.model.ChecklistItem;
import com.uuorb.journal.model.ChecklistTemplate;
import com.uuorb.journal.model.ChecklistTemplateItem;
import com.uuorb.journal.model.ChecklistTrip;
import com.uuorb.journal.model.ChecklistTripItem;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChecklistServiceTest {

    @Mock
    private ChecklistTripMapper tripMapper;

    @Mock
    private ChecklistItemMapper itemMapper;

    @Mock
    private ChecklistTripItemMapper tripItemMapper;

    @Mock
    private ChecklistTemplateMapper templateMapper;

    @Mock
    private ChecklistTemplateItemMapper templateItemMapper;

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
    void updateTripKeepsExistingIdsAndReturnsInsertedIds() throws Exception {
        ChecklistTrip trip = ChecklistTrip.builder()
            .id(12).userId("user").name("出差").current(true).build();
        ChecklistTripItem existing = ChecklistTripItem.builder()
            .id(31).tripId(12).itemName("身份证").quantity(1).packed(false).indexOrder(0).build();
        when(tripMapper.selectByIdAndUserIdForUpdate(12, "user")).thenReturn(trip);
        when(tripMapper.updateNameByIdAndUserId(12, "user", "出差")).thenReturn(1);
        when(tripItemMapper.selectByTripIdForUpdate(12)).thenReturn(List.of(existing));
        when(tripItemMapper.updateByIdAndUserId(any(ChecklistTripItem.class), eq("user"))).thenReturn(1);
        when(tripItemMapper.insert(any(ChecklistTripItem.class))).thenAnswer(invocation -> {
            ChecklistTripItem inserted = invocation.getArgument(0);
            inserted.setId(32);
            return 1;
        });
        when(tripMapper.selectByIdAndUserId(12, "user")).thenReturn(trip);
        when(tripItemMapper.selectByTripId(12)).thenReturn(List.of(
            existing,
            ChecklistTripItem.builder()
                .id(32).tripId(12).itemName("充电器").quantity(2).packed(true).indexOrder(1).build()
        ));

        TripChecklistVO request = TripChecklistVO.builder()
            .id(12)
            .name("出差")
            .itemList(List.of(
                TripChecklistItemVO.builder()
                    .id(31).tripId(12).itemName("身份证").quantity(1).isPacked(false).build(),
                TripChecklistItemVO.builder()
                    .id(0).tripId(12).itemName("充电器").quantity(2).isPacked(true).build()
            ))
            .build();

        TripChecklistVO result = service.updateTrip("user", request);

        assertEquals(List.of(31, 32),
            result.getItemList().stream().map(TripChecklistItemVO::getId).toList());
        verify(tripItemMapper).softDeleteMissing(12, "user", List.of(31, 32));
    }

    @Test
    void updateTripRejectsDuplicateAndInvalidItems() {
        ChecklistTrip trip = ChecklistTrip.builder()
            .id(12).userId("user").name("出差").current(true).build();
        when(tripMapper.selectByIdAndUserIdForUpdate(12, "user")).thenReturn(trip);
        when(tripItemMapper.selectByTripIdForUpdate(12)).thenReturn(List.of(
            ChecklistTripItem.builder()
                .id(31).tripId(12).itemName("身份证").quantity(1).packed(false).build(),
            ChecklistTripItem.builder()
                .id(32).tripId(12).itemName("充电器").quantity(1).packed(false).build()
        ));
        when(tripItemMapper.updateByIdAndUserId(any(ChecklistTripItem.class), eq("user"))).thenReturn(1);

        TripChecklistVO duplicateIds = TripChecklistVO.builder().id(12).name("出差")
            .itemList(List.of(item(31, "身份证", 1), item(31, "护照", 1))).build();
        TripChecklistVO duplicateNames = TripChecklistVO.builder().id(12).name("出差")
            .itemList(List.of(item(31, "身份证", 1), item(32, "身份证", 1))).build();
        TripChecklistVO badQuantity = TripChecklistVO.builder().id(12).name("出差")
            .itemList(List.of(item(31, "身份证", 0))).build();

        assertEquals(ResultStatus.PARAM_VALID,
            assertThrows(CustomException.class, () -> service.updateTrip("user", duplicateIds))
                .getCustomErrEnum());
        assertEquals(ResultStatus.PARAM_VALID,
            assertThrows(CustomException.class, () -> service.updateTrip("user", duplicateNames))
                .getCustomErrEnum());
        assertEquals(ResultStatus.PARAM_VALID,
            assertThrows(CustomException.class, () -> service.updateTrip("user", badQuantity))
                .getCustomErrEnum());
    }

    @Test
    void toggleItemIsIdempotentAndRejectsCrossUser() throws Exception {
        ChecklistTripItem packed = ChecklistTripItem.builder()
            .id(31).tripId(12).itemName("身份证").quantity(1).packed(true).build();
        when(tripItemMapper.togglePackedByIdAndUserId(31, "user", true)).thenReturn(1);
        when(tripItemMapper.selectByIdAndUserId(31, "user")).thenReturn(packed);
        when(tripItemMapper.togglePackedByIdAndUserId(31, "other", false)).thenReturn(0);

        TripChecklistItemVO result = service.toggleTripItem("user", 31, true);

        assertTrue(result.getIsPacked());
        assertEquals(ResultStatus.NOT_OWN_RESOURCE,
            assertThrows(CustomException.class,
                () -> service.toggleTripItem("other", 31, false)).getCustomErrEnum());
    }

    @Test
    void switchingCurrentKeepsOnlyTargetCurrent() throws Exception {
        ChecklistTrip target = ChecklistTrip.builder()
            .id(2).userId("user").name("周末").current(false).build();
        when(tripMapper.lockUserRow("user")).thenReturn(1);
        when(tripMapper.selectByIdAndUserIdForUpdate(2, "user")).thenReturn(target);
        when(tripMapper.clearCurrentByUserId("user")).thenReturn(1);
        when(tripMapper.setCurrentByIdAndUserId(2, "user")).thenReturn(1);
        when(tripMapper.selectByIdAndUserId(2, "user")).thenReturn(
            ChecklistTrip.builder().id(2).userId("user").name("周末").current(true).build()
        );

        TripChecklistVO result = service.switchCurrentTrip("user", 2);

        assertTrue(result.getCurrent());
        verify(tripMapper).clearCurrentByUserId("user");
        verify(tripMapper).setCurrentByIdAndUserId(2, "user");
    }

    @Test
    void deletingCurrentTripChoosesFirstRemainingTrip() throws Exception {
        ChecklistTrip current = ChecklistTrip.builder()
            .id(1).userId("user").name("出差").current(true).build();
        ChecklistTrip remaining = ChecklistTrip.builder()
            .id(2).userId("user").name("周末").current(false).build();
        when(tripMapper.lockUserRow("user")).thenReturn(1);
        when(tripMapper.selectByIdAndUserIdForUpdate(1, "user")).thenReturn(current);
        when(tripMapper.softDeleteByIdAndUserId(1, "user")).thenReturn(1);
        when(tripMapper.selectByUserId("user")).thenReturn(List.of(remaining));

        service.deleteTrip("user", 1);

        verify(tripItemMapper).softDeleteByTripIdAndUserId(1, "user");
        verify(tripMapper).softDeleteByIdAndUserId(1, "user");
        verify(tripMapper).setCurrentByIdAndUserId(2, "user");
    }

    @Test
    void createTemplateStoresSnapshotAndReturnsRealItemId() throws Exception {
        ChecklistItem library = ChecklistItem.builder()
            .id(31).userId("user").name("身份证").category("证件").build();
        ChecklistTemplate template = ChecklistTemplate.builder()
            .id(5).userId("user").name("周末旅行").category("旅行").build();
        ChecklistTemplateItem snapshot = ChecklistTemplateItem.builder()
            .id(51).templateId(5).itemId(31).itemName("身份证").category("证件").quantity(2).indexOrder(0).build();
        when(templateMapper.insert(any(ChecklistTemplate.class))).thenAnswer(invocation -> {
            ChecklistTemplate inserted = invocation.getArgument(0);
            inserted.setId(5);
            return 1;
        });
        when(templateItemMapper.selectByTemplateIdForUpdate(5)).thenReturn(List.of());
        when(itemMapper.selectByIdAndUserId(31, "user")).thenReturn(library);
        when(templateItemMapper.insert(any(ChecklistTemplateItem.class))).thenAnswer(invocation -> {
            ChecklistTemplateItem inserted = invocation.getArgument(0);
            inserted.setId(51);
            return 1;
        });
        when(templateMapper.selectByIdAndUserId(5, "user")).thenReturn(template);
        when(templateItemMapper.selectByTemplateId(5)).thenReturn(List.of(snapshot));

        ChecklistTemplateVO result = service.createTemplate(
            "user",
            ChecklistTemplateVO.builder()
                .name("周末旅行")
                .category("旅行")
                .itemList(List.of(ChecklistTemplateItemVO.builder()
                    .id(0).itemId(31).itemName("身份证").category("证件").quantity(2).build()))
                .build()
        );

        assertEquals(5, result.getId());
        assertEquals(51, result.getItemList().get(0).getId());
        assertEquals(31, result.getItemList().get(0).getItemId());
    }

    @Test
    void copyTemplateDeepCopiesTemplateItems() throws Exception {
        ChecklistTemplate source = ChecklistTemplate.builder()
            .id(5).userId("user").name("源").description("描述").category("旅行").build();
        ChecklistTemplate copy = ChecklistTemplate.builder()
            .id(6).userId("user").name("副本").description("描述").category("旅行").build();
        ChecklistTemplateItem sourceItem = ChecklistTemplateItem.builder()
            .id(51).templateId(5).itemId(31).itemName("身份证").category("证件").quantity(2).indexOrder(0).build();
        when(templateMapper.selectByIdAndUserIdForUpdate(5, "user")).thenReturn(source);
        when(templateMapper.insert(any(ChecklistTemplate.class))).thenAnswer(invocation -> {
            ChecklistTemplate inserted = invocation.getArgument(0);
            inserted.setId(6);
            return 1;
        });
        when(templateItemMapper.selectByTemplateId(5)).thenReturn(List.of(sourceItem));
        when(templateMapper.selectByIdAndUserId(6, "user")).thenReturn(copy);

        ChecklistTemplateVO result = service.copyTemplate("user", 5, "副本");

        assertEquals(6, result.getId());
        verify(templateItemMapper).insert(any(ChecklistTemplateItem.class));
    }

    @Test
    void instantiateTemplateUsesServerSnapshotAndBecomesCurrentForFirstTrip() throws Exception {
        ChecklistTemplate source = ChecklistTemplate.builder()
            .id(5).userId("user").name("模板").category("旅行").build();
        ChecklistTemplateItem snapshot = ChecklistTemplateItem.builder()
            .id(51).templateId(5).itemName("身份证").category("证件").quantity(2).indexOrder(0).build();
        when(templateMapper.selectByIdAndUserIdForUpdate(5, "user")).thenReturn(source);
        when(templateItemMapper.selectByTemplateId(5)).thenReturn(List.of(snapshot));
        when(tripMapper.lockUserRow("user")).thenReturn(1);
        when(tripMapper.countActiveByUserId("user")).thenReturn(0);
        when(tripMapper.insert(any(ChecklistTrip.class))).thenAnswer(invocation -> {
            ChecklistTrip inserted = invocation.getArgument(0);
            inserted.setId(20);
            return 1;
        });
        when(tripItemMapper.selectByTripId(20)).thenReturn(List.of(
            ChecklistTripItem.builder()
                .id(71).tripId(20).itemName("身份证").quantity(2).packed(false).indexOrder(0).build()
        ));

        TemplateInstantiateVO request = new TemplateInstantiateVO();
        request.setSourceTemplateId(5);
        request.setName("上海出差");
        TripChecklistVO result = service.instantiateTemplate("user", request);

        assertEquals(20, result.getId());
        assertTrue(result.getCurrent());
        assertEquals(71, result.getItemList().get(0).getId());
        verify(templateItemMapper).selectByTemplateId(5);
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

    private TripChecklistItemVO item(int id, String name, int quantity) {
        return TripChecklistItemVO.builder()
            .id(id)
            .tripId(12)
            .itemName(name)
            .quantity(quantity)
            .isPacked(false)
            .build();
    }
}

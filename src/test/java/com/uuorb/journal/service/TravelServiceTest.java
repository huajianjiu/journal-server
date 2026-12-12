package com.uuorb.journal.service;

import com.uuorb.journal.constant.ResultStatus;
import com.uuorb.journal.controller.vo.TravelVO;
import com.uuorb.journal.exception.CustomException;
import com.uuorb.journal.mapper.TravelMapper;
import com.uuorb.journal.model.Travel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TravelServiceTest {

    @Mock
    private TravelMapper mapper;

    @InjectMocks
    private TravelService service;

    @Test
    void listUsesJwtScopedMapperAndFiltersDeletedRows() {
        Travel active = travel(1, "user", 0);
        Travel deleted = travel(2, "user", 1);
        deleted.setDeletedAt(LocalDateTime.now());
        when(mapper.selectByUserId("user")).thenReturn(List.of(active, deleted));

        List<TravelVO> result = service.list("user");

        assertEquals(1, result.size());
        assertEquals(1, result.get(0).getId());
        verify(mapper).selectByUserId("user");
    }

    @Test
    void createUsesJwtOwnerAppendsOrderAndBackfillsGeneratedId() throws Exception {
        TravelVO request = validRequest(999);
        request.setIndexOrder(88);
        when(mapper.selectMaxIndexOrder("jwt-user")).thenReturn(4);
        when(mapper.insert(any(Travel.class))).thenAnswer(invocation -> {
            Travel inserted = invocation.getArgument(0);
            inserted.setId(42);
            return 1;
        });

        TravelVO created = service.create("jwt-user", request);

        ArgumentCaptor<Travel> captor = ArgumentCaptor.forClass(Travel.class);
        verify(mapper).insert(captor.capture());
        Travel inserted = captor.getValue();
        assertEquals("jwt-user", inserted.getUserId());
        assertEquals(5, inserted.getIndexOrder());
        assertEquals(42, created.getId());
        assertEquals(5, created.getIndexOrder());
        assertEquals("G1234", created.getTransport().getNumber());
        assertEquals("2026-12-20", created.getDeparture().getDate());
        assertEquals("08:15", created.getDeparture().getTime());
    }

    @Test
    void updateOnlyWritesByJwtOwnerAndReturnsPersistedTravel() throws Exception {
        TravelVO request = validRequest(7);
        Travel persisted = travel(7, "jwt-user", 3);
        persisted.setTransportNumber("G5678");
        when(mapper.updateByIdAndUserId(any(Travel.class))).thenReturn(1);
        when(mapper.selectByIdAndUserId(7, "jwt-user")).thenReturn(persisted);

        TravelVO result = service.update("jwt-user", request);

        ArgumentCaptor<Travel> captor = ArgumentCaptor.forClass(Travel.class);
        verify(mapper).updateByIdAndUserId(captor.capture());
        assertEquals(7, captor.getValue().getId());
        assertEquals("jwt-user", captor.getValue().getUserId());
        assertEquals("G5678", result.getTransport().getNumber());
        assertEquals(3, result.getIndexOrder());
    }

    @Test
    void updateRejectsTravelOwnedByAnotherUser() {
        when(mapper.updateByIdAndUserId(any(Travel.class))).thenReturn(0);

        CustomException error = assertThrows(
                CustomException.class,
                () -> service.update("jwt-user", validRequest(7))
        );

        assertEquals(ResultStatus.NOT_OWN_RESOURCE, error.getCustomErrEnum());
        verify(mapper, never()).selectByIdAndUserId(anyInt(), anyString());
    }

    @Test
    void deleteUsesSoftDeleteForJwtOwnerAndRejectsNonOwnedId() throws Exception {
        when(mapper.softDeleteByIdAndUserId(7, "jwt-user")).thenReturn(1);
        when(mapper.softDeleteByIdAndUserId(8, "jwt-user")).thenReturn(0);

        service.delete("jwt-user", 7);
        CustomException error = assertThrows(
                CustomException.class,
                () -> service.delete("jwt-user", 8)
        );

        assertEquals(ResultStatus.NOT_OWN_RESOURCE, error.getCustomErrEnum());
        verify(mapper).softDeleteByIdAndUserId(7, "jwt-user");
        verify(mapper).softDeleteByIdAndUserId(8, "jwt-user");
    }

    @Test
    void reorderGeneratesIndexesFromArrayOrder() throws Exception {
        when(mapper.selectActiveIdsForUpdate("jwt-user")).thenReturn(List.of(2, 1));

        service.reorder("jwt-user", List.of(validRequest(1), validRequest(2)));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Travel>> captor = ArgumentCaptor.forClass(List.class);
        verify(mapper).updateOrder(eq("jwt-user"), captor.capture());
        assertEquals(List.of(1, 2),
                captor.getValue().stream().map(Travel::getId).toList());
        assertEquals(List.of(0, 1),
                captor.getValue().stream().map(Travel::getIndexOrder).toList());
    }

    @Test
    void reorderRejectsDuplicateMissingAndExtraIdsWithoutWriting() {
        when(mapper.selectActiveIdsForUpdate("jwt-user")).thenReturn(List.of(1, 2));

        assertParamError(() -> service.reorder(
                "jwt-user",
                List.of(validRequest(1), validRequest(1))
        ));
        assertParamError(() -> service.reorder(
                "jwt-user",
                List.of(validRequest(1))
        ));
        assertParamError(() -> service.reorder(
                "jwt-user",
                List.of(validRequest(1), validRequest(2), validRequest(3))
        ));

        verify(mapper, never()).updateOrder(anyString(), anyList());
    }

    @Test
    void reorderEmptyListIsIdempotentWhenUserHasNoActiveTravel() throws Exception {
        when(mapper.selectActiveIdsForUpdate("jwt-user")).thenReturn(List.of());

        service.reorder("jwt-user", List.of());

        verify(mapper).selectActiveIdsForUpdate("jwt-user");
        verify(mapper, never()).updateOrder(anyString(), anyList());
    }

    private void assertParamError(TestAction action) {
        CustomException error = assertThrows(CustomException.class, action::run);
        assertEquals(ResultStatus.PARAM_VALID, error.getCustomErrEnum());
    }

    private TravelVO validRequest(Integer id) {
        return TravelVO.builder()
                .id(id)
                .type("Train")
                .status("Pending")
                .transport(TravelVO.TransportVO.builder()
                        .number("G1234")
                        .duration("2小时18分")
                        .build())
                .departure(TravelVO.DepartureVO.builder()
                        .city("上海")
                        .stationAirport("虹桥站")
                        .date("2026-12-20")
                        .time("08:15")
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

    private Travel travel(int id, String userId, int indexOrder) {
        return Travel.builder()
                .id(id)
                .userId(userId)
                .type("Train")
                .status("Pending")
                .transportNumber("G1234")
                .transportDuration("2小时18分")
                .depCity("上海")
                .depStation("虹桥站")
                .depDate(LocalDate.of(2026, 12, 20))
                .depTime(LocalTime.of(8, 15))
                .arrCity("北京")
                .arrStation("北京南站")
                .arrTime(LocalTime.of(10, 33))
                .dayDiff(0)
                .indexOrder(indexOrder)
                .build();
    }

    @FunctionalInterface
    private interface TestAction {
        void run() throws Exception;
    }
}

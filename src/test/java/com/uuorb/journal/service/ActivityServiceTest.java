package com.uuorb.journal.service;

import com.uuorb.journal.mapper.ActivityMapper;
import com.uuorb.journal.mapper.UserMapper;
import com.uuorb.journal.constant.ResultStatus;
import com.uuorb.journal.exception.CustomException;
import com.uuorb.journal.model.Activity;
import com.uuorb.journal.model.ActivityUserRel;
import com.uuorb.journal.model.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ActivityServiceTest {

    @Mock
    private ActivityMapper mapper;

    @Mock
    private UserMapper userMapper;

    @Mock
    private UserService userService;

    @InjectMocks
    private ActivityService service;

    @Test
    void queryAllActivityListMergesOwnedAndJoinedWithoutDuplicates() {
        Activity owned = Activity.builder().activityId("owned").build();
        Activity joined = Activity.builder().activityId("joined").build();
        Activity duplicate = Activity.builder().activityId("owned").build();
        Activity query = Activity.builder().userId("user").build();

        when(mapper.querySelfActivityList(query)).thenReturn(List.of(owned));
        when(mapper.queryJoinedActivityList(query)).thenReturn(List.of(duplicate, joined));

        List<Activity> result = service.queryAllActivityList(query);

        assertEquals(List.of("owned", "joined"),
                result.stream().map(Activity::getActivityId).toList());
    }

    @Test
    void insertPersistsBeforeActivatingAndReturnsCompleteActivity()
        throws CustomException {
        Activity request = Activity.builder()
            .userId("user")
            .activityName("生活")
            .budget(new BigDecimal("1000"))
            .activated(true)
            .build();
        Activity persisted = Activity.builder()
            .userId("user")
            .activityId("created")
            .activityName("生活")
            .budget(new BigDecimal("1000"))
            .remainingBudget(new BigDecimal("1000"))
            .activated(true)
            .creatorName("小张")
            .createTime(new Date())
            .userList(List.of())
            .build();
        when(mapper.queryActivityByActivityId(any())).thenReturn(persisted);

        Activity result = service.insert(request);

        ArgumentCaptor<ActivityUserRel> relationCaptor =
            ArgumentCaptor.forClass(ActivityUserRel.class);
        InOrder order = inOrder(mapper, userMapper);
        order.verify(mapper).joinActivity(relationCaptor.capture());
        order.verify(mapper).insert(request);
        order.verify(mapper).updateAllInActive(request.getActivityId(), "user");
        order.verify(userMapper).updateUser(any(User.class));
        order.verify(mapper).queryActivityByActivityId(request.getActivityId());

        assertSame(persisted, result);
        assertEquals("user", relationCaptor.getValue().getUserId());
        assertEquals(request.getActivityId(), relationCaptor.getValue().getActivityId());
        assertEquals(new BigDecimal("1000"), request.getRemainingBudget());
        assertTrue(request.getActivated());
    }

    @Test
    void insertRejectsDuplicateOwnedActivityName() {
        Activity request = Activity.builder()
            .userId("user")
            .activityName("生活")
            .budget(new BigDecimal("1000"))
            .activated(true)
            .build();
        when(mapper.countOwnedByName("user", "生活", null)).thenReturn(1);

        CustomException error = assertThrows(
            CustomException.class,
            () -> service.insert(request)
        );

        assertEquals(ResultStatus.ACTIVITY_NAME_DUPLICATE, error.getCustomErrEnum());
        verify(mapper, never()).insert(any());
    }

    @Test
    void updateExcludesCurrentActivityFromDuplicateCheck()
        throws CustomException {
        Activity request = Activity.builder()
            .userId("user")
            .activityId("current")
            .activityName(" 生活 ")
            .build();
        when(mapper.queryActivityByActivityId("current"))
            .thenReturn(Activity.builder().activityName("生活").build());

        service.update(request);

        verify(userMapper, never()).lockUserRow("user");
        verify(mapper, never()).countOwnedByName("user", "生活", "current");
        assertEquals("生活", request.getActivityName());
    }

    @Test
    void updateRejectsAnotherOwnedActivityWithSameName() {
        Activity request = Activity.builder()
            .userId("user")
            .activityId("current")
            .activityName("旅行")
            .build();
        when(mapper.queryActivityByActivityId("current"))
            .thenReturn(Activity.builder().activityName("生活").build());
        when(mapper.countOwnedByName("user", "旅行", "current")).thenReturn(1);

        CustomException error = assertThrows(
            CustomException.class,
            () -> service.update(request)
        );

        assertEquals(ResultStatus.ACTIVITY_NAME_DUPLICATE, error.getCustomErrEnum());
        verify(mapper, never()).updateActivity(any());
    }

    @Test
    void ownerCanSwitchCurrentActivity() throws CustomException {
        when(mapper.isOwner(any(Activity.class))).thenReturn(true);
        when(mapper.isJoinedOwner(any(Activity.class))).thenReturn(false);

        service.switchCurrentActivity("user", "owned");

        verify(mapper).updateAllInActive("owned", "user");
        verify(mapper).activateOwned("owned", "user");
        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userMapper).updateUser(userCaptor.capture());
        assertEquals("user", userCaptor.getValue().getUserId());
        assertEquals("owned", userCaptor.getValue().getCurrentActivityId());
    }

    @Test
    void joinedMemberCanSwitchWithoutChangingOwnedActivityFlags() throws CustomException {
        when(mapper.isOwner(any(Activity.class))).thenReturn(false);
        when(mapper.isJoinedOwner(any(Activity.class))).thenReturn(true);

        service.switchCurrentActivity("member", "joined");

        verify(mapper).updateAllInActive("joined", "member");
        verify(mapper, never()).activateOwned(any(), any());
        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userMapper).updateUser(userCaptor.capture());
        assertEquals("joined", userCaptor.getValue().getCurrentActivityId());
    }

    @Test
    void unrelatedUserCannotSwitchCurrentActivity() {
        when(mapper.isOwner(any(Activity.class))).thenReturn(false);
        when(mapper.isJoinedOwner(any(Activity.class))).thenReturn(false);

        CustomException error = assertThrows(
            CustomException.class,
            () -> service.switchCurrentActivity("outsider", "private")
        );

        assertEquals(ResultStatus.NOT_OWN_RESOURCE, error.getCustomErrEnum());
        verify(mapper, never()).updateAllInActive(any(), any());
        verify(userMapper, never()).updateUser(any());
    }

    @Test
    void deletingCurrentActivityFallsBackToDefaultOwnedActivity() {
        Activity fallback = Activity.builder()
            .activityId("fallback")
            .userId("user")
            .activityName("生活")
            .activated(true)
            .build();
        when(mapper.lockCurrentUserIds("deleted")).thenReturn(List.of("user"));
        when(mapper.querySelfActivityList(any())).thenReturn(List.of(fallback));
        when(mapper.queryJoinedActivityList(any())).thenReturn(List.of());

        service.deleteActivity("owner", "deleted");

        verify(mapper).deleteAllRef("deleted");
        verify(mapper).deleteActivity("deleted");
        verify(mapper).updateAllInActive("fallback", "user");
        verify(mapper).activateOwned("fallback", "user");
        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userMapper).updateUser(userCaptor.capture());
        assertEquals("fallback", userCaptor.getValue().getCurrentActivityId());
    }

    @Test
    void deletingCurrentActivityFallsBackToFirstAvailableActivity() {
        Activity joined = Activity.builder()
            .activityId("joined")
            .userId("owner")
            .activityName("共享账本")
            .activated(true)
            .build();
        when(mapper.lockCurrentUserIds("deleted")).thenReturn(List.of("member"));
        when(mapper.querySelfActivityList(any())).thenReturn(List.of());
        when(mapper.queryJoinedActivityList(any())).thenReturn(List.of(joined));

        service.deleteActivity("owner", "deleted");

        verify(mapper).updateAllInActive("joined", "member");
        verify(mapper, never()).activateOwned("joined", "member");
        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userMapper).updateUser(userCaptor.capture());
        assertEquals("joined", userCaptor.getValue().getCurrentActivityId());
    }

    @Test
    void deletingOnlyActivityClearsCurrentActivity() {
        when(mapper.lockCurrentUserIds("deleted")).thenReturn(List.of("user"));
        when(mapper.querySelfActivityList(any())).thenReturn(List.of());
        when(mapper.queryJoinedActivityList(any())).thenReturn(List.of());

        service.deleteActivity("owner", "deleted");

        verify(userMapper).setCurrentActivityNull("user");
        verify(userMapper, never()).updateUser(any());
    }
}

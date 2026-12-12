package com.uuorb.journal.service;

import com.uuorb.journal.mapper.ActivityMapper;
import com.uuorb.journal.model.Activity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ActivityServiceTest {

    @Mock
    private ActivityMapper mapper;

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
}

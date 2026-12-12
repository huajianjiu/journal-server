package com.uuorb.journal.controller;

import com.uuorb.journal.controller.vo.Result;
import com.uuorb.journal.model.Activity;
import com.uuorb.journal.service.ActivityService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ActivityCreationControllerTest {

    @Mock
    private ActivityService service;

    @InjectMocks
    private ActivityController controller;

    @Test
    void creationRejectsMissingOrNonPositiveBudget() throws Exception {
        Activity missing = Activity.builder()
            .activityName("生活")
            .budget(null)
            .build();
        Activity zero = Activity.builder()
            .activityName("生活")
            .budget(BigDecimal.ZERO)
            .build();

        assertEquals(401, controller.insert(missing, "user").getCode());
        assertEquals(401, controller.insert(zero, "user").getCode());
        verify(service, never()).insert(any());
    }

    @Test
    void creationDefaultsToActivatedAndUsesJwtUser() throws Exception {
        Activity request = Activity.builder()
            .activityName(" 生活 ")
            .budget(new BigDecimal("1000"))
            .build();
        when(service.insert(any(Activity.class))).thenAnswer(invocation -> {
            Activity activity = invocation.getArgument(0);
            activity.setActivityId("activity");
            return activity;
        });

        Result result = controller.insert(request, "jwt-user");

        ArgumentCaptor<Activity> captor = ArgumentCaptor.forClass(Activity.class);
        verify(service).insert(captor.capture());
        assertEquals(0, result.getCode());
        assertEquals("生活", captor.getValue().getActivityName());
        assertEquals("jwt-user", captor.getValue().getUserId());
        assertTrue(captor.getValue().getActivated());
    }
}

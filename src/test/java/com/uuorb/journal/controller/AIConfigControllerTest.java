package com.uuorb.journal.controller;

import com.uuorb.journal.controller.vo.Result;
import com.uuorb.journal.controller.vo.UserAIConfig;
import com.uuorb.journal.mapper.SystemMapper;
import com.uuorb.journal.model.User;
import com.uuorb.journal.service.UserService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AIConfigControllerTest {

    @Mock
    private UserService userService;

    @Mock
    private SystemMapper systemMapper;

    @InjectMocks
    private AIConfigController controller;

    @Test
    void getCurrentMergesUserFieldsAndStoredOptions() {
        User user = User.builder()
                .salutation("哥哥")
                .openingStatement("今天也要加油")
                .relationship("朋友")
                .personality("活泼")
                .build();
        when(userService.getUserByUserId("user")).thenReturn(user);
        when(systemMapper.getUserConfigValue("user", "ai.character_code")).thenReturn("Haru");
        when(systemMapper.getUserConfigValue("user", "ai.custom_name")).thenReturn("小春");
        when(systemMapper.getUserConfigValue("user", "ai.theme_color_hex")).thenReturn("ffffff");
        when(systemMapper.getUserConfigValue("user", "ai.special_config")).thenReturn("餐饮归为生活");

        Result<UserAIConfig> result = controller.getCurrent("user");

        assertEquals(0, result.getCode());
        assertEquals("Haru", result.getData().getCharacterCode());
        assertEquals("哥哥", result.getData().getUserAppellation());
        assertEquals("餐饮归为生活", result.getData().getSpecialConfig());
    }

    @Test
    void updatePersistsExistingAndExtraFields() {
        UserAIConfig config = new UserAIConfig();
        config.setCharacterCode("Haru");
        config.setUserAppellation("哥哥");
        config.setOpeningStatement("你好");
        config.setRelationship("朋友");
        config.setPersonality("活泼");
        config.setSpecialConfig("规则");

        controller.update("user", config);

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userService).updateUser(userCaptor.capture());
        assertEquals("哥哥", userCaptor.getValue().getSalutation());
        assertEquals("你好", userCaptor.getValue().getOpeningStatement());
        verify(systemMapper).upsertUserConfig("user", "ai.character_code", "Haru");
        verify(systemMapper).upsertUserConfig("user", "ai.special_config", "规则");
    }
}

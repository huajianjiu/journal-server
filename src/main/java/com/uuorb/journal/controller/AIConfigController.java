package com.uuorb.journal.controller;

import com.uuorb.journal.annotation.Authorization;
import com.uuorb.journal.annotation.UserId;
import com.uuorb.journal.constant.ResultStatus;
import com.uuorb.journal.controller.vo.Result;
import com.uuorb.journal.controller.vo.UserAIConfig;
import com.uuorb.journal.mapper.SystemMapper;
import com.uuorb.journal.model.User;
import com.uuorb.journal.service.UserService;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/ai-config")
public class AIConfigController {

    private static final String INT_KEY = "ai.character_code";
    private static final String CUSTOM_NAME_KEY = "ai.custom_name";
    private static final String THEME_COLOR_KEY = "ai.theme_color_hex";
    private static final String SPECIAL_CONFIG_KEY = "ai.special_config";

    @Resource
    private UserService userService;

    @Resource
    private SystemMapper systemMapper;

    @Authorization
    @GetMapping("/current")
    Result<UserAIConfig> getCurrent(@UserId String userId) {
        User user = userService.getUserByUserId(userId);
        if (user == null) {
            return Result.error(ResultStatus.RESOURCE_NOT_FOUND);
        }

        UserAIConfig config = new UserAIConfig();
        config.setCharacterCode(valueOr(systemMapper.getUserConfigValue(userId, INT_KEY), "Hiyori"));
        config.setUserAppellation(valueOr(user.getSalutation(), "主人"));
        config.setOpeningStatement(valueOr(user.getOpeningStatement(), "你好呀"));
        config.setRelationship(valueOr(user.getRelationship(), "助理"));
        config.setPersonality(valueOr(user.getPersonality(), "温柔"));
        config.setCustomName(valueOr(systemMapper.getUserConfigValue(userId, CUSTOM_NAME_KEY), ""));
        config.setThemeColorHex(valueOr(systemMapper.getUserConfigValue(userId, THEME_COLOR_KEY), ""));
        config.setSpecialConfig(valueOr(systemMapper.getUserConfigValue(userId, SPECIAL_CONFIG_KEY), ""));
        return Result.ok(config);
    }

    @Authorization
    @PostMapping("/update")
    Result<Void> update(
            @UserId String userId,
            @RequestBody UserAIConfig config
    ) {
        User user = User.builder()
                .userId(userId)
                .salutation(config.getUserAppellation())
                .openingStatement(config.getOpeningStatement())
                .relationship(config.getRelationship())
                .personality(config.getPersonality())
                .build();
        userService.updateUser(user);
        saveExtraConfig(userId, config);
        return Result.ok();
    }

    @Authorization
    @PostMapping("/update/special-config")
    Result<Void> updateSpecialConfig(
            @UserId String userId,
            @RequestBody UserAIConfig config
    ) {
        if (config.getSpecialConfig() != null) {
            systemMapper.upsertUserConfig(userId, SPECIAL_CONFIG_KEY, config.getSpecialConfig());
        }
        return Result.ok();
    }

    private void saveExtraConfig(String userId, UserAIConfig config) {
        saveIfPresent(userId, INT_KEY, config.getCharacterCode());
        saveIfPresent(userId, CUSTOM_NAME_KEY, config.getCustomName());
        saveIfPresent(userId, THEME_COLOR_KEY, config.getThemeColorHex());
        saveIfPresent(userId, SPECIAL_CONFIG_KEY, config.getSpecialConfig());
    }

    private void saveIfPresent(String userId, String key, String value) {
        if (value != null) {
            systemMapper.upsertUserConfig(userId, key, value);
        }
    }

    private String valueOr(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}

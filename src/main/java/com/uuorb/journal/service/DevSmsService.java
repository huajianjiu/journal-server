package com.uuorb.journal.service;

import com.uuorb.journal.constant.CacheConstant;
import com.uuorb.journal.util.RedisUtil;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/**
 * 本地调试用的短信通道：不发真实短信，验证码是固定的（默认 1234），校验走 Redis。
 * <p>
 * 固定验证码是为了本地调试不用去翻日志、也不用真花钱发短信。
 * <p>
 * ⚠️ 生产环境绝不能把 {@code journal.sms.provider} 配成 dev —— 等于谁都能用 1234 登录。
 */
@Slf4j
@Service
@ConditionalOnProperty(name = "journal.sms.provider", havingValue = "dev")
public class DevSmsService implements SmsService {

    @Resource
    RedisUtil redisUtil;

    /** 本地固定验证码，可通过 journal.sms.dev-code 覆盖 */
    @Value("${journal.sms.dev-code:1234}")
    private String devCode;

    @Override
    public void sendLoginCode(String phone) {
        redisUtil.set(CacheConstant.LOGIN_CODE + phone, devCode, 5 * 60);
        log.warn("[DEV SMS] 未发送短信，手机号 {} 的固定验证码是 {}（仅本地调试可用）", phone, devCode);
    }

    @Override
    public boolean verifyLoginCode(String phone, String code) {
        Object cached = redisUtil.get(CacheConstant.LOGIN_CODE + phone);
        if (cached == null || !cached.toString().equalsIgnoreCase(code)) {
            return false;
        }
        redisUtil.del(CacheConstant.LOGIN_CODE + phone);
        return true;
    }
}

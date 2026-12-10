package com.uuorb.journal.service;

import cn.hutool.core.util.RandomUtil;
import com.uuorb.journal.constant.CacheConstant;
import com.uuorb.journal.util.RedisUtil;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/**
 * 本地调试用的短信通道：不发真实短信，验证码直接打在日志里，校验走 Redis。
 * <p>
 * ⚠️ 生产环境绝不能把 {@code journal.sms.provider} 配成 dev —— 等于拿到手机号就能登录。
 */
@Slf4j
@Service
@ConditionalOnProperty(name = "journal.sms.provider", havingValue = "dev")
public class DevSmsService implements SmsService {

    @Resource
    RedisUtil redisUtil;

    @Override
    public void sendLoginCode(String phone) {
        String code = RandomUtil.randomNumbers(4);
        redisUtil.set(CacheConstant.LOGIN_CODE + phone, code, 5 * 60);
        log.warn("[DEV SMS] 未发送短信，手机号 {} 的验证码是 {}（仅本地调试可用）", phone, code);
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

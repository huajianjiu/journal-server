package com.uuorb.journal.controller;

import cn.hutool.core.collection.CollectionUtil;
import cn.hutool.core.lang.Validator;
import com.uuorb.journal.annotation.Log;
import com.uuorb.journal.constant.CacheConstant;
import com.uuorb.journal.constant.ResultStatus;
import com.uuorb.journal.controller.vo.Result;
import com.uuorb.journal.model.User;
import com.uuorb.journal.service.SmsService;
import com.uuorb.journal.service.UserService;
import com.uuorb.journal.util.IPUtil;
import com.uuorb.journal.util.RedisUtil;
import com.uuorb.journal.util.TokenUtil;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 手机号 + 验证码登录。
 * <p>
 * 短信通道由 {@code journal.sms.provider} 决定（dev / aliyun / none）：
 * 没配通道时接口仍然存在，但会明确返回「短信登录未配置」，而不是 404 让人猜。
 * <p>
 * 背景：生产环境暂时只有这一种登录方式 —— 微信登录要求个人主体名下有一个
 * 已备案且累计用户 ≥ 100 的小程序，个人开发者实际上拿不到；Apple 登录需要
 * 付费开发者账号。短信走阿里云号码认证服务（短信认证），个人实名即可。
 */
@Slf4j
@RestController
@RequestMapping("/user")
public class SmsLoginController {

    /** 未配置短信通道时为 null（journal.sms.provider=none） */
    @Autowired(required = false)
    SmsService smsService;

    @Resource
    RedisUtil redisUtil;

    @Resource
    private UserService userService;

    @PostMapping("/login/smsCode")
    Result sendSmsCode(@RequestParam("telephone") String telephone, HttpServletRequest request) {
        if (smsService == null) {
            log.warn("短信通道未配置，拒绝发送验证码: telephone={}", telephone);
            return Result.error(ResultStatus.SMS_NOT_CONFIGURED);
        }
        if (!Validator.isMobile(telephone)) {
            return Result.error(ResultStatus.TELEPHONE_ERROR);
        }

        // 按 IP 频控（阿里云侧还有 60 秒 Interval 兜底）
        String ipAddr = IPUtil.getIpAddr(request);
        String key = CacheConstant.SEND_SMS_IP + ipAddr;
        Long count = redisUtil.incr(key, 1);
        if (count.equals(1L)) {
            redisUtil.expire(key, 60);
        }
        if (count > 1) {
            return Result.error(ResultStatus.VERIFY_CODE_LIMITED);
        }

        try {
            smsService.sendLoginCode(telephone);
            return Result.ok();
        } catch (Exception e) {
            log.error("发送登录验证码失败: telephone={}, ip={}", telephone, ipAddr, e);
            return Result.error(ResultStatus.SMS_SEND_FAILED);
        }
    }

    @Log
    @PostMapping("/login")
    Result login(@RequestParam("telephone") String telephone, @RequestParam(name = "code") String code) {
        if (smsService == null) {
            return Result.error(ResultStatus.SMS_NOT_CONFIGURED);
        }
        if (!Validator.isMobile(telephone)) {
            return Result.error(ResultStatus.TELEPHONE_ERROR);
        }
        if (!smsService.verifyLoginCode(telephone, code)) {
            return Result.error(ResultStatus.VERIFY_CODE_ERROR);
        }

        List<User> userList = userService.selectUserByPhone(telephone);
        String userId;
        if (CollectionUtil.isNotEmpty(userList)) {
            userId = userList.get(0).getUserId();
        } else {
            userId = userService.registerByPhone(telephone).getUserId();
            log.info("手机号首次登录，已自动注册: telephone={}, userId={}", telephone, userId);
        }
        return Result.ok(TokenUtil.generateToken(userId));
    }
}

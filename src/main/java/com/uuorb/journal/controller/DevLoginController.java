package com.uuorb.journal.controller;

import cn.hutool.core.collection.CollectionUtil;
import cn.hutool.core.lang.Validator;
import cn.hutool.core.util.RandomUtil;
import com.uuorb.journal.annotation.Log;
import com.uuorb.journal.constant.CacheConstant;
import com.uuorb.journal.constant.ResultStatus;
import com.uuorb.journal.controller.vo.Result;
import com.uuorb.journal.model.User;
import com.uuorb.journal.service.UserService;
import com.uuorb.journal.util.IPUtil;
import com.uuorb.journal.util.RedisUtil;
import com.uuorb.journal.util.TokenUtil;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 本地调试用的手机号登录。
 *
 * <p>正式短信登录依赖短信服务商的企业资质（签名需实名报备），个人主体开通不了，
 * 所以在拿到企业资质之前，用这个只在本地开启的版本替代：
 * <ul>
 *   <li>验证码照样写进 Redis（key 与线上完全一致），只是<b>不发短信</b>，直接打到日志里；</li>
 *   <li>接口路径与线上完全一致，前端无需改动；</li>
 *   <li>只在 {@code journal.dev-login.enabled=true} 时注册，未开启时这两个路由根本不存在（404）。</li>
 * </ul>
 *
 * <p>⚠️ 生产环境必须保持关闭：它绕过了短信验证，等于拿到手机号就能登录。
 */
@Slf4j
@RestController
@RequestMapping("/user")
@ConditionalOnProperty(name = "journal.dev-login.enabled", havingValue = "true")
public class DevLoginController {

    @Resource
    RedisUtil redisUtil;

    @Resource
    private UserService userService;

    /**
     * 生成验证码：不调用短信通道，直接把验证码写进日志。
     */
    @PostMapping("/login/smsCode")
    Result sendSmsCode(@RequestParam("telephone") String telephone, HttpServletRequest request) {
        if (!Validator.isMobile(telephone)) {
            return Result.error(ResultStatus.TELEPHONE_ERROR);
        }

        // 保留与线上一致的按 IP 限流，避免本地误刷
        String ipAddr = IPUtil.getIpAddr(request);
        String key = CacheConstant.SEND_SMS_IP + ipAddr;
        Long count = redisUtil.incr(key, 1);
        if (count.equals(1L)) {
            redisUtil.expire(key, 60);
        }
        if (count > 1) {
            return Result.error(ResultStatus.VERIFY_CODE_LIMITED);
        }

        String code = RandomUtil.randomNumbers(4);
        redisUtil.set(CacheConstant.LOGIN_CODE + telephone, code, 5 * 60);

        log.warn("[DEV LOGIN] 未发送短信，手机号 {} 的验证码是 {}（仅本地调试可用）", telephone, code);
        return Result.ok();
    }

    /**
     * 手机号 + 验证码登录，不存在则自动注册。
     */
    @Log
    @PostMapping("/login")
    Result login(@RequestParam("telephone") String telephone, @RequestParam(name = "code") String code) {
        if (!Validator.isMobile(telephone)) {
            return Result.error(ResultStatus.TELEPHONE_ERROR);
        }

        Object cached = redisUtil.get(CacheConstant.LOGIN_CODE + telephone);
        if (cached == null || !cached.toString().equalsIgnoreCase(code)) {
            return Result.error(ResultStatus.VERIFY_CODE_ERROR);
        }
        redisUtil.del(CacheConstant.LOGIN_CODE + telephone);

        List<User> userList = userService.selectUserByPhone(telephone);
        String userId;
        if (CollectionUtil.isNotEmpty(userList)) {
            userId = userList.get(0).getUserId();
        } else {
            userId = userService.registerByPhone(telephone).getUserId();
        }

        log.info("[DEV LOGIN] 手机号 {} 登录成功，userId={}", telephone, userId);
        return Result.ok(TokenUtil.generateToken(userId));
    }
}

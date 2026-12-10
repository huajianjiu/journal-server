package com.uuorb.journal.controller;

import com.uuorb.journal.annotation.Authorization;
import com.uuorb.journal.annotation.Log;
import com.uuorb.journal.annotation.UserId;
import com.uuorb.journal.controller.vo.Result;
import com.uuorb.journal.model.User;
import com.uuorb.journal.service.UserService;
import com.uuorb.journal.util.RedisUtil;
import com.uuorb.journal.util.TokenUtil;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Slf4j
@RestController
@RequestMapping("/user")
public class UserController {

    @Resource
    RedisUtil redisUtil;

    @Resource
    private UserService userService;

    // 短信登录已注释（暂未接入自有短信账号，待恢复），暂停短信工具注入
    // @Autowired
    // SMSUtil smsUtil;

    @Log
    @Authorization
    @GetMapping("/profile/me")
    Result<User> getSelfProfile(@UserId String userId) {
        return Result.ok(userService.getUserByUserId(userId));
    }

    // 手机号 + 验证码登录（含发码）现在由 DevLoginController 提供：
    // 本地调试用 journal.dev-login.enabled=true 开启，不发真实短信、验证码直接打日志；
    // 生产环境该开关保持关闭，对应路由不注册（404）。
    // 将来接入真实短信账号：在 DevLoginController 里恢复 smsUtil.sendLoginMsg(...)，
    // 并让开关在生产常开即可。原始实现见 git 提交 94123cf。

    @PostMapping("/login/wechat")
    Result loginWechat(@RequestParam("code") String code, @RequestParam("platform") String platform) {
        String token = userService.loginWithWechat(code, platform);
        return Result.ok(token);
    }

    // Apple 登录已下线：kid / iss / client_id 均为原作者开发者账号，需付费 $99/年 才能换。
    // 原始实现保留在 UserService.loginWithApple() 与 git 提交 94123cf。

    private Result forMe(String telephone) {
        List<User> userList = userService.selectUserByPhone(telephone);
        String userId = userList.get(0).getUserId();
        String token = TokenUtil.generateToken(userId);
        return Result.ok(token);
    }

    @Log
    @Authorization
    @PatchMapping
    Result updateUser(@UserId String userId, @RequestBody User user) {
        user.setUserId(userId);
        userService.updateUser(user);
        return Result.ok();
    }
}

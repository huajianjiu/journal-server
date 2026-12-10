package com.uuorb.journal.controller;

import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import com.uuorb.journal.annotation.Authorization;
import com.uuorb.journal.annotation.Log;
import com.uuorb.journal.annotation.UserId;
import com.uuorb.journal.constant.ResultStatus;
import com.uuorb.journal.controller.vo.QiniuUploadTicket;
import com.uuorb.journal.controller.vo.Result;
import com.uuorb.journal.service.QiniuStorageService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

/**
 * 七牛云上传票据。
 * <p>
 * 对象键由服务端生成（{@code journal/<prefix>/<userId>/<uuid>.png}），
 * 客户端只能决定分类目录，不能任意指定 key，避免写到别人的目录里。
 * <p>
 * 上传方式：拿到 uploadUrl 后直接 {@code PUT} 文件体，不需要额外请求头。
 */
@Slf4j
@RestController
@RequestMapping("/qiniu")
public class QiniuController {

    @Resource
    QiniuStorageService qiniuStorageService;

    @Log
    @Authorization
    @GetMapping("/upload-token")
    Result<QiniuUploadTicket> uploadToken(@RequestParam(defaultValue = "common") String prefix,
                                          @UserId String userId) {
        if (!isSafePrefix(prefix)) {
            return Result.error(ResultStatus.PARAM_VALID);
        }

        String key = "journal/" + prefix + "/" + userId + "/" + IdUtil.fastSimpleUUID() + ".png";
        try {
            String uploadUrl = qiniuStorageService.presignPut(key);
            long expireAt = System.currentTimeMillis() / 1000 + qiniuStorageService.expireSeconds();
            return Result.ok(new QiniuUploadTicket(
                uploadUrl, "PUT", key, qiniuStorageService.publicUrl(key), expireAt));
        } catch (Exception e) {
            log.error("签发七牛上传票据失败: userId={}, key={}", userId, key, e);
            return Result.error(ResultStatus.GENERAL_ERROR);
        }
    }

    /** 只允许字母数字下划线短横，且不超过 32 字符，避免目录穿越 */
    private static boolean isSafePrefix(String prefix) {
        return StrUtil.isNotBlank(prefix)
            && prefix.length() <= 32
            && prefix.matches("[A-Za-z0-9_-]+");
    }
}

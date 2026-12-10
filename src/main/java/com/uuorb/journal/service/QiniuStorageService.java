package com.uuorb.journal.service;

import cn.hutool.core.util.StrUtil;
import com.qiniu.util.Auth;
import com.qiniu.util.StringMap;
import com.uuorb.journal.config.QiniuConfig;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * 七牛云 Kodo：签发上传凭证。
 * <p>
 * 客户端拿到凭证后直接 POST 到 {@link #uploadUrl()}，字段为 token / key / file。
 * 服务端不接触文件内容。
 */
@Slf4j
@Service
public class QiniuStorageService {

    @Resource
    QiniuConfig qiniuConfig;

    /** 按区域推导上传域名，也可用 qiniu.upload-url 显式覆盖 */
    private static final Map<String, String> REGION_UPLOAD_HOST = Map.of(
        "z0", "https://upload.qiniup.com",
        "z1", "https://upload-z1.qiniup.com",
        "z2", "https://upload-z2.qiniup.com",
        "na0", "https://upload-na0.qiniup.com",
        "as0", "https://upload-as0.qiniup.com"
    );

    public String uploadUrl() {
        if (StrUtil.isNotBlank(qiniuConfig.getUploadUrl())) {
            return StrUtil.removeSuffix(qiniuConfig.getUploadUrl(), "/");
        }
        return REGION_UPLOAD_HOST.getOrDefault(qiniuConfig.getRegion(), REGION_UPLOAD_HOST.get("z0"));
    }

    /**
     * 生成上传凭证。
     *
     * @param key 对象键，必须以配置的前缀开头，防止客户端写到别的目录
     */
    public String generateUploadToken(String key) {
        assertConfigured();
        assertKeyAllowed(key);

        // insertOnly=1：同名 key 不允许覆盖，避免误删已有头像
        StringMap policy = new StringMap().put("insertOnly", 1);
        Auth auth = Auth.create(qiniuConfig.getAccessKey(), qiniuConfig.getSecretKey());
        return auth.uploadToken(qiniuConfig.getBucket(), key, qiniuConfig.getTokenExpireSeconds(), policy);
    }

    /** 公开访问地址 */
    public String publicUrl(String key) {
        String domain = StrUtil.removeSuffix(StrUtil.nullToEmpty(qiniuConfig.getDomain()), "/");
        return domain + "/" + StrUtil.removePrefix(key, "/");
    }

    public long expireSeconds() {
        return qiniuConfig.getTokenExpireSeconds();
    }

    private void assertConfigured() {
        if (StrUtil.isBlank(qiniuConfig.getAccessKey()) || StrUtil.isBlank(qiniuConfig.getSecretKey())) {
            throw new IllegalStateException("未配置 qiniu.access-key / secret-key");
        }
        if (StrUtil.isBlank(qiniuConfig.getBucket())) {
            throw new IllegalStateException("未配置 qiniu.bucket");
        }
    }

    private void assertKeyAllowed(String key) {
        if (StrUtil.isBlank(key) || StrUtil.startWith(key, "/") || StrUtil.contains(key, "..")) {
            throw new IllegalArgumentException("非法的对象键: " + key);
        }
        String prefix = StrUtil.nullToEmpty(qiniuConfig.getKeyPrefix());
        if (StrUtil.isNotBlank(prefix) && !StrUtil.startWith(key, prefix)) {
            throw new IllegalArgumentException("对象键必须以 " + prefix + " 开头");
        }
    }
}

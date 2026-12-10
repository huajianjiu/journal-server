package com.uuorb.journal.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 七牛云对象存储配置。
 * <p>
 * 上传走「客户端直传」：服务端只签发上传凭证（uploadToken），
 * 文件本身由客户端直接 POST 到七牛的上传域名，不经过我们的服务器。
 */
@Setter
@Getter
@Component
@ConfigurationProperties(prefix = "qiniu")
public class QiniuConfig {

    private String accessKey;

    private String secretKey;

    /** 存储空间名 */
    private String bucket;

    /** 绑定的 CDN 加速域名（已备案），拼接公开访问 URL 用，不要带结尾斜杠 */
    private String domain;

    /**
     * 存储区域：z0 华东 / z1 华北 / z2 华南 / na0 北美 / as0 新加坡。
     * 用于推导上传域名。
     */
    private String region = "z0";

    /** 上传域名，留空则按 region 推导 */
    private String uploadUrl;

    /** 上传凭证有效期，秒 */
    private long tokenExpireSeconds = 3600L;

    /** 允许客户端上传的 key 前缀，防止越权写到别的目录 */
    private String keyPrefix = "journal/";
}

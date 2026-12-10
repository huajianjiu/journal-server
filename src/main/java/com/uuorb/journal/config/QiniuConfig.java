package com.uuorb.journal.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 七牛云对象存储配置（S3 兼容接口）。
 * <p>
 * 注意：这里用的是七牛的 <b>S3 兼容端点</b>（响应头 {@code x-svr: S3ApiV2}），
 * 不是标准 Kodo 的 {@code upload.qiniup.com}。所以上传不是"uploadToken + form 表单"，
 * 而是服务端用 SigV4 签一个预签名 PUT URL，客户端直接 PUT 文件过去。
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

    /** S3 兼容端点，形如 https://<bucket>.s3.<region>.qiniucs.com */
    private String endpoint;

    /** 签名区域，形如 cn-east-2（取自端点里的 region 段） */
    private String region;

    /** 绑定的 CDN 加速域名（已备案），拼公开访问 URL 用，不要带结尾斜杠 */
    private String domain;

    /** 预签名 URL 有效期，秒 */
    private long tokenExpireSeconds = 3600L;

    /** 允许上传的 key 前缀，防止越权写到别的目录 */
    private String keyPrefix = "journal/";
}

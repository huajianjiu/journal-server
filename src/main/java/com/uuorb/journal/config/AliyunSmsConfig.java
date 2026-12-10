package com.uuorb.journal.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 阿里云号码认证服务（短信认证）配置。
 * <p>
 * 走的是「短信认证」而不是传统短信服务：验证码由阿里云生成并保管，
 * 使用平台赠送的签名和模板，不需要企业资质、不需要签名报备。
 * 个人实名认证的阿里云账号即可开通。
 */
@Setter
@Getter
@Component
@ConfigurationProperties(prefix = "aliyun.sms")
public class AliyunSmsConfig {

    private String accessKeyId;

    private String accessKeySecret;

    /** 控制台「赠送签名配置」里的签名名称 */
    private String signName;

    /** 控制台「赠送模板配置」里的模板 Code，登录/注册一般是 100001 */
    private String templateCode;

    /**
     * 模板参数。用 {@code ##code##} 占位才会由阿里云生成验证码并支持校验；
     * 传具体验证码值的话阿里云无法校验，只能自己存 Redis 比对。
     * 占位符的名字要和模板内容里的变量一致。
     */
    private String templateParam = "{\"code\":\"##code##\"}";

    private String endpoint = "dypnsapi.aliyuncs.com";

    /** 验证码长度 4~8，默认 4 */
    private Long codeLength = 4L;

    /** 有效期，秒 */
    private Long validTime = 300L;

    /**
     * 是否让阿里云把生成的验证码回传。仅本地联调用，生产必须保持 false ——
     * 打开后明文验证码会出现在服务端日志里。
     */
    private Boolean returnVerifyCode = false;
}

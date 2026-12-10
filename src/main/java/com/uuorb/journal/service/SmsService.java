package com.uuorb.journal.service;

/**
 * 登录短信通道。
 * <p>
 * 实现由 {@code journal.sms.provider} 选择：
 * <ul>
 *   <li>{@code dev}：本地调试，不发真实短信，验证码打在日志里；</li>
 *   <li>{@code aliyun}：阿里云号码认证服务（短信认证），验证码由阿里云生成并校验；</li>
 *   <li>{@code none}（默认）：不注册实现，登录接口返回「短信登录未配置」。</li>
 * </ul>
 */
public interface SmsService {

    /**
     * 下发登录验证码。
     *
     * @throws RuntimeException 下发失败时抛出，调用方负责记录并转成业务错误
     */
    void sendLoginCode(String phone);

    /**
     * 校验验证码。校验通过后实现方应保证该验证码不可复用。
     */
    boolean verifyLoginCode(String phone, String code);
}

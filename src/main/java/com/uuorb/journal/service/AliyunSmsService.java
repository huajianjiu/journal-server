package com.uuorb.journal.service;

import cn.hutool.core.util.StrUtil;
import com.aliyun.dypnsapi20170525.Client;
import com.aliyun.dypnsapi20170525.models.CheckSmsVerifyCodeRequest;
import com.aliyun.dypnsapi20170525.models.CheckSmsVerifyCodeResponse;
import com.aliyun.dypnsapi20170525.models.SendSmsVerifyCodeRequest;
import com.aliyun.dypnsapi20170525.models.SendSmsVerifyCodeResponse;
import com.aliyun.tea.TeaException;
import com.aliyun.teaopenapi.models.Config;
import com.uuorb.journal.config.AliyunSmsConfig;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/**
 * 阿里云号码认证服务 · 短信认证。
 * <p>
 * 与普通短信服务的区别：验证码由阿里云生成并保管，用平台赠送的签名+模板下发，
 * 校验用 {@code CheckSmsVerifyCode}，不需要企业资质、不需要签名实名报备。
 * <p>
 * 文档：
 * <ul>
 *   <li>发送 {@code SendSmsVerifyCode}</li>
 *   <li>校验 {@code CheckSmsVerifyCode}（结果只看 Model.VerifyResult 是否为 PASS）</li>
 * </ul>
 */
@Slf4j
@Service
@ConditionalOnProperty(name = "journal.sms.provider", havingValue = "aliyun")
public class AliyunSmsService implements SmsService {

    @Resource
    AliyunSmsConfig aliyunSmsConfig;

    private volatile Client client;

    private Client client() throws Exception {
        if (client == null) {
            synchronized (this) {
                if (client == null) {
                    if (StrUtil.isBlank(aliyunSmsConfig.getAccessKeyId())
                        || StrUtil.isBlank(aliyunSmsConfig.getAccessKeySecret())) {
                        throw new IllegalStateException("未配置 aliyun.sms.access-key-id / access-key-secret");
                    }
                    Config config = new Config()
                        .setAccessKeyId(aliyunSmsConfig.getAccessKeyId())
                        .setAccessKeySecret(aliyunSmsConfig.getAccessKeySecret())
                        .setEndpoint(aliyunSmsConfig.getEndpoint());
                    client = new Client(config);
                }
            }
        }
        return client;
    }

    @Override
    public void sendLoginCode(String phone) {
        try {
            SendSmsVerifyCodeRequest request = new SendSmsVerifyCodeRequest()
                .setPhoneNumber(phone)
                .setSignName(aliyunSmsConfig.getSignName())
                .setTemplateCode(aliyunSmsConfig.getTemplateCode())
                .setTemplateParam(aliyunSmsConfig.getTemplateParam())
                .setCodeLength(aliyunSmsConfig.getCodeLength())
                .setValidTime(aliyunSmsConfig.getValidTime())
                .setReturnVerifyCode(aliyunSmsConfig.getReturnVerifyCode());

            SendSmsVerifyCodeResponse response = client().sendSmsVerifyCode(request);
            boolean success = Boolean.TRUE.equals(response.getBody().getSuccess());
            if (!success) {
                // 常见错误码：FREQUENCY_FAIL 频控、MOBILE_NUMBER_ILLEGAL 号码非法、
                // FUNCTION_NOT_OPENED 未开通服务、isv.AMOUNT_NOT_ENOUGH 余额不足
                log.error("阿里云短信发送失败: code={}, message={}, requestId={}",
                    response.getBody().getCode(), response.getBody().getMessage(),
                    response.getBody().getRequestId());
                throw new IllegalStateException("短信发送失败: " + response.getBody().getMessage());
            }
            var model = response.getBody().getModel();
            log.info("阿里云短信已下发: phone={}, bizId={}", phone, model == null ? null : model.getBizId());
            if (Boolean.TRUE.equals(aliyunSmsConfig.getReturnVerifyCode()) && model != null) {
                log.warn("[DEBUG SMS] 本次验证码: {}（return-verify-code=true，仅限本地联调）", model.getVerifyCode());
            }
        } catch (IllegalStateException e) {
            throw e;
        } catch (TeaException e) {
            // 常见：isv.AMOUNT_NOT_ENOUGH 余额不足、FUNCTION_NOT_OPENED 未开通、
            // MOBILE_NUMBER_ILLEGAL 号码非法、FREQUENCY_FAIL 频控
            log.error("阿里云短信发送失败: phone={}, statusCode={}, code={}, message={}",
                phone, e.getStatusCode(), e.getCode(), e.getMessage());
            throw new IllegalStateException("短信发送失败: " + e.getMessage(), e);
        } catch (Exception e) {
            log.error("阿里云短信发送异常: phone={}", phone, e);
            throw new IllegalStateException("短信发送失败", e);
        }
    }

    @Override
    public boolean verifyLoginCode(String phone, String code) {
        try {
            CheckSmsVerifyCodeRequest request = new CheckSmsVerifyCodeRequest()
                .setPhoneNumber(phone)
                .setVerifyCode(code);

            CheckSmsVerifyCodeResponse response = client().checkSmsVerifyCode(request);
            // 注意：接口 Success=true 只代表调用成功，是否通过要看 Model.VerifyResult
            boolean pass = response.getBody().getModel() != null
                && "PASS".equalsIgnoreCase(response.getBody().getModel().getVerifyResult());
            if (!pass) {
                log.info("验证码校验未通过: phone={}, verifyResult={}, code={}", phone,
                    response.getBody().getModel() == null ? null : response.getBody().getModel().getVerifyResult(),
                    response.getBody().getCode());
            }
            return pass;
        } catch (TeaException e) {
            // 阿里云在「验证码错误/过期/压根没发过」时返回 HTTP 400 并抛 TeaException，
            // 这是正常的业务分支，不该当成系统故障打 ERROR 堆栈。
            if (Integer.valueOf(400).equals(e.getStatusCode())) {
                log.info("验证码校验未通过: phone={}, message={}", phone, e.getMessage());
            } else {
                // 非 400：AK 无效、服务未开通、余额不足等，属于配置/账户问题
                log.error("阿里云短信校验失败: phone={}, statusCode={}, code={}, message={}",
                    phone, e.getStatusCode(), e.getCode(), e.getMessage());
            }
            return false;
        } catch (Exception e) {
            log.error("阿里云短信校验异常: phone={}", phone, e);
            return false;
        }
    }
}

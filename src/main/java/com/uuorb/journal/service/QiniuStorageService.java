package com.uuorb.journal.service;

import cn.hutool.core.util.StrUtil;
import com.uuorb.journal.config.QiniuConfig;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.TreeMap;

/**
 * 七牛云存储（S3 兼容接口）：签发预签名 PUT URL。
 * <p>
 * 客户端拿到 URL 后直接 {@code PUT} 文件体上去，不需要带任何请求头签名，
 * 文件不经过我们的服务器。签名算法为 AWS Signature V4，只签 {@code host} 头，
 * payload 用 {@code UNSIGNED-PAYLOAD}。
 */
@Slf4j
@Service
public class QiniuStorageService {

    @Resource
    QiniuConfig qiniuConfig;

    private static final DateTimeFormatter AMZ_DATE = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'");
    private static final DateTimeFormatter DATE_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final String ALGORITHM = "AWS4-HMAC-SHA256";

    /**
     * 生成预签名 PUT URL。
     *
     * @param key 对象键，必须以配置的前缀开头
     */
    public String presignPut(String key) {
        assertConfigured();
        assertKeyAllowed(key);

        String host = URI.create(qiniuConfig.getEndpoint()).getHost();
        String region = qiniuConfig.getRegion();
        ZonedDateTime now = ZonedDateTime.now(ZoneOffset.UTC);
        String amzDate = AMZ_DATE.format(now);
        String dateStamp = DATE_STAMP.format(now);
        String scope = dateStamp + "/" + region + "/s3/aws4_request";

        Map<String, String> query = new TreeMap<>();
        query.put("X-Amz-Algorithm", ALGORITHM);
        query.put("X-Amz-Credential", qiniuConfig.getAccessKey() + "/" + scope);
        query.put("X-Amz-Date", amzDate);
        query.put("X-Amz-Expires", String.valueOf(qiniuConfig.getTokenExpireSeconds()));
        query.put("X-Amz-SignedHeaders", "host");

        String canonicalUri = "/" + uriEncode(key, true);
        StringBuilder canonicalQuery = new StringBuilder();
        query.forEach((k, v) -> {
            if (canonicalQuery.length() > 0) {
                canonicalQuery.append('&');
            }
            canonicalQuery.append(uriEncode(k, false)).append('=').append(uriEncode(v, false));
        });

        String canonicalRequest = "PUT\n" + canonicalUri + "\n" + canonicalQuery
            + "\nhost:" + host + "\n\nhost\nUNSIGNED-PAYLOAD";

        String stringToSign = ALGORITHM + "\n" + amzDate + "\n" + scope + "\n"
            + sha256Hex(canonicalRequest);

        byte[] signingKey = hmacSha256(("AWS4" + qiniuConfig.getSecretKey()).getBytes(StandardCharsets.UTF_8), dateStamp);
        signingKey = hmacSha256(signingKey, region);
        signingKey = hmacSha256(signingKey, "s3");
        signingKey = hmacSha256(signingKey, "aws4_request");
        String signature = hex(hmacSha256(signingKey, stringToSign));

        return StrUtil.removeSuffix(qiniuConfig.getEndpoint(), "/") + canonicalUri
            + "?" + canonicalQuery + "&X-Amz-Signature=" + signature;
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
        if (StrUtil.isBlank(qiniuConfig.getEndpoint()) || StrUtil.isBlank(qiniuConfig.getRegion())) {
            throw new IllegalStateException("未配置 qiniu.endpoint / region");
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

    /** RFC3986 编码：保留斜杠（用于 path），其余非 unreserved 字符都转义 */
    private static String uriEncode(String input, boolean keepSlash) {
        StringBuilder sb = new StringBuilder();
        for (byte b : input.getBytes(StandardCharsets.UTF_8)) {
            char c = (char) (b & 0xFF);
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                || c == '-' || c == '_' || c == '.' || c == '~'
                || (keepSlash && c == '/')) {
                sb.append(c);
            } else {
                sb.append('%').append(String.format("%02X", b & 0xFF));
            }
        }
        return sb.toString();
    }

    private static String sha256Hex(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return hex(md.digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] hmacSha256(byte[] key, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }
}

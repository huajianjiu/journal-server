package com.uuorb.journal.controller.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 七牛上传凭证。客户端拿 token 直传 uploadUrl，成功后访问 url。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class QiniuUploadToken {

    /** 上传凭证 */
    private String token;

    /** 对象键（由服务端生成，客户端不要自己拼） */
    private String key;

    /** 上传地址，POST multipart/form-data，字段：token、key、file */
    private String uploadUrl;

    /** 上传成功后的公开访问地址 */
    private String url;

    /** 凭证过期时间（秒级时间戳） */
    private Long expireAt;
}

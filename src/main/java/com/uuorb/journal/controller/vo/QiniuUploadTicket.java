package com.uuorb.journal.controller.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 七牛上传票据：客户端拿 uploadUrl 直接 PUT 文件体即可（S3 预签名 URL）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class QiniuUploadTicket {

    /** 预签名 PUT 地址，已含签名，有效期见 expireAt */
    private String uploadUrl;

    /** 固定为 PUT */
    private String method;

    /** 对象键（服务端生成，客户端不要自己拼） */
    private String key;

    /** 上传成功后的公开访问地址 */
    private String url;

    /** 过期时间（秒级时间戳） */
    private Long expireAt;
}

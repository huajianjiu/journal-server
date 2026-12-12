package com.uuorb.journal.exception;

import com.uuorb.journal.constant.ResultStatus;
import com.uuorb.journal.controller.vo.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

/**
 * 全局异常处理：把异常收敛成统一的 Result 响应体。
 *
 * <p>约定：
 * <ul>
 *   <li>{@link CustomException}（业务异常）→ HTTP 200 + {@code {"code": 业务码, "msg": 文案}}；</li>
 *   <li>其它未捕获异常 → 记录带堆栈的 error 日志，HTTP 500 + {@code Result.error(GENERAL_ERROR)}；</li>
 *   <li>Spring MVC 自身的 4xx（404 的 NoHandlerFoundException / NoResourceFoundException、
 *       405 的 HttpRequestMethodNotSupportedException、400 参数异常等）不在这里转成 500，
 *       原样抛回给默认的 HandlerExceptionResolver，保持默认状态码与响应。</li>
 * </ul>
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(CustomException.class)
    public Result<Void> handleCustomException(CustomException e) {
        ResultStatus status = e.getCustomErrEnum();
        if (status == null) {
            status = ResultStatus.GENERAL_ERROR;
        }
        log.warn("业务异常: code={}, msg={}", status.getCode(), status.getMsg());
        return Result.error(status);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public Result<Void> handleMaxUploadSizeExceeded(MaxUploadSizeExceededException e) {
        log.warn("上传文件过大: {}", e.getClass().getSimpleName());
        return Result.error(ResultStatus.FILE_TOO_LARGE.getCode(), "图片过大，请压缩后重试");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Result<Void>> handleException(Exception e) throws Exception {
        // Spring 6 里 MVC 自带的状态码异常都实现了 ErrorResponse（NoHandlerFoundException、
        // NoResourceFoundException、HttpRequestMethodNotSupportedException、参数校验异常等）。
        // 这里抛出同一个异常实例：ExceptionHandlerExceptionResolver 识别到它就是原始异常后会
        // 返回 null，请求继续交给 ResponseStatusExceptionResolver / DefaultHandlerExceptionResolver
        // 处理，404 仍是 404、405 仍是 405，不会被包成 500。
        if (e instanceof ErrorResponse) {
            throw e;
        }

        log.error("未捕获异常", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
            .body(Result.error(ResultStatus.GENERAL_ERROR));
    }
}

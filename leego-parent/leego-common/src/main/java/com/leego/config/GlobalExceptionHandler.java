package com.leego.config;

import com.leego.constant.ResultCode;
import com.leego.exception.BusinessException;
import com.leego.result.Result;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(BusinessException.class)
    public Result<?> handleBusinessException(BusinessException e) {
        return Result.error(e.getCode(), e.getMessage());
    }

    /**
     * 保留 ResponseStatusException 的状态码。没有这个处理器时，下面的 Exception 兜底
     * 会把它变成 HTTP 200 + code 500，前端 SSE 就收不到 403/409，只能一直等。
     */
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Result<?>> handleResponseStatus(ResponseStatusException e) {
        int status = e.getStatusCode().value();
        String reason = e.getReason() == null ? "请求失败" : e.getReason();
        return ResponseEntity.status(status).body(Result.error(status, reason));
    }

    /**
     * SSE 客户端断开后响应通道已不可写，不能再返回 Result（SSE 的 Content-Type
     * 没有对应的消息转换器）。这里直接结束请求，避免正常断开被当成服务端错误刷屏。
     */
    @ExceptionHandler(AsyncRequestNotUsableException.class)
    public void handleAsyncRequestNotUsable(AsyncRequestNotUsableException e) {
        // 客户端已断开，无需写回任何内容。
    }

    @ExceptionHandler(Exception.class)
    public Result<?> handleException(Exception e) {
        e.printStackTrace();
        return Result.error(ResultCode.SERVER_ERROR.getCode(),
                ResultCode.SERVER_ERROR.getMessage());
    }
}

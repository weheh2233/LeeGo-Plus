package com.leego.config;

import com.leego.constant.ResultCode;
import com.leego.exception.BusinessException;
import com.leego.result.Result;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(BusinessException.class)
    public Result<?> handleBusinessException(BusinessException e) {
        return Result.error(e.getCode(), e.getMessage());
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

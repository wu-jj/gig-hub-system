package com.scxd.gig.application.config;

import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import com.scxd.gig.application.response.Response;
import com.scxd.gig.exception.ServiceException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.support.DefaultMessageSourceResolvable;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestTimeoutException;

import java.time.format.DateTimeParseException;
import java.util.stream.Collectors;

@Slf4j
@RestControllerAdvice
public class GlobalControllerAdvice {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public Response<String> handle(MethodArgumentNotValidException e) {
        return Response.failed(e.getBindingResult().getAllErrors().stream().map(DefaultMessageSourceResolvable::getDefaultMessage).collect(Collectors.joining("; ")));
    }

    @ExceptionHandler(ServiceException.class)
    public Response<String> handle(ServiceException e) {
        return Response.failed(e.getMessage());
    }

    /**
     * 处理异步请求超时异常
     */
    @ExceptionHandler(AsyncRequestTimeoutException.class)
    public Response<String> handle(AsyncRequestTimeoutException e) {
        log.warn("异步请求超时: {}", e.getMessage());
        return Response.failed("请求处理超时，请稍后重试或联系管理员");
    }

    @ExceptionHandler(Exception.class)
    public Response<String> handle(Exception e) {
        log.error("system unhandled exception: ", e);
        if (e instanceof HttpMessageNotReadableException) {
            Throwable rootCause = ((HttpMessageNotReadableException) e).getRootCause();
            if (rootCause instanceof DateTimeParseException) {
                return Response.failed(String.format("字符串【%s】无法被转换成日期。请检查请求体。", ((DateTimeParseException) rootCause).getParsedString()));
            }
            if (rootCause instanceof MismatchedInputException) {
                return Response.failed(String.format("JSON请求格式有误，行【%s】，列【%s】", ((MismatchedInputException) rootCause).getLocation().getLineNr(),
                        ((MismatchedInputException) rootCause).getLocation().getColumnNr()));
            }
            return Response.failed("HTTP请求格式有误！请检查请求是否与提供的模板一致。");
        }
        if (e instanceof HttpRequestMethodNotSupportedException) {
            return Response.failed(String.format("当前请求仅支持【%s】，不支持【[%s]】", ((HttpRequestMethodNotSupportedException) e).getSupportedHttpMethods(), ((HttpRequestMethodNotSupportedException) e).getMethod()));
        }
        return Response.failed("系统未知异常，请联系管理员。");
    }

}

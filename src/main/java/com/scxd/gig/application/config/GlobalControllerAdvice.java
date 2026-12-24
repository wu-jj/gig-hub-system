package com.scxd.gig.application.config;

import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import com.scxd.gig.application.response.Response;
import com.scxd.gig.exception.BusinessConflictException;
import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.exception.StorageWriteException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.support.DefaultMessageSourceResolvable;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestTimeoutException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;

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

    /** 文件过大时重复发送同一张照片无法解决问题，提示用户重新拍摄。 */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Response<String>> handle(MaxUploadSizeExceededException e) {
        HttpStatus status = HttpStatus.PAYLOAD_TOO_LARGE;
        return ResponseEntity.status(status).body(Response.warning("上传文件过大，请缩小文件或重新拍摄", status.value()));
    }

    /** 解析失败发生在控制器之前，照片还没有写入，不应让客户端放弃本地原图。 */
    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<Response<String>> handle(MultipartException e) {
        log.warn("附件上传请求解析失败", e);
        HttpStatus status = HttpStatus.BAD_REQUEST;
        return ResponseEntity.status(status).body(Response.warning("附件上传请求解析失败，请保留原图重试，若仍失败请联系管理员", status.value()));
    }

    /** 区分对象存储不可用和业务拒绝，避免客户端把可补传照片标记为永久拒绝。 */
    @ExceptionHandler(StorageWriteException.class)
    public ResponseEntity<Response<String>> handle(StorageWriteException e) {
        HttpStatus status = HttpStatus.SERVICE_UNAVAILABLE;
        return ResponseEntity.status(status).body(Response.warning(e.getMessage(), status.value()));
    }

    /**
     * 权限不足：账号已认证但无权办理（角色、车间、端范围或数据范围不符）。
     * 必须返回 HTTP 403，不得以业务成功码或 200 掩盖。
     */
    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<Response<String>> handle(ForbiddenException e) {
        log.warn("业务权限不足：{}", e.getMessage());
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Response.forbidden(e.getMessage()));
    }

    /**
     * 业务状态或版本冲突：单据已被他人处理、版本过期或互斥动作已被抢先。
     */
    @ExceptionHandler(BusinessConflictException.class)
    public ResponseEntity<Response<String>> handle(BusinessConflictException e) {
        log.warn("业务冲突：{}", e.getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Response.conflict(e.getMessage()));
    }

    /**
     * 乐观锁版本过期：单据在本次提交期间已被其他请求推进。
     */
    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<Response<String>> handle(OptimisticLockingFailureException e) {
        log.warn("业务版本冲突：{}", e.getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Response.conflict("单据已被他人处理，请刷新后重试"));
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

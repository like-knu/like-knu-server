package com.woopaca.likeknu.exception;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.apache.catalina.connector.ClientAbortException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.context.request.async.AsyncRequestTimeoutException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@Slf4j
@RestControllerAdvice
public class ExceptionControllerAdvice {

    /** SQL 등 내부 오류 내용이 앱에 보이지 않도록 예상하지 못한 오류에는 항상 이 문구를 보낸다. */
    private static final String INTERNAL_ERROR_MESSAGE = "잠시 후 다시 시도해 주세요.";

    /** 예상한 오류이므로 스택트레이스 없이 어떤 요청이었는지만 남긴다. */
    @ExceptionHandler(value = BusinessException.class)
    protected ResponseEntity<String> businessExceptionHandler(BusinessException exception, HttpServletRequest request) {
        String message = exception.getMessage();
        log.info("BusinessException: {} {} - {}", request.getMethod(), request.getRequestURI(), message);
        return ResponseEntity.badRequest()
                .body(message);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    protected ResponseEntity<String> noResourceFoundExceptionHandler(NoResourceFoundException exception) {
        return ResponseEntity.notFound()
                .build();
    }

    @ExceptionHandler(value = ClientAbortException.class)
    protected ResponseEntity<String> clientAbortExceptionHandler(ClientAbortException exception) {
        log.debug("ClientAbortException: {}", exception.getMessage());
        return ResponseEntity.ok()
                .build();
    }

    /** 답변을 스트리밍하는 중에 앱이 떠났거나 시간이 지났다. 이미 응답을 시작해 본문을 쓸 수 없다. */
    @ExceptionHandler(value = {AsyncRequestNotUsableException.class, AsyncRequestTimeoutException.class})
    protected void asyncRequestExceptionHandler(Exception exception) {
        log.debug("{}: {}", exception.getClass().getSimpleName(), exception.getMessage());
    }

    @ExceptionHandler(value = Exception.class)
    protected ResponseEntity<String> exceptionHandler(Exception exception) {
        log.error("Exception: {}", exception.getMessage(), exception);
        return ResponseEntity.internalServerError()
                .body(INTERNAL_ERROR_MESSAGE);
    }
}

package com.woopaca.likeknu.admin;

import com.woopaca.likeknu.exception.BusinessException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.Map;

/** 앱 API와 달리 오류를 어드민 화면으로 보여준다. */
@Slf4j
@Order(Ordered.HIGHEST_PRECEDENCE)
@ControllerAdvice(assignableTypes = {AdminController.class, AdminCityBusController.class})
public class AdminControllerAdvice {

    @ExceptionHandler(BusinessException.class)
    public Object handleBusinessException(BusinessException exception, HttpServletRequest request,
                                          RedirectAttributes redirect) {
        return showError(exception.getMessage(), HttpStatus.BAD_REQUEST, request, redirect);
    }

    @ExceptionHandler(Exception.class)
    public Object handleException(Exception exception, HttpServletRequest request, RedirectAttributes redirect) {
        log.error("Admin exception: {}", exception.getMessage(), exception);
        return showError("처리하지 못했어요. 잠시 후 다시 시도해 주세요.", HttpStatus.INTERNAL_SERVER_ERROR, request, redirect);
    }

    /** 버튼을 눌러 난 오류는 보던 화면에서 알리고, 화면을 열다 난 오류는 오류 화면을 보여준다. */
    private Object showError(String message, HttpStatus status, HttpServletRequest request, RedirectAttributes redirect) {
        String referer = request.getHeader("Referer");
        if (request.getMethod().equals("POST") && referer != null) {
            redirect.addFlashAttribute("error", message);
            return "redirect:" + toAdminPath(referer);
        }
        return new ModelAndView("admin/error", Map.of("message", message), status);
    }

    private static String toAdminPath(String referer) {
        try {
            var uri = UriComponentsBuilder.fromUriString(referer).build();
            if (uri.getPath() != null && uri.getPath().startsWith("/admin")) {
                return uri.getQuery() == null ? uri.getPath() : uri.getPath() + "?" + uri.getQuery();
            }
        } catch (IllegalArgumentException ignored) {
            // 주소를 읽을 수 없으면 홈으로 보낸다.
        }
        return "/admin";
    }
}

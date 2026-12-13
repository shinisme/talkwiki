package com.talkwiki.common;

import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;

/** 컨트롤러가 직접 처리하지 않은 오류를 error.html로 보여 준다. DB 오류 원문은 사용자에게 노출하지 않는다. */
@ControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(AppException.class)
    public String handleApp(AppException e, HttpServletResponse res, Model model) {
        res.setStatus(e.status().value());
        model.addAttribute("status", e.status().value());
        model.addAttribute("message", e.getMessage());
        return "error";
    }

    @ExceptionHandler(DataAccessException.class)
    public String handleDb(DataAccessException e, HttpServletResponse res, Model model) {
        log.error("처리하지 못한 DB 오류 (SQLSTATE {})", SqlErrors.sqlState(e), e);
        res.setStatus(500);
        model.addAttribute("status", 500);
        model.addAttribute("message", "데이터베이스 오류가 발생해 작업을 모두 취소했습니다. (SQLSTATE " + SqlErrors.sqlState(e) + ")");
        return "error";
    }
}

package com.woopaca.likeknu.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** 앱과 스토어에서 여는 개인정보처리방침. 내용은 templates/privacy.html에 있다. */
@Controller
public class PrivacyPolicyController {

    @GetMapping("/privacy")
    public String privacyPolicy() {
        return "privacy";
    }
}

package com.haomei.haomei.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * 前端使用 history 路由，直接访问/刷新页面路径时回退到 index.html。
 * 仅匹配页面路由，不影响 /api、/ws、/actuator 等接口。
 */
@Controller
public class SpaForwardController {

    @GetMapping({"/admin", "/admin/**", "/queue", "/receipt/**"})
    public String forwardToIndex() {
        return "forward:/index.html";
    }
}

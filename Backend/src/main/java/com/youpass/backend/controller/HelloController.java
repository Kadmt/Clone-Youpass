package com.youpass.backend.controller;


import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/greeting/public")
public class HelloController {

    @GetMapping("/hello")
    public String greeting() {
        return "De nhu an keo";
    }
}

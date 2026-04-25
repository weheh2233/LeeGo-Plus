package com.leego.controller;

import com.leego.dto.AddFeedbackDTO;
import com.leego.result.Result;
import com.leego.service.UserFeedbackService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class UserFeedbackController {

    private final UserFeedbackService userFeedbackService;

    @PostMapping("/feedback")
    public Result<Void> addFeedback(@Valid @RequestBody AddFeedbackDTO dto, HttpServletRequest request) {
        Long tokenUserId = (Long) request.getAttribute("userId");

        userFeedbackService.addFeedback(dto, tokenUserId);

        return Result.success("反馈已提交，感谢您的建议", null);
    }
}

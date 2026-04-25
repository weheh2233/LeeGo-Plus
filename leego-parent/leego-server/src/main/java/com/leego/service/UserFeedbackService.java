package com.leego.service;



import com.leego.dto.AddFeedbackDTO;

public interface UserFeedbackService {

    void addFeedback(AddFeedbackDTO dto, Long tokenUserId);
}

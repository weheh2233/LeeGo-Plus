package com.leego.service.impl;


import com.leego.dto.AddFeedbackDTO;
import com.leego.entity.UserFeedback;
import com.leego.exception.BusinessException;
import com.leego.mapper.UserFeedbackMapper;
import com.leego.service.UserFeedbackService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserFeedbackServiceImpl implements UserFeedbackService {

    private final UserFeedbackMapper userFeedbackMapper;

    @Override
    public void addFeedback(AddFeedbackDTO dto, Long tokenUserId) {
        if (tokenUserId == null) {
            throw new BusinessException(403, "用户未登录");
        }

        if (dto.getFeedbackType() < 1 || dto.getFeedbackType() > 4) {
            throw new BusinessException(400, "反馈类型不合法");
        }

        // 如果productId为0或null，设置为null（表示通用反馈）
        Long productId = dto.getProductId();
        if (productId == null || productId == 0) {
            productId = null;
        }

       UserFeedback feedback = UserFeedback.builder()
               .userId(tokenUserId)
               .productId(productId)
               .feedbackType(dto.getFeedbackType())
                .content(dto.getContent())
                .status(0).build();

        userFeedbackMapper.insert(feedback);

        log.info("用户反馈提交成功: userId={}, productId={}, feedbackType={}",
                tokenUserId, productId, dto.getFeedbackType());
    }
}

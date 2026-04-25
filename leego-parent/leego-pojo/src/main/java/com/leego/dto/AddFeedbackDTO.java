package com.leego.dto;





import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AddFeedbackDTO implements Serializable {


    private Long productId;


    private Integer feedbackType;


    private String content;
}

package com.leego.entity;

import lombok.Data;
import java.io.Serializable;

@Data
public class WarningRule implements Serializable {
    
    /** 规则ID */
    private Integer id;
    
    /** 规则编码 */
    private String ruleCode;
    
    /** 规则名称 */
    private String ruleName;
    
    /** 规则说明 */
    private String description;
    
    /** 法律依据 */
    private String category;
    
    /** 严重程度: 1提示, 2警告, 3严重违规 */
    private Integer severity;
    
    /** 检测逻辑配置(JSON) */
    private String checkLogic;
}

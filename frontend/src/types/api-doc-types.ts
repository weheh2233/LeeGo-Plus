/**
 * 理购(LeeGo) - 智能购物助手 API类型定义
 * 根据接口文档V2.0定义
 */

// 统一响应结构
export interface ApiResponse<T = unknown> {
  code: number;
  message: string;
  data: T;
  timestamp: number;
}

// 分页参数
export interface PaginationParams {
  pageNum?: number;
  pageSize?: number;
}

// 分页响应
export interface PageResult<T> {
  list: T[];
  total: number;
  pageNum: number;
  pageSize: number;
  totalPages: number;
}

// 用户信息
export interface UserInfo {
  userId: number;
  username: string;
  avatar?: string;
  phone?: string;
  email?: string;
  role?: number;
  createTime?: string;
}

// 登录响应
export interface LoginResponse {
  accessToken: string;
  refreshToken: string;
  expiresIn: number;
  userInfo: UserInfo;
}

// 刷新Token响应
export interface RefreshTokenResponse {
  accessToken: string;
  expiresIn: number;
}

// 搜索结果项
export interface SearchResultItem {
  name: string;
  img: string;
  tag: string;
  platforms: {
    platform: string;
    shopName: string;
    price: number;
  }[];
}

// 搜索响应
export interface SearchResponse {
  list: SearchResultItem[];
}

// AI分析结果项
export interface AnalysisResultItem {
  product_name: string;
  ligou_value: number;
  ligou_level: string;
  analysis: string;
  legal_warning: {
    laws: {
      name: string;
      article: string;
    }[];
  } | null;
  cultural_heritage?: string | null;
  zero_cost_alternative?: string | null;
}

// 反馈类型枚举
export enum FeedbackTypeEnum {
  MISTAKEN_INTELLIGENCE_TAX = 1,    // 误判智商税
  MISSED_INTELLIGENCE_TAX = 2,      // 漏报智商税
  PRICE_ERROR = 3,                  // 价格错误
  RECOMMENDATION_IRRELEVANT = 4     // 推荐不相关
}

// 业务错误码
export const BusinessErrorCodes = {
  // 用户相关 (10001-10007)
  10001: '用户名已存在',
  10002: '手机号已注册',
  10003: '验证码错误或已过期',
  10004: '用户名或密码错误',
  10005: 'Token已过期',
  10006: 'Token无效',
  10007: '无操作权限',
  // 商品相关 (20001-20003)
  20001: '商品不存在',
  20002: '商品分析失败',
  20003: '价格数据获取失败',
  // 平台相关 (30001-30002)
  30001: '平台不支持',
  30002: '请求过于频繁',
  // 系统相关 (50001)
  50001: '系统内部错误',
} as const;

export type BusinessErrorCode = keyof typeof BusinessErrorCodes;
// ============================================
// API 配置
// ============================================
// 默认相对路径，浏览器与 Next/Nginx 同源转发，避免 CORS 和 localhost 直连
export const API_BASE_URL = process.env.NEXT_PUBLIC_API_BASE_URL || '/api/v1';
// 与后端 com.leego.constant.ResultCode 保持一致。
export const RESULT_CODE = {
  SUCCESS: 200,
  BAD_REQUEST: 400,
  UNAUTHORIZED: 401,
  FORBIDDEN: 403,
  NOT_FOUND: 404,
  SERVER_ERROR: 500,
} as const;
export const REQUEST_TIMEOUT = 30000; // 30秒超时，增加以适应较慢的请求
export const DEFAULT_TIMEOUT = 10000; // 默认10秒超时
export const ANALYZE_TIMEOUT = 60000; // 分析类请求60秒超时
export const SEARCH_TIMEOUT = 20000; // 搜索请求20秒超时
export const DEBOUNCE_DELAY = 500; // 防抖延迟
export const SMS_COUNTDOWN = 60; // 验证码倒计时秒数

// Token 存储键名
export const TOKEN_KEY = 'ligou_access_token';
export const REFRESH_TOKEN_KEY = 'ligou_refresh_token';
export const USER_INFO_KEY = 'ligou_user_info';

// 验证码类型
export const SMS_TYPE = {
  REGISTER: 1,
  LOGIN: 2,
  RESET_PASSWORD: 3,
  BIND_PHONE: 4,
} as const;

// 反馈类型
export const FEEDBACK_TYPE = {
  SUGGESTION: 1,
  BUG: 2,
  OTHER: 3,
} as const;

// 平台标识
export const PLATFORMS = {
  TAOBAO: '淘宝',
  TMALL: '天猫',
  JD: '京东',
  PDD: '拼多多',
  SUNING: '苏宁',
  GWW: '国美',
} as const;

// 理购等级
export const LIGOU_LEVELS = [
  { min: 90, level: 'S级', label: '强烈推荐', color: 'text-emerald-500' },
  { min: 80, level: 'A级', label: '推荐', color: 'text-blue-500' },
  { min: 60, level: 'B级', label: '一般', color: 'text-yellow-500' },
  { min: 0, level: 'C级', label: '不建议', color: 'text-red-500' },
] as const;

// 登录页配置
export const LOGIN_TABS = [
  { key: 'account', label: '账号密码登录' },
  { key: 'sms', label: '短信验证码登录' },
] as const;

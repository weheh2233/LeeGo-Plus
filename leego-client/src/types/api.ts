// ============================================
// 理购 - 智能购物助手 API 类型定义
// ============================================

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
  list?: T[];        // 标准字段
  records?: T[];     // 兼容后端可能返回的字段名
  total: number;
  pageNum: number;
  pageSize: number;
  totalPages: number;
}

// ============================================
// 用户中心模块
// ============================================

// 用户信息
export interface UserInfo {
  userId: number;
  username: string;
  nickname?: string;
  phone?: string;
  email?: string;
  avatarUrl?: string;
  avatar?: string;
  gender?: number;
  role?: number;
  status?: number;
  createdAt?: string;
}

// 登录请求
export interface LoginRequest {
  loginType: number;
  account: string;
  password?: string;
  smsCode?: string;
}

// 登录响应
export interface LoginResponse {
  accessToken: string;
  refreshToken: string;
  expiresIn: number;
  userInfo: UserInfo;
}

// 刷新Token请求
export interface RefreshTokenRequest {
  refreshToken: string;
}

// 刷新Token响应
export interface RefreshTokenResponse {
  accessToken: string;
  refreshToken?: string;
  expiresIn: number;
}

// 修改个人信息请求
export interface UpdateProfileRequest {
  nickname?: string;
  avatarUrl?: string;
  gender?: number;
  phone?: string;    // 手机号
  email?: string;   // 邮箱
}

// 修改密码请求
export interface UpdatePasswordRequest {
  oldPassword: string;
  newPassword: string;
  confirmPassword: string;
}

// 修改密码响应
export interface UpdatePasswordResponse {
  message: string;
}

// 重置密码请求
export interface ResetPasswordRequest {
  phone: string;
  smsCode: string;
  newPassword: string;
}

// 发送验证码请求
export interface SendSmsRequest {
  phone: string;
  type: number; // 验证码类型
}

// 发送验证码响应
export interface SendSmsResponse {
  smsCode: string; // 验证码 - 仅在开发环境返回
}

// 绑定手机/邮箱请求
export interface BindAccountRequest {
  type: number; // 1-手机，2-邮箱
  value: string; // 手机号或邮箱地址
  code: string; // 验证码
}

// 注销账号请求
export interface DeleteAccountRequest {
  password: string;
}

// ============================================
// AI智能导购模块
// ============================================

// 商品平台价格
export interface PlatformPrice {
  platform: string; // 平台名称
  shopName: string; // 店铺名称
  price: number; // 价格
  updatedAt?: string;
}

// 商品信息
export interface Product {
  productId: number;
  name: string;
  img?: string;
  tag?: string;
  matchReasons?: string[];
  platforms: PlatformPrice[];
}

// 商品搜索请求
// 身份由 JWT 提供，预算由搜索会话记录，请求体不再携带 userId / gender。
export interface ProductSearchRequest {
  keyword: string;
  budget?: number;
  queryId?: string;
  pageNum?: number;
  pageSize?: number;
}

// 商品搜索响应
export interface ProductSearchResponse {
  queryId: string;
  list: Product[];
  pageNum?: number;
  pageSize?: number;
  total?: number;
  hasMore?: boolean;
}

// AI分析请求
export interface ProductAnalyzeRequest {
  productId: number;
  queryId: string;
  /** 本次分析的可选预算；为空时使用搜索记录中的预算 */
  budget?: number;
}

// AI分析响应
export interface ProductAnalyzeResponse {
  analysisId: string;
  queryId?: string;
  productId: number;
  productName: string;
  brand?: string;
  category?: string;
  budget?: number | null;
  minPrice?: number | null;
  platforms: {
    platformId: string;
    shopName: string;
    price?: number | null;
  }[];
  ligouValue?: number | null;
  ligouLevel?: string | null;
  summary: string;
  utilityScore?: number | null;
  marketFitScore?: number | null;
  marketPerformanceScore?: number | null;
  baseScore?: number | null;
  priceCoefficient?: number | null;
  scoreMode?: string | null;
  utilityDetails?: Record<string, number> | null;
  marketFitDetails?: Record<string, number> | null;
  marketPerformanceDetails?: Record<string, number> | null;
  usedEvidence?: {
    evidenceId: string;
    scope: string;
    title: string;
    content: string;
    sourceFile?: string | null;
    sourceUrl?: string | null;
    chunkIndex?: number | null;
  }[];
  usedEvidenceIds?: string[];
  missingEvidence?: string[];
  risks?: string[];
  alternatives?: string[];
  legalWarning?: string | null;
  culturalHeritage?: string | null;
  zeroCostAlternative?: string | null;
}

export interface VipPermission {
  allowed: boolean;
  admin: boolean;
  vip: boolean;
  reason: string;
  expiresAt?: string | null;
}

export interface AnalysisSession {
  sessionId: string;
  analysisId: string;
  state: string;
  userMessageCount: number;
  status: number;
  canSend: boolean;
  vipAllowed: boolean;
  vipReason: string;
  lastActiveAt?: string | null;
}

export interface AnalysisSessionMessage {
  cursor: number;
  messageId: string;
  role: 'USER' | 'ASSISTANT';
  messageType: string;
  content: string;
  payloadJson?: string | null;
  usedEvidenceIds?: string | null;
  status: 'GENERATING' | 'COMPLETED' | 'FAILED';
  createdAt?: string | null;
}

export interface AnalysisSessionHistory {
  list: AnalysisSessionMessage[];
  hasMore: boolean;
  nextCursor?: number | null;
}

export interface RecommendationPlatformPrice {
  platform: string;
  shopName: string;
  price?: number | null;
  updatedAt?: string | null;
}

export interface ProductRecommendationCard {
  productId: number;
  name: string;
  img?: string | null;
  tag?: string | null;
  matchReasons?: string[];
  platforms?: RecommendationPlatformPrice[];
  reason?: string | null;
  matchedConditions?: string[];
  missingInformation?: string[];
}

export interface RecommendationContext {
  schemaVersion?: number;
  queryText?: string | null;
  category?: { value?: string | null; source?: string | null } | null;
  budget?: { min?: number | null; max?: number | null; source?: string | null } | null;
  useCases?: string[];
  mustHave?: string[];
  preferences?: string[];
  exclude?: string[];
  assumptions?: string[];
  missingFields?: string[];
}

export interface ProductRecommendationPayload {
  responseKind?: string | null;
  contextVersion?: number;
  recommendationContext?: RecommendationContext | null;
  assumptions?: string[];
  missingInformation?: string[];
  recommendations: ProductRecommendationCard[];
}

// ============================================
// 用户行为模块
// ============================================

// 收藏商品项
export interface FavoriteItem {
  favoriteId: number;
  userId?: string;
  productId: number;
  productName: string;
  mainImage?: string;  // 后端返回的字段名
  productImage?: string;  // 兼容旧代码
  productPrice?: number;
  productPlatforms?: PlatformPrice[];  // 商品在各平台的价格信息列表
  favoritedAt: string;
}

// 新增收藏请求
export interface AddFavoriteRequest {
  productId: number;
}

// 浏览历史项
export interface HistoryItem {
  id?: number;  // 后端返回的字段名
  historyId?: number;  // 兼容旧代码
  userId: string;
  msg: string;
  queryId?: string;
  resultProductIds?: string;  // 后端返回的字段
  lastAnalyzedProductId?: number | null;  // 该搜索下最近一次分析的商品
  budget?: number | null;  // 本次搜索使用的预算，恢复搜索时必须带回
  viewedAt: string;
}

// 分析历史项
export interface AnalysisHistoryItem {
  analysisId: string;
  productId: number;
  productName?: string | null;
  brand?: string | null;
  category?: string | null;
  queryId?: string | null;
  budget?: number | null;
  ligouValue?: number | null;
  ligouLevel?: string | null;
  summary?: string | null;
  createdAt: string;
}

// 新增浏览历史请求
export interface AddHistoryRequest {
  userId: string;
  msg: string;
}

// 用户反馈请求
export interface FeedbackRequest {
  productId?: number; // 商品ID（可选，为通用反馈）
  feedbackType: number; // 1-误判智商税，2-漏报智商税，3-价格错误，4-推荐不相关
  content: string;
}

// ============================================
// 业务错误码
// ============================================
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

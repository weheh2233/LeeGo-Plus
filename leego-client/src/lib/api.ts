// API 服务封装
// ============================================

import { apiClient, searchApiClient, analyzeApiClient } from './api-client';
import { API_BASE_URL, TOKEN_KEY, REFRESH_TOKEN_KEY } from '@/config/api';
import { 
  LoginRequest, 
  LoginResponse, 
  SendSmsRequest, 
  ApiResponse, 
  ProductSearchRequest, 
  ProductSearchResponse, 
  ProductAnalyzeRequest, 
  ProductAnalyzeResponse, 
  PageResult,
  FavoriteItem, 
  AddFavoriteRequest, 
  HistoryItem,
  AnalysisHistoryItem,
  UpdateProfileRequest,
  UserInfo,
  UpdatePasswordRequest,
  UpdatePasswordResponse,
  RefreshTokenRequest,
  RefreshTokenResponse,
  FeedbackRequest,
  ResetPasswordRequest,
  DeleteAccountRequest
} from '@/types/api';
import {
  AnalysisSession,
  AnalysisSessionHistory,
  AnalysisSessionMessage,
  VipPermission,
} from '@/types/api';

function normalizeUserInfo(userInfo: UserInfo): UserInfo {
  return {
    ...userInfo,
    avatarUrl: userInfo.avatarUrl || userInfo.avatar,
  };
}

// 用户认证相关API
export const login = async (data: LoginRequest): Promise<ApiResponse<LoginResponse>> => {
  const response = await apiClient.request<LoginResponse>('/user/login', {
    method: 'POST',
    body: data,
    requireAuth: false,
  });
  if (response.data?.userInfo) {
    response.data.userInfo = normalizeUserInfo(response.data.userInfo);
  }
  return response;
};

export const sendSms = async (data: SendSmsRequest): Promise<ApiResponse<void>> => {
  return apiClient.request<void>('/user/sms/send', {
    method: 'POST',
    body: data,
    requireAuth: false,
  });
};

export const initPassword = async (data: {
  newPassword: string;
  confirmPassword: string;
}): Promise<ApiResponse<void>> => {
  return apiClient.request<void>('/user/password/init', {
    method: 'POST',
    body: data,
    requireAuth: true,
  });
};

export const refreshToken = async (data: RefreshTokenRequest): Promise<ApiResponse<RefreshTokenResponse>> => {
  return apiClient.request<RefreshTokenResponse>('/user/refresh', {
    method: 'POST',
    body: data,
    requireAuth: false,
  });
};

export const logout = async (): Promise<ApiResponse<null>> => {
  return apiClient.request<null>('/user/logout', {
    method: 'POST',
    requireAuth: true,
  });
};

// 产品搜索和分析API
export const searchProducts = async (data: ProductSearchRequest, signal?: AbortSignal): Promise<ApiResponse<ProductSearchResponse>> => {
  // 使用专门的搜索API客户端，具有适当的超时时间
  return searchApiClient.request<ProductSearchResponse>('/product/search', {
    method: 'POST',
    body: data,
    requireAuth: true,
    signal, // 添加signal参数
  });
};

export const analyzeProduct = async (data: ProductAnalyzeRequest, signal?: AbortSignal): Promise<ApiResponse<ProductAnalyzeResponse>> => {
  // 使用专门的分析API客户端，调用非流式分析接口
  return analyzeApiClient.request<ProductAnalyzeResponse>('/product/analyze/sync', {
    method: 'POST',
    body: data,
    requireAuth: true,
    signal, // 添加signal参数
  });
};

export type ProductAnalysisSseEvent = {
  event: 'status' | 'result' | 'done' | 'error';
  data: Record<string, unknown>;
};

export async function streamAnalyzeProduct(
  data: ProductAnalyzeRequest,
  onEvent: (event: ProductAnalysisSseEvent) => void,
  signal?: AbortSignal,
): Promise<void> {
  const token = typeof window === 'undefined' ? null : localStorage.getItem(TOKEN_KEY);
  const response = await fetch(sessionEndpoint('/product/analyze'), {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Accept: 'text/event-stream',
      'Cache-Control': 'no-cache',
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
    },
    body: JSON.stringify(data),
    signal,
  });
  if (!response.ok || !response.body) {
    throw await describeStreamError(response, '商品分析请求失败');
  }

  // 兼容后端尚未切换到 SSE 的旧实例，避免把普通 JSON 响应误判为空流。
  const contentType = response.headers.get('content-type') || '';
  if (!contentType.includes('text/event-stream')) {
    const legacyResponse = await response.json() as Record<string, unknown>;
    onEvent({ event: 'result', data: legacyResponse });
    onEvent({ event: 'done', data: { complete: true } });
    return;
  }

  const reader = response.body.getReader();
  const decoder = new TextDecoder();
  let buffer = '';
  let eventName = 'message';
  let dataLines: string[] = [];

  const flush = () => {
    if (!dataLines.length) return;
    try {
      onEvent({
        event: eventName as ProductAnalysisSseEvent['event'],
        data: JSON.parse(dataLines.join('\n')),
      });
    } catch {
      console.warn('无法解析商品分析 SSE 事件', dataLines.join('\n'));
    }
    eventName = 'message';
    dataLines = [];
  };

  while (true) {
    const { value, done } = await reader.read();
    buffer += decoder.decode(value || new Uint8Array(), { stream: !done });
    const lines = buffer.split(/\r?\n/);
    buffer = lines.pop() || '';
    for (const line of lines) {
      if (!line) flush();
      else if (line.startsWith('event:')) eventName = line.slice(6).trim();
      else if (line.startsWith('data:')) dataLines.push(line.slice(5).trimStart());
    }
    if (done) {
      if (buffer.startsWith('data:')) dataLines.push(buffer.slice(5).trimStart());
      flush();
      break;
    }
  }
}

export const getVipPermission = async (): Promise<ApiResponse<VipPermission>> => {
  return apiClient.request<VipPermission>('/analysis-sessions/vip-permission', {
    method: 'GET',
    requireAuth: true,
  });
};

export const getOrCreateAnalysisSession = async (analysisId: string): Promise<ApiResponse<AnalysisSession>> => {
  return apiClient.request<AnalysisSession>(`/analysis-sessions/${encodeURIComponent(analysisId)}`, {
    method: 'POST',
    requireAuth: true,
  });
};

export const getAnalysisSessionHistory = async (
  sessionId: string,
  limit = 30,
  before?: number,
): Promise<ApiResponse<AnalysisSessionHistory>> => {
  const params = new URLSearchParams({ limit: String(limit) });
  if (before !== undefined) params.set('before', String(before));
  return apiClient.request<AnalysisSessionHistory>(
    `/analysis-sessions/${encodeURIComponent(sessionId)}/messages?${params.toString()}`,
    { method: 'GET', requireAuth: true },
  );
};

type AnalysisSessionSseEvent = {
  event: 'status' | 'text_delta' | 'product_recommendation' | 'done' | 'error';
  data: Record<string, unknown>;
};

export type AnalysisSessionAction = 'START_RECOMMENDATION';

function sessionEndpoint(path: string) {
  if (process.env.NODE_ENV === 'development') {
    return `/api/proxy?path=${encodeURIComponent(path.replace(/^\//, ''))}`;
  }
  return `${API_BASE_URL}${path}`;
}

/** 两条 SSE 链路都没走 apiClient，登录失效和 4xx 文案要在这里统一处理。 */
async function describeStreamError(response: Response, fallback: string): Promise<Error> {
  if (response.status === 401) {
    localStorage.removeItem(TOKEN_KEY);
    localStorage.removeItem(REFRESH_TOKEN_KEY);
    window.location.href = '/login';
  }
  const body = await response.text().catch(() => '');
  let message = `${fallback}: ${response.status}`;
  try {
    const parsed = JSON.parse(body) as { message?: string };
    if (parsed?.message) message = parsed.message;
  } catch {
    if (body) message = body;
  }
  return new Error(message);
}

export async function streamAnalysisSession(
  sessionId: string,
  content: string,
  clientRequestId: string,
  onEvent: (event: AnalysisSessionSseEvent) => void,
  action?: AnalysisSessionAction,
): Promise<void> {
  const token = typeof window === 'undefined' ? null : localStorage.getItem(TOKEN_KEY);
  const response = await fetch(sessionEndpoint(`/analysis-sessions/${encodeURIComponent(sessionId)}/messages`), {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
    },
    body: JSON.stringify({
      content,
      clientRequestId,
      ...(action ? { action } : {}),
    }),
  });
  if (!response.ok || !response.body) {
    throw await describeStreamError(response, '追问请求失败');
  }

  const reader = response.body.getReader();
  const decoder = new TextDecoder();
  let buffer = '';
  let eventName = 'message';
  let dataLines: string[] = [];

  const flush = () => {
    if (!dataLines.length) return;
    const raw = dataLines.join('\n');
    try {
      onEvent({ event: eventName as AnalysisSessionSseEvent['event'], data: JSON.parse(raw) });
    } catch {
      console.warn('无法解析追问 SSE 事件', raw);
    }
    eventName = 'message';
    dataLines = [];
  };

  while (true) {
    const { value, done } = await reader.read();
    buffer += decoder.decode(value || new Uint8Array(), { stream: !done });
    const lines = buffer.split(/\r?\n/);
    buffer = lines.pop() || '';
    for (const line of lines) {
      if (!line) {
        flush();
      } else if (line.startsWith('event:')) {
        eventName = line.slice(6).trim();
      } else if (line.startsWith('data:')) {
        dataLines.push(line.slice(5).trimStart());
      }
    }
    if (done) {
      if (buffer) {
        if (buffer.startsWith('data:')) dataLines.push(buffer.slice(5).trimStart());
      }
      flush();
      break;
    }
  }
}

export const analyzeRecommendedProduct = async (
  sessionId: string,
  productId: number,
): Promise<ApiResponse<ProductAnalyzeResponse>> => {
  // 推荐商品同样会触发完整深度分析，必须使用分析专用超时，不能走默认 10 秒客户端。
  return analyzeApiClient.request<ProductAnalyzeResponse>(
    `/analysis-sessions/${encodeURIComponent(sessionId)}/recommendations/${encodeURIComponent(productId)}/analyze`,
    {
      method: 'POST',
      requireAuth: true,
    },
  );
};

// 用户数据相关API
export const getFavoriteIds = async (): Promise<ApiResponse<number[]>> => {
  return apiClient.request<number[]>('/favorite/ids', {
    method: 'GET',
    requireAuth: true,
  });
};

export const getFavoriteList = async (pageNum?: number, pageSize?: number): Promise<ApiResponse<PageResult<FavoriteItem>>> => {
  const params = new URLSearchParams();
  if (pageNum) params.append('pageNum', pageNum.toString());
  if (pageSize) params.append('pageSize', pageSize.toString());
  
  const queryString = params.toString();
  const url = queryString ? `/favorite/list?${queryString}` : '/favorite/list';
  
  return apiClient.request<PageResult<FavoriteItem>>(url, {
    method: 'GET',
    requireAuth: true,
  });
};

export const addFavorite = async (data: AddFavoriteRequest): Promise<ApiResponse<null>> => {
  return apiClient.request<null>('/favorite', {
    method: 'POST',
    body: data,
    requireAuth: true,
  });
};

export const removeFavorite = async (favoriteId: number): Promise<ApiResponse<null>> => {
  return apiClient.request<null>('/favorite/' + favoriteId, {
    method: 'DELETE',
    requireAuth: true,
  });
};

export const getHistoryList = async (pageNum?: number, pageSize?: number): Promise<ApiResponse<PageResult<HistoryItem>>> => {
  const params = new URLSearchParams();
  if (pageNum) params.append('pageNum', pageNum.toString());
  if (pageSize) params.append('pageSize', pageSize.toString());
  
  const queryString = params.toString();
  const url = queryString ? `/history/browse?${queryString}` : '/history/browse';
  
  return apiClient.request<PageResult<HistoryItem>>(url, {
    method: 'GET',
    requireAuth: true,
  });
};

export const removeHistory = async (historyId: number): Promise<ApiResponse<null>> => {
  return apiClient.request<null>('/history/browse/' + historyId, {
    method: 'DELETE',
    requireAuth: true,
  });
};

export const clearAllHistory = async (): Promise<ApiResponse<null>> => {
  return apiClient.request<null>('/history/browse/clear', {
    method: 'DELETE',
    requireAuth: true,
  });
};

export const getAnalysisHistoryList = async (pageNum?: number, pageSize?: number): Promise<ApiResponse<PageResult<AnalysisHistoryItem>>> => {
  const params = new URLSearchParams();
  if (pageNum) params.append('pageNum', pageNum.toString());
  if (pageSize) params.append('pageSize', pageSize.toString());

  const queryString = params.toString();
  const url = queryString ? `/history/analysis?${queryString}` : '/history/analysis';

  return apiClient.request<PageResult<AnalysisHistoryItem>>(url, {
    method: 'GET',
    requireAuth: true,
  });
};

export const getExistingAnalysis = async (analysisId: string): Promise<ApiResponse<ProductAnalyzeResponse>> => {
  return apiClient.request<ProductAnalyzeResponse>(`/history/analysis/${encodeURIComponent(analysisId)}`, {
    method: 'GET',
    requireAuth: true,
  });
};

// 用户信息相关API
export const getProfile = async (): Promise<ApiResponse<UserInfo>> => {
  const response = await apiClient.request<UserInfo>('/user/profile', {
    method: 'GET',
    requireAuth: true,
  });
  if (response.data) {
    response.data = normalizeUserInfo(response.data);
  }
  return response;
};

export const updateProfile = async (data: UpdateProfileRequest): Promise<ApiResponse<UserInfo>> => {
  const response = await apiClient.request<UserInfo>('/user/profile', {
    method: 'PUT',
    body: data,
    requireAuth: true,
  });
  if (response.data) {
    response.data = normalizeUserInfo(response.data);
  }
  return response;
};

export const updatePassword = async (data: UpdatePasswordRequest): Promise<ApiResponse<UpdatePasswordResponse>> => {
  return apiClient.request<UpdatePasswordResponse>('/user/password', {
    method: 'PUT',
    body: data,
    requireAuth: true,
  });
};

export const resetPassword = async (data: ResetPasswordRequest): Promise<ApiResponse<null>> => {
  return apiClient.request<null>('/user/password/reset', {
    method: 'POST',
    body: data,
    requireAuth: false,
  });
};

// 删除账户
export const deleteAccount = async (data: DeleteAccountRequest): Promise<ApiResponse<null>> => {
  return apiClient.request<null>('/user/account', {
    method: 'DELETE',
    body: data,
    requireAuth: true,
  });
};

// 反馈API
export const submitFeedback = async (data: FeedbackRequest): Promise<ApiResponse<null>> => {
  return apiClient.request<null>('/feedback', {
    method: 'POST',
    body: data,
    requireAuth: true,
  });
};

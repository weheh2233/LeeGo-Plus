// API 服务封装
// ============================================

import { apiClient, searchApiClient, analyzeApiClient } from './api-client';
import { API_BASE_URL, TOKEN_KEY } from '@/config/api';
import { 
  LoginRequest, 
  LoginResponse, 
  SendSmsRequest, 
  SendSmsResponse,
  ApiResponse, 
  ProductSearchRequest, 
  ProductSearchResponse, 
  ProductAnalyzeRequest, 
  ProductAnalyzeResponse, 
  PageResult,
  FavoriteItem, 
  AddFavoriteRequest, 
  HistoryItem,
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

// 用户认证相关API
export const login = async (data: LoginRequest): Promise<ApiResponse<LoginResponse>> => {
  return apiClient.request<LoginResponse>('/user/login', {
    method: 'POST',
    body: data,
    requireAuth: false,
  });
};

export const sendSms = async (data: SendSmsRequest): Promise<ApiResponse<SendSmsResponse>> => {
  return apiClient.request<SendSmsResponse>('/user/sms/send', {
    method: 'POST',
    body: data,
    requireAuth: false,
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
): Promise<ApiResponse<AnalysisSessionHistory>> => {
  return apiClient.request<AnalysisSessionHistory>(
    `/analysis-sessions/${encodeURIComponent(sessionId)}/messages?limit=${limit}`,
    { method: 'GET', requireAuth: true },
  );
};

type AnalysisSessionSseEvent = {
  event: 'status' | 'text_delta' | 'done' | 'error';
  data: Record<string, unknown>;
};

function sessionEndpoint(path: string) {
  if (process.env.NODE_ENV === 'development') {
    return `/api/proxy?path=${encodeURIComponent(path.replace(/^\//, ''))}`;
  }
  return `${API_BASE_URL}${path}`;
}

export async function streamAnalysisSession(
  sessionId: string,
  content: string,
  clientRequestId: string,
  onEvent: (event: AnalysisSessionSseEvent) => void,
): Promise<void> {
  const token = typeof window === 'undefined' ? null : localStorage.getItem(TOKEN_KEY);
  const response = await fetch(sessionEndpoint(`/analysis-sessions/${encodeURIComponent(sessionId)}/messages`), {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
    },
    body: JSON.stringify({ content, clientRequestId }),
  });
  if (!response.ok || !response.body) {
    const body = await response.text().catch(() => '');
    throw new Error(body || `追问请求失败: ${response.status}`);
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

// 用户数据相关API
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

// 用户信息相关API
export const getProfile = async (): Promise<ApiResponse<UserInfo>> => {
  return apiClient.request<UserInfo>('/user/profile', {
    method: 'GET',
    requireAuth: true,
  });
};

export const updateProfile = async (data: UpdateProfileRequest): Promise<ApiResponse<UserInfo>> => {
  return apiClient.request<UserInfo>('/user/profile', {
    method: 'PUT',
    body: data,
    requireAuth: true,
  });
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

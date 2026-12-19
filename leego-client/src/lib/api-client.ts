// ============================================
// API 请求封装
// ============================================
import { API_BASE_URL, DEFAULT_TIMEOUT, ANALYZE_TIMEOUT, SEARCH_TIMEOUT, TOKEN_KEY } from '@/config/api';
import { ApiResponse, BusinessErrorCodes } from '@/types/api';
import { toast } from 'sonner';

class ApiClient {
  private baseURL: string;
  private timeout: number;
  private useProxy: boolean;

  constructor(baseURL: string, timeout: number = DEFAULT_TIMEOUT) {
    this.baseURL = baseURL;
    this.timeout = timeout;
    // 开发环境走 Next 代理避免 CORS；生产用相对路径 /api/v1，由 Nginx 同源转发。
    this.useProxy = process.env.NODE_ENV === 'development';
  }

  // 获取 Token
  private getToken(): string | null {
    if (typeof window === 'undefined') return null;
    return localStorage.getItem(TOKEN_KEY);
  }

  // 通用请求方法
  async request<T>(
    endpoint: string,
    options: {
      method?: string;
      body?: any; // 使用any类型以兼容各种请求体类型
      headers?: Record<string, string>;
      requireAuth?: boolean;
      timeout?: number; // 允许覆盖默认超时时间
      signal?: AbortSignal; // 添加signal支持
    } = {}
  ): Promise<ApiResponse<T>> {
    const {
      method = 'GET',
      body,
      headers,
      requireAuth = false,
      timeout = this.timeout, // 使用指定的超时时间或实例的默认超时时间
      signal // 接收外部传入的signal
    } = options;

    const controller = new AbortController();
    const timeoutId = setTimeout(() => controller.abort(), timeout); // 使用指定的超时时间

    // 合并外部signal和内部timeout的signal
    const combinedSignal = signal ? this.combineSignals(signal, controller.signal) : controller.signal;

    try {
      const requestHeaders: Record<string, string> = {
        'Content-Type': 'application/json',
        ...headers,
      };

      // 添加认证 Token
      if (requireAuth) {
        const token = this.getToken();
        if (token) {
          requestHeaders['Authorization'] = `Bearer ${token}`;
        }
      }

      let response: Response;
      if (this.useProxy) {
        // 使用代理路由来避免CORS问题
        const proxyUrl = `/api/proxy?path=${encodeURIComponent(endpoint.replace(/^\//, ''))}`;
        response = await fetch(proxyUrl, {
          method,
          headers: requestHeaders,
          body: body ? JSON.stringify(body) : undefined,
          signal: combinedSignal,
        });
      } else {
        // 直接调用后端API
        response = await fetch(`${this.baseURL}${endpoint}`, {
          method,
          headers: requestHeaders,
          body: body ? JSON.stringify(body) : undefined,
          signal: combinedSignal,
        });
      }

      clearTimeout(timeoutId);

      // 处理 HTTP 错误
      if (!response.ok) {
        if (response.status === 401) {
          // Token 失效，跳转登录
          this.handleUnauthorized();
          throw new Error('Token已过期，请重新登录');
        }
        const rawError = await response.text().catch(() => '');
        let message = `请求失败: ${response.status}`;
        if (rawError) {
          try {
            const parsed = JSON.parse(rawError) as { message?: string; error?: string };
            message = parsed.message || parsed.error || message;
          } catch {
            message = rawError;
          }
        }
        return {
          code: response.status,
          message,
          data: null,
          timestamp: Date.now(),
        } as ApiResponse<T>;
      }

      const result: ApiResponse<T> = await response.json();
      return result;
    } catch (error) {
      clearTimeout(timeoutId);

      if (error instanceof Error) {
        if (error.name === 'AbortError') {
          // 请求被取消，这是一个预期的行为，不应视为错误
          // 根据经验教训，应该静默处理或返回特殊的响应，而不是抛出错误
          console.log('请求已被取消');
          return { code: -1, message: '请求已取消', data: null, timestamp: Date.now() } as ApiResponse<T>;
        }
        throw error;
      }
      throw new Error('网络异常，请检查网络连接');
    }
  }

  // 辅助方法：合并多个AbortSignal
  private combineSignals(...signals: (AbortSignal | undefined)[]): AbortSignal {
    const controller = new AbortController();
    
    const abortHandler = () => {
      controller.abort();
    };
    
    signals.forEach(signal => {
      if (signal && !signal.aborted) {
        signal.addEventListener('abort', abortHandler, { once: true });
      } else {
        controller.abort();
      }
    });
    
    return controller.signal;
  }

  // 搜索专用请求方法
  async searchRequest<T>(
    endpoint: string,
    options: {
      method?: string;
      body?: Record<string, unknown>;
      headers?: Record<string, string>;
      requireAuth?: boolean;
    } = {}
  ): Promise<ApiResponse<T>> {
    return this.request<T>(endpoint, { ...options, timeout: SEARCH_TIMEOUT });
  }

  // 分析专用请求方法
  async analyzeRequest<T>(
    endpoint: string,
    options: {
      method?: string;
      body?: Record<string, unknown>;
      headers?: Record<string, string>;
      requireAuth?: boolean;
    } = {}
  ): Promise<ApiResponse<T>> {
    return this.request<T>(endpoint, { ...options, timeout: ANALYZE_TIMEOUT });
  }

  // 处理 401 Unauthorized
  private handleUnauthorized() {
    if (typeof window !== 'undefined') {
      localStorage.removeItem(TOKEN_KEY);
      localStorage.removeItem('ligou_refresh_token');
      localStorage.removeItem('ligou_user_info');
      toast.error('登录已过期，请重新登录');
      window.location.href = '/login';
    }
  }

  // GET 请求
  async get<T>(endpoint: string, requireAuth = false): Promise<ApiResponse<T>> {
    return this.request<T>(endpoint, { method: 'GET', requireAuth });
  }

  // POST 请求
  async post<T>(
    endpoint: string,
    body: Record<string, unknown>,
    requireAuth = false
  ): Promise<ApiResponse<T>> {
    return this.request<T>(endpoint, { method: 'POST', body, requireAuth });
  }

  // PUT 请求
  async put<T>(
    endpoint: string,
    body: Record<string, unknown>,
    requireAuth = false
  ): Promise<ApiResponse<T>> {
    return this.request<T>(endpoint, { method: 'PUT', body, requireAuth });
  }

  // DELETE 请求
  async delete<T>(endpoint: string, requireAuth = false, body?: Record<string, unknown>): Promise<ApiResponse<T>> {
    return this.request<T>(endpoint, { method: 'DELETE', requireAuth, body });
  }
}

// 创建默认实例，使用默认超时时间
export const apiClient = new ApiClient(API_BASE_URL, DEFAULT_TIMEOUT);

// 创建专门用于搜索的实例
export const searchApiClient = new ApiClient(API_BASE_URL, SEARCH_TIMEOUT);

// 创建专门用于分析的实例
export const analyzeApiClient = new ApiClient(API_BASE_URL, ANALYZE_TIMEOUT);

// 错误处理工具函数
export function handleApiError(error: unknown, defaultMessage = '操作失败'): string {
  if (error instanceof Error) {
    // 业务错误码处理
    const message = error.message;
    const codeMatch = message.match(/code:\s*(\d+)/);
    if (codeMatch) {
      const code = parseInt(codeMatch[1]) as keyof typeof BusinessErrorCodes;
      if (BusinessErrorCodes[code]) {
        return BusinessErrorCodes[code];
      }
    }
    return message || defaultMessage;
  }
  return defaultMessage;
}

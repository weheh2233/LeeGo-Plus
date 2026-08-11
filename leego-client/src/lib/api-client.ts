// ============================================
// API 请求封装
// ============================================
import { API_BASE_URL, REQUEST_TIMEOUT, DEFAULT_TIMEOUT, ANALYZE_TIMEOUT, SEARCH_TIMEOUT, TOKEN_KEY, USER_INFO_KEY } from '@/config/api';
import { ApiResponse, BusinessErrorCodes } from '@/types/api';
import { toast } from 'sonner';

class ApiClient {
  private baseURL: string;
  private timeout: number;
  private mockMode: boolean;
  private useProxy: boolean;

  constructor(baseURL: string, timeout: number = DEFAULT_TIMEOUT) {
    this.baseURL = baseURL;
    this.timeout = timeout;
    // 检查是否启用模拟模式（当后端API不可用时）
    // 根据环境变量决定是否启用模拟模式
    this.mockMode = process.env.NODE_ENV === 'development' && !process.env.NEXT_PUBLIC_USE_REAL_API;
    // 在开发环境中使用代理以解决CORS问题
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
      mockData?: T;
      timeout?: number; // 允许覆盖默认超时时间
      signal?: AbortSignal; // 添加signal支持
    } = {}
  ): Promise<ApiResponse<T>> {
    const {
      method = 'GET',
      body,
      headers,
      requireAuth = false,
      mockData,
      timeout = this.timeout, // 使用指定的超时时间或实例的默认超时时间
      signal // 接收外部传入的signal
    } = options;

    if (this.mockMode) {
      // 如果在模拟模式下，直接返回模拟数据
      return this.getMockResponse<T>(endpoint, method, body);
    }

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
        } else if (response.status >= 500) {
          // 服务器错误
          throw new Error(`服务器错误: ${response.status}`);
        } else {
          // 其他HTTP错误
          throw new Error(`请求失败: ${response.status}`);
        }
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
      mockData?: T;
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
      mockData?: T;
    } = {}
  ): Promise<ApiResponse<T>> {
    return this.request<T>(endpoint, { ...options, timeout: ANALYZE_TIMEOUT });
  }

  // 模拟 API 响应
  private getMockResponse<T>(endpoint: string, method: string, body?: Record<string, unknown>): ApiResponse<T> {
    console.log(`[Mock API] ${method} ${endpoint}`, body);
    
    // 发送验证码
    if (endpoint === '/user/sms/send' && method === 'POST') {
      return {
        code: 200,
        message: '验证码已发送',
        data: { smsCode: '123456' } as T,
        timestamp: Date.now()
      };
    }

    // 用户登录
    if (endpoint === '/user/login' && method === 'POST') {
      const loginBody = body as { account?: string; password?: string, loginType: number };
      return {
        code: 200,
        message: '登录成功',
        data: {
          accessToken: 'mock_access_token_' + Date.now(),
          refreshToken: 'mock_refresh_token_' + Date.now(),
          expiresIn: 7200,
          userInfo: {
            userId: 10001,
            username: loginBody.account || 'zhangsan',
            phone: '138****8000',
            email: 'zhan***@example.com',
            avatarUrl: 'https://cdn.example.com/avatar.jpg',
            role: 0,
            status: 1
          }
        } as T,
        timestamp: Date.now()
      };
    }

    // 商品搜索
    if (endpoint === '/product/search' && method === 'POST') {
      const searchBody = body as { keyword?: string };
      const keyword = searchBody?.keyword || '篮球鞋';
      
      // 根据关键词返回不同商品
      const mockProducts = this.getMockProducts(keyword);
      
      return {
        code: 200,
        message: 'success',
        data: {
          queryId: `q_mock_${Date.now()}`,
          list: mockProducts
        } as T,
        timestamp: Date.now()
      };
    }

    // AI深度分析
    if (endpoint === '/product/analyze/sync' && method === 'POST') {
      const analyzeBody = body as { productId?: number };
      return {
        code: 200,
        message: 'success',
        data: {
          productId: analyzeBody.productId || 0,
          productName: `模拟商品 #${analyzeBody.productId || 0}`,
          brand: "模拟品牌",
          category: "演示商品",
          budget: 300,
          minPrice: 0,
          platforms: [],
          ligouValue: 76,
          ligouLevel: this.getRandomRecommendationLevel(),
          summary: "这是开发环境模拟分析结果，真实分析将在后端评分和证据链路完成后返回。",
          utilityScore: 80,
          marketFitScore: 72,
          marketPerformanceScore: null,
          baseScore: 76,
          priceCoefficient: 1,
          scoreMode: "UM",
          utilityDetails: {
            functionProfessionalism: 82,
            durabilityAndLifespan: 78,
            performanceAndParameters: 80
          },
          marketFitDetails: {
            budgetFit: 75,
            valueForMoney: 70,
            priceCompetitiveness: 71
          },
          marketPerformanceDetails: null,
          usedEvidence: [],
          usedEvidenceIds: [],
          missingEvidence: ["模拟数据缺少真实证据"],
          risks: ["模拟结果仅用于前端联调"],
          alternatives: ["使用真实后端联调后查看完整结果"],
          legalWarning: null,
          culturalHeritage: null,
          zeroCostAlternative: null
        } as T,
        timestamp: Date.now()
      };
    }

    // 收藏列表
    if (endpoint === '/favorite/list' && method === 'GET') {
      const mockFavorites = [
        {
          favoriteId: 1001,
          productId: 10001,
          productName: '李宁 韦德之道10',
          productImage: 'https://img.example.com/wade10.jpg',
          favoritedAt: '2026-03-24 10:00:00'
        },
        {
          favoriteId: 1002,
          productId: 10002,
          productName: '安踏 KT9',
          productImage: 'https://img.example.com/kt9.jpg',
          favoritedAt: '2026-03-23 15:30:00'
        }
      ];
      
      return {
        code: 200,
        message: 'success',
        data: {
          list: mockFavorites,
          total: mockFavorites.length,
          pageNum: 1,
          pageSize: 10,
          totalPages: 1
        } as T,
        timestamp: Date.now()
      };
    }

    // 浏览历史
    if (endpoint === '/history/browse' && method === 'GET') {
      const mockHistory = [
        {
          historyId: 5001,
          userId: 'U10086',
          msg: '篮球鞋',
          viewedAt: '2026-03-24 14:30:00'
        },
        {
          historyId: 5002,
          userId: 'U10086',
          msg: '跑步耳机',
          viewedAt: '2026-03-24 14:25:00'
        }
      ];
      
      return {
        code: 200,
        message: 'success',
        data: {
          list: mockHistory,
          total: mockHistory.length,
          pageNum: 1,
          pageSize: 10,
          totalPages: 1
        } as T,
        timestamp: Date.now()
      };
    }

    // 获取个人信息 - 从 localStorage 返回已保存的用户信息
    if (endpoint === '/user/profile' && method === 'GET') {
      const storedUser = localStorage.getItem(USER_INFO_KEY);
      if (storedUser) {
        try {
          const userData = JSON.parse(storedUser);
          return {
            code: 200,
            message: 'success',
            data: userData as T,
            timestamp: Date.now()
          };
        } catch {
          // 解析失败，返回默认数据
        }
      }
      return {
        code: 200,
        message: 'success',
        data: {
          userId: 10001,
          username: 'zhangsan',
          phone: '138****8000',
          email: 'zhan***@example.com',
          avatarUrl: 'https://cdn.example.com/avatar.jpg',
          role: 0,
          status: 1,
          createdAt: '2026-01-01 00:00:00'
        } as T,
        timestamp: Date.now()
      };
    }

    // 其他接口返回成功
    return {
      code: 200,
      message: 'success',
      data: {} as T,
      timestamp: Date.now()
    };
  }

  // 生成推荐等级
  private getRandomRecommendationLevel(): string {
    const levels = ['极不推荐', '不太推荐', '一般', '推荐购买', '强烈推荐'];
    return levels[Math.floor(Math.random() * levels.length)];
  }

  // 生成分析内容
  private generateMockAnalysis(productName: string): string {
    const recommendations = [
      `${productName}在同类产品中性价比较高，适合您的需求。`,
      `这款${productName}质量可靠，售后服务完善，值得购买。`,
      `虽然价格稍高，但${productName}的品质和耐用性值得投资。`,
      `${productName}在市场上的口碑不错，用户评价较高。`,
      `该产品${productName}有一些需要注意的小问题，但总体来说还是不错的。`
    ];
    return recommendations[Math.floor(Math.random() * recommendations.length)];
  }

  // 生成模拟商品数据 - 模糊搜索
  private getMockProducts(keyword: string) {
    const mockProducts = [
      {
        productId: 10001,
        name: "安踏_KT9 篮球鞋",
        img: "",
        tag: "略超预算",
        platforms: [
          {
            platform: "京东",
            shopName: "安踏京东官方旗舰店",
            price: 999.0
          },
          {
            platform: "天猫",
            shopName: "安踏官方旗舰店",
            price: 949.0
          },
          {
            platform: "拼多多",
            shopName: "安踏官方旗舰店",
            price: 899.0
          },
          {
            platform: "抖音",
            shopName: "安踏官方旗舰店",
            price: 929.0
          }
        ]
      },
      {
        productId: 10002,
        name: "李宁_韦德之道10 篮球鞋",
        img: "",
        tag: "略超预算",
        platforms: [
          {
            platform: "京东",
            shopName: "李宁京东官方旗舰店",
            price: 1299.0
          },
          {
            platform: "天猫",
            shopName: "李宁官方旗舰店",
            price: 1199.0
          },
          {
            platform: "拼多多",
            shopName: "李宁官方旗舰店",
            price: 1099.0
          },
          {
            platform: "抖音",
            shopName: "李宁官方旗舰店",
            price: 1159.0
          }
        ]
      },
      {
        productId: 10003,
        name: "李宁_驭帅14 䨻 篮球鞋",
        img: "",
        tag: "略超预算",
        platforms: [
          {
            platform: "京东",
            shopName: "李宁京东官方旗舰店",
            price: 1199.0
          },
          {
            platform: "天猫",
            shopName: "李宁官方旗舰店",
            price: 1099.0
          },
          {
            platform: "拼多多",
            shopName: "李宁官方旗舰店",
            price: 999.0
          },
          {
            platform: "抖音",
            shopName: "李宁官方旗舰店",
            price: 1059.0
          }
        ]
      },
      {
        productId: 10004,
        name: "特步_騛速 2.0 跑步鞋",
        img: "",
        tag: "符合预算",
        platforms: [
          {
            platform: "京东",
            shopName: "特步京东官方旗舰店",
            price: 399.0
          },
          {
            platform: "天猫",
            shopName: "特步官方旗舰店",
            price: 379.0
          },
          {
            platform: "拼多多",
            shopName: "特步官方旗舰店",
            price: 359.0
          }
        ]
      },
      {
        productId: 10005,
        name: "鸿星尔克_奇弹2.0 跑步鞋",
        img: "",
        tag: "性价比之选",
        platforms: [
          {
            platform: "京东",
            shopName: "鸿星尔克京东官方旗舰店",
            price: 299.0
          },
          {
            platform: "天猫",
            shopName: "鸿星尔克官方旗舰店",
            price: 279.0
          },
          {
            platform: "拼多多",
            shopName: "鸿星尔克官方旗舰店",
            price: 259.0
          }
        ]
      }
    ];

    // 根据关键词筛选结果
    if (keyword && keyword.trim()) {
      const lowerKeyword = keyword.toLowerCase().trim();
      return mockProducts.filter(product => 
        product.name.toLowerCase().includes(lowerKeyword)
      );
    }

    return mockProducts;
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
  async get<T>(endpoint: string, requireAuth = false, mockData?: T): Promise<ApiResponse<T>> {
    return this.request<T>(endpoint, { method: 'GET', requireAuth, mockData });
  }

  // POST 请求
  async post<T>(
    endpoint: string,
    body: Record<string, unknown>,
    requireAuth = false,
    mockData?: T
  ): Promise<ApiResponse<T>> {
    return this.request<T>(endpoint, { method: 'POST', body, requireAuth, mockData });
  }

  // PUT 请求
  async put<T>(
    endpoint: string,
    body: Record<string, unknown>,
    requireAuth = false,
    mockData?: T
  ): Promise<ApiResponse<T>> {
    return this.request<T>(endpoint, { method: 'PUT', body, requireAuth, mockData });
  }

  // DELETE 请求
  async delete<T>(endpoint: string, requireAuth = false, mockData?: T): Promise<ApiResponse<T>> {
    const options = {
      method: 'DELETE' as const,
      requireAuth,
      mockData
    };

    // 如果有请求体，则添加到选项中
    if (mockData) {
      return this.request<T>(endpoint, { ...options, body: mockData });
    }

    return this.request<T>(endpoint, options);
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

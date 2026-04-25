/**
 * 理购(LeeGo) - 智能购物助手 API服务层
 * 与后端API接口进行数据绑定
 */

import { apiClient } from '@/lib/api-client';
import {
  ApiResponse,
  LoginResponse,
  RefreshTokenResponse,
  UserInfo,
} from '@/types/api';
import {
  SearchResponse,
  AnalysisResultItem,
  PaginationParams,
  PageResult
} from '@/types/api-doc-types';

// 类型转换辅助函数
function toRecord<T>(data: T): Record<string, unknown> {
  return data as unknown as Record<string, unknown>;
}

/**
 * 用户中心模块 API 服务
 */
export class UserService {
  /**
   * 用户登录
   * POST /api/v1/user/login
   * @param data 登录请求数据
   * @returns 登录响应
   */
  static async login(data: { loginType: number; account: string; password?: string; smsCode?: string }): Promise<ApiResponse<LoginResponse>> {
    return apiClient.post('/user/login', toRecord(data));
  }

  /**
   * 发送短信验证码
   * POST /api/v1/user/sms/send
   * @param data 验证码请求数据
   * @returns 验证码响应
   */
  static async sendSms(data: { phone: string }): Promise<ApiResponse<{ smsCode: string }>> {
    return apiClient.post('/user/sms/send', toRecord(data));
  }

  /**
   * 刷新Token
   * POST /api/v1/user/refresh
   * @param data 刷新Token请求数据
   * @returns 刷新Token响应
   */
  static async refreshToken(data: { refreshToken: string }): Promise<ApiResponse<RefreshTokenResponse>> {
    return apiClient.post('/user/refresh', toRecord(data));
  }

  /**
   * 用户登出
   * POST /api/v1/user/logout
   * @returns 登出响应
   */
  static async logout(): Promise<ApiResponse<null>> {
    return apiClient.post('/user/logout', {}, true);
  }

  /**
   * 获取个人信息
   * GET /api/v1/user/profile
   * @returns 个人信息响应
   */
  static async getProfile(): Promise<ApiResponse<UserInfo>> {
    return apiClient.get('/user/profile', true);
  }

  /**
   * 修改个人信息
   * PUT /api/v1/user/profile
   * @param data 修改个人信息请求数据
   * @returns 修改个人信息响应
   */
  static async updateProfile(data: { nickname?: string; avatarUrl?: string; gender?: number }): Promise<ApiResponse<UserInfo>> {
    return apiClient.put('/user/profile', toRecord(data), true);
  }

  /**
   * 修改密码
   * PUT /api/v1/user/password
   * @param data 修改密码请求数据
   * @returns 修改密码响应
   */
  static async updatePassword(data: { oldPassword: string; newPassword: string; confirmPassword: string }): Promise<ApiResponse<null>> {
    return apiClient.put('/user/password', toRecord(data), true);
  }

  /**
   * 重置密码
   * POST /api/v1/user/password/reset
   * @param data 重置密码请求数据
   * @returns 重置密码响应
   */
  static async resetPassword(data: { phone: string; smsCode: string; newPassword: string }): Promise<ApiResponse<null>> {
    return apiClient.post('/user/password/reset', toRecord(data));
  }

  /**
   * 绑定手机/邮箱
   * PUT /api/v1/user/bind
   * @param data 绑定账户请求数据
   * @returns 绑定账户响应
   */
  static async bindAccount(data: { type: number; value: string; code: string }): Promise<ApiResponse<null>> {
    return apiClient.put('/user/bind', toRecord(data), true);
  }

  /**
   * 注销账号
   * DELETE /api/v1/user/account
   * @param password 确认密码
   * @returns 注销账号响应
   */
  static async deleteAccount(password: string): Promise<ApiResponse<null>> {
    return apiClient.delete('/user/account', true);
  }
}

/**
 * 商品分析模块 API 服务
 */
export class ProductService {
  /**
   * AI智能商品搜索与推荐
   * POST /api/v1/product/search
   * @param data 搜索请求数据
   * @returns 搜索响应
   */
  static async searchProducts(data: { keyword: string; budget?: number; gender?: string }): Promise<ApiResponse<{ list: any[] }>> {
    // 从本地存储获取用户信息以获取userId
    let userId = '';
    if (typeof window !== 'undefined') {
      const userInfoStr = localStorage.getItem('ligou_user_info');
      if (userInfoStr) {
        try {
          const userInfo = JSON.parse(userInfoStr);
          userId = userInfo.userId?.toString() || '';
        } catch (e) {
          console.error('解析用户信息失败:', e);
        }
      }
    }
    
    const requestData = {
      userId: userId,
      ...data
    };
    
    return apiClient.post('/product/search', toRecord(requestData), true);
  }

  /**
   * AI深度决策分析（非流式）
   * POST /api/v1/product/analyze/sync
   * @param data 分析请求数据
   * @returns 分析响应
   */
  static async analyzeProductSync(data: { budget?: number; gender?: string; list: any[] }): Promise<ApiResponse<any[]>> {
    // 从本地存储获取用户信息以获取userId
    let userId = '';
    if (typeof window !== 'undefined') {
      const userInfoStr = localStorage.getItem('ligou_user_info');
      if (userInfoStr) {
        try {
          const userInfo = JSON.parse(userInfoStr);
          userId = userInfo.userId?.toString() || '';
        } catch (e) {
          console.error('解析用户信息失败:', e);
        }
      }
    }
    
    const requestData = {
      userId: userId,
      ...data
    };
    
    return apiClient.post('/product/analyze/sync', toRecord(requestData), true);
  }
}

/**
 * 用户行为模块 API 服务
 */
export class BehaviorService {
  /**
   * 新增收藏（商品快照存储）
   * POST /api/v1/favorite
   * @param data 收藏请求数据
   * @returns 收藏响应
   */
  static async addFavorite(data: { productId: number; productName: string; productImage: string; userId: string }): Promise<ApiResponse<{ favoriteId: number }>> {
    return apiClient.post('/favorite', toRecord(data), true);
  }

  /**
   * 取消收藏（精准删除）
   * DELETE /api/v1/favorite/{favoriteId}
   * @param favoriteId 收藏ID
   * @returns 取消收藏响应
   */
  static async removeFavorite(favoriteId: number): Promise<ApiResponse<null>> {
    return apiClient.delete(`/favorite/${favoriteId}`, true);
  }

  /**
   * 获取收藏列表（用户隔离查询）
   * GET /api/v1/favorite/list
   * @param params 分页参数
   * @returns 收藏列表响应
   */
  static async getFavoriteList(params?: {
    pageNum?: number;
    pageSize?: number;
  }): Promise<ApiResponse<{ total: number; pageNum: number; pageSize: number; list: any[] }>> {
    const query = params ? 
      `?pageNum=${params.pageNum || 1}&pageSize=${params.pageSize || 10}` : 
      '?pageNum=1&pageSize=10';
    return apiClient.get(`/favorite/list${query}`, true);
  }

  /**
   * 获取浏览历史
   * GET /api/v1/history/browse
   * @param params 分页参数
   * @returns 浏览历史响应
   */
  static async getBrowseHistory(params?: {
    pageNum?: number;
    pageSize?: number;
  }): Promise<ApiResponse<{ total: number; pageNum: number; pageSize: number; list: any[] }>> {
    const query = params ? 
      `?pageNum=${params.pageNum || 1}&pageSize=${params.pageSize || 10}` : 
      '?pageNum=1&pageSize=10';
    return apiClient.get(`/history/browse${query}`, true);
  }

  /**
   * 清除浏览历史（通过ID删除）
   * DELETE /api/v1/history/browse/{historyId}
   * @param historyId 历史ID
   * @returns 删除响应
   */
  static async removeHistory(historyId: number): Promise<ApiResponse<null>> {
    return apiClient.delete(`/history/browse/${historyId}`, true);
  }

  /**
   * 用户反馈提交
   * POST /api/v1/feedback
   * @param data 反馈请求数据
   * @returns 反馈提交响应
   */
  static async submitFeedback(data: { productId: number; feedbackType: number; content: string }): Promise<ApiResponse<null>> {
    return apiClient.post('/feedback', toRecord(data), true);
  }
}

/**
 * 统一API服务管理类
 */
export class ApiService {
  static readonly User = UserService;
  static readonly Product = ProductService;
  static readonly Behavior = BehaviorService;
}
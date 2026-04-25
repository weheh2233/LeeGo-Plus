/**
 * 理购(LeeGo) - 智能购物助手 示例组件
 * 演示严格按照接口文档实现的前后端数据绑定
 */

import React, { useState, useEffect } from 'react';
import { ApiService } from '@/services/ApiService';
import { ApiResponse, SearchResponse } from '@/types/api-doc-types';

// 定义登录响应接口
interface LoginResponse {
  accessToken: string;
  refreshToken: string;
  userInfo: {
    userId: number;
    [key: string]: any;
  };
}

// 定义平台价格接口
interface PlatformPrice {
  platform: string;
  shopName: string;
  price: number | string;
}

// 定义商品接口
interface Product {
  name: string;
  img?: string;
  tag?: string;
  platforms?: PlatformPrice[];
  [key: string]: any;
}

const LeeGoDocExampleComponent: React.FC = () => {
  // 用户登录状态
  const [isLoggedIn, setIsLoggedIn] = useState<boolean>(false);
  const [userId, setUserId] = useState<string>('');
  
  // 搜索状态
  const [searchKeyword, setSearchKeyword] = useState<string>('');
  const [searchBudget, setSearchBudget] = useState<number | undefined>(undefined);
  const [searchGender, setSearchGender] = useState<string>('unisex');
  const [searchResults, setSearchResults] = useState<Product[]>([]);
  const [isLoading, setIsLoading] = useState<boolean>(false);
  const [error, setError] = useState<string | null>(null);
  
  // 登录表单状态
  const [loginForm, setLoginForm] = useState({
    loginType: 1, // 1-密码登录，2-验证码登录
    account: '',
    password: '',
    smsCode: ''
  });

  /**
   * 用户登录处理
   */
  const handleLogin = async (e: React.FormEvent) => {
    e.preventDefault();
    setIsLoading(true);
    setError(null);
    
    try {
      // 根据登录类型构建请求数据
      const loginData: { loginType: number; account: string; password?: string; smsCode?: string } = {
        loginType: loginForm.loginType,
        account: loginForm.account
      };
      
      if (loginForm.loginType === 1) {
        loginData.password = loginForm.password;
      } else {
        loginData.smsCode = loginForm.smsCode;
      }
      
      const response: ApiResponse<LoginResponse> = 
        await ApiService.User.login(loginData);
      
      if (response.code === 200 && response.data) {
        setIsLoggedIn(true);
        setUserId(response.data.userInfo.userId.toString());
        // 存储token到localStorage
        localStorage.setItem('ligou_access_token', response.data.accessToken);
        localStorage.setItem('ligou_refresh_token', response.data.refreshToken);
        localStorage.setItem('ligou_user_info', JSON.stringify(response.data.userInfo));
      } else {
        setError(response.message || '登录失败');
      }
    } catch (err) {
      setError('登录请求失败');
      console.error('登录失败:', err);
    } finally {
      setIsLoading(false);
    }
  };

  /**
   * 发送短信验证码
   */
  const handleSendSms = async () => {
    if (!loginForm.account) {
      setError('请输入手机号');
      return;
    }

    setIsLoading(true);
    setError(null);

    try {
      const response = await ApiService.User.sendSms({ phone: loginForm.account });
      
      if (response.code === 200) {
        alert(`验证码已发送: ${response.data.smsCode}`);
      } else {
        setError(response.message || '发送验证码失败');
      }
    } catch (err) {
      setError('发送验证码请求失败');
      console.error('发送验证码失败:', err);
    } finally {
      setIsLoading(false);
    }
  };

  /**
   * 商品搜索处理
   */
  const handleSearch = async () => {
    if (!searchKeyword.trim()) {
      setError('请输入搜索关键词');
      return;
    }

    setIsLoading(true);
    setError(null);

    try {
      const searchRequest = {
        userId,
        keyword: searchKeyword,
        budget: searchBudget,
        gender: searchGender
      };
      
      const response: ApiResponse<SearchResponse> = 
        await ApiService.Product.searchProducts(searchRequest);

      if (response.code === 200) {
        setSearchResults(response.data.list || []);
      } else {
        setError(response.message || '搜索失败');
      }
    } catch (err) {
      setError('网络错误，请稍后重试');
      console.error('搜索失败:', err);
    } finally {
      setIsLoading(false);
    }
  };

  /**
   * 添加到收藏
   */
  const handleAddToFavorite = async (product: Product) => {
    try {
      const result = await ApiService.Behavior.addFavorite({
        productId: 1, // 实际应用中应该使用真实的productId
        productName: product.name,
        productImage: product.img || '',
        userId
      });
      
      if (result.code === 200) {
        alert('已添加到收藏');
      } else {
        alert(result.message || '添加收藏失败');
      }
    } catch (err) {
      alert('网络错误，添加收藏失败');
      console.error('添加收藏失败:', err);
    }
  };

  /**
   * 退出登录
   */
  const handleLogout = async () => {
    try {
      await ApiService.User.logout();
      setIsLoggedIn(false);
      setUserId('');
      // 清除本地存储
      localStorage.removeItem('ligou_access_token');
      localStorage.removeItem('ligou_refresh_token');
      localStorage.removeItem('ligou_user_info');
    } catch (err) {
      console.error('登出失败:', err);
    }
  };

  // 渲染登录表单
  if (!isLoggedIn) {
    return (
      <div className="auth-container">
        <h2>理购 - 智能购物助手</h2>
        <form onSubmit={handleLogin} className="login-form">
          <div className="form-group">
            <label>登录类型:</label>
            <div>
              <label>
                <input
                  type="radio"
                  checked={loginForm.loginType === 1}
                  onChange={() => setLoginForm({...loginForm, loginType: 1})}
                /> 密码登录
              </label>
              <label style={{ marginLeft: '20px' }}>
                <input
                  type="radio"
                  checked={loginForm.loginType === 2}
                  onChange={() => setLoginForm({...loginForm, loginType: 2})}
                /> 验证码登录
              </label>
            </div>
          </div>
          
          <div className="form-group">
            <label htmlFor="account">账号/手机号:</label>
            <input
              id="account"
              type="text"
              value={loginForm.account}
              onChange={(e) => setLoginForm({...loginForm, account: e.target.value})}
              placeholder="请输入账号/手机号"
              required
            />
          </div>
          
          {loginForm.loginType === 1 ? (
            <div className="form-group">
              <label htmlFor="password">密码:</label>
              <input
                id="password"
                type="password"
                value={loginForm.password}
                onChange={(e) => setLoginForm({...loginForm, password: e.target.value})}
                placeholder="请输入密码"
                required
              />
            </div>
          ) : (
            <div className="form-group">
              <label htmlFor="smsCode">验证码:</label>
              <div style={{ display: 'flex', gap: '10px' }}>
                <input
                  id="smsCode"
                  type="text"
                  value={loginForm.smsCode}
                  onChange={(e) => setLoginForm({...loginForm, smsCode: e.target.value})}
                  placeholder="请输入验证码"
                  required
                />
                <button 
                  type="button" 
                  onClick={handleSendSms} 
                  disabled={isLoading}
                >
                  发送验证码
                </button>
              </div>
            </div>
          )}
          
          <button type="submit" disabled={isLoading} className="login-btn">
            {isLoading ? '登录中...' : '登录'}
          </button>
        </form>
        
        {error && <div className="error-message">{error}</div>}
      </div>
    );
  }

  // 主界面
  return (
    <div className="main-container">
      <header className="app-header">
        <h1>理购 - 智能购物助手</h1>
        <div className="user-actions">
          <span>欢迎, 用户ID: {userId}</span>
          <button onClick={handleLogout} className="logout-btn">退出</button>
        </div>
      </header>
      
      <main className="main-content">
        {/* 搜索区域 */}
        <section className="search-section">
          <div className="search-controls">
            <div className="search-input-group">
              <input
                type="text"
                value={searchKeyword}
                onChange={(e) => setSearchKeyword(e.target.value)}
                placeholder="请输入商品关键词，如：篮球鞋、护肤品等"
              />
              <button 
                onClick={handleSearch} 
                disabled={isLoading}
                className="search-btn"
              >
                {isLoading ? '搜索中...' : 'AI智能搜索'}
              </button>
            </div>
            
            <div className="search-filters">
              <div className="filter-item">
                <label>预算:</label>
                <input
                  type="number"
                  value={searchBudget || ''}
                  onChange={(e) => setSearchBudget(e.target.value ? Number(e.target.value) : undefined)}
                  placeholder="可选"
                />
              </div>
              
              <div className="filter-item">
                <label>性别偏好:</label>
                <select
                  value={searchGender}
                  onChange={(e) => setSearchGender(e.target.value)}
                >
                  <option value="male">男性</option>
                  <option value="female">女性</option>
                  <option value="unisex">通用</option>
                </select>
              </div>
            </div>
          </div>
          
          {error && <div className="error-message">{error}</div>}
        </section>
        
        {/* 搜索结果 */}
        {searchResults.length > 0 && (
          <section className="results-section">
            <h3>搜索结果 ({searchResults.length})</h3>
            
            <div className="results-grid">
              {searchResults.map((product, index) => (
                <div key={index} className="product-card">
                  {product.img && (
                    <img src={product.img} alt={product.name} className="product-image" />
                  )}
                  
                  <div className="product-info">
                    <h4>{product.name}</h4>
                    {product.tag && <span className="product-tag">{product.tag}</span>}
                    
                    <div className="prices-section">
                      <h5>各平台价格:</h5>
                      {product.platforms && product.platforms.map((price: any, idx: number) => (
                        <div key={idx} className="price-item">
                          <span className="platform">{price.platform}</span>
                          <span className="shop-name">{price.shopName}</span>
                          <span className="price">¥{price.price}</span>
                        </div>
                      ))}
                    </div>
                    
                    <button 
                      onClick={() => handleAddToFavorite(product)}
                      className="favorite-btn"
                    >
                      添加收藏
                    </button>
                  </div>
                </div>
              ))}
            </div>
          </section>
        )}
      </main>
    </div>
  );
};

export default LeeGoDocExampleComponent;
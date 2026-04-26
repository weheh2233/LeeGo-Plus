/**
 * 理购(LeeGo) - 智能购物助手 示例组件
 * 演示前后端数据绑定的实现
 */

import React, { useState } from 'react';
import { searchProducts, addFavorite, login as loginApi, logout } from '@/lib/api';

const LeeGoExampleComponent: React.FC = () => {
  // 用户登录状态
  const [isLoggedIn, setIsLoggedIn] = useState<boolean>(false);
  const [userId, setUserId] = useState<string>('');
  
  // 搜索状态
  const [searchKeyword, setSearchKeyword] = useState<string>('');
  const [searchResults, setSearchResults] = useState<any[]>([]);
  const [isLoading, setIsLoading] = useState<boolean>(false);
  const [error, setError] = useState<string | null>(null);
  const [message, setMessage] = useState<string>(''); // 添加message状态
  const [inputText, setInputText] = useState<string>(''); // 添加inputText状态
  
  // 登录表单状态
  const [loginForm, setLoginForm] = useState({
    account: '',
    password: ''
  });

  /**
   * 用户登录处理
   */
  const handleLogin = async (e: React.FormEvent) => {
    e.preventDefault();
    setIsLoading(true);
    setError(null);
    
    try {
      // 使用实际的login API函数
      const response = await loginApi({
        loginType: 2,
        account: loginForm.account,
        password: loginForm.password,
      });
      
      if (response.code === 0 && response.data) { // 假设成功码是0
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
   * 商品搜索处理
   */
  const handleSearch = async () => {
    setIsLoading(true); // 修复：使用正确的状态设置函数名
    try {
      // 使用实际的API函数而不是ApiService
      const response = await searchProducts({
        userId: '123',
        keyword: searchKeyword, // 修复：使用正确的状态变量名
      });

      // 修复数据访问路径
      setSearchResults(response.data.list || []);
    } catch (err) {
      setError(err instanceof Error ? err.message : '搜索失败');
    } finally {
      setIsLoading(false);
    }
  };

  /**
   * 添加到收藏
   */
  const handleAddToFavorite = async (product: any) => {
    try {
      // 使用实际的API函数而不是ApiService
      const result = await addFavorite({
        productId: product.productId,
        productName: product.name,
        productImage: product.image,
        productPrice: product.price || 99.99,
        productPlatforms: product.platforms || [{
          platform: "默认平台",
          shopName: "默认店铺",
          price: product.price || 99.99
        }],
        userId: '123'  // 添加缺失的userId参数
      });
      
      if (result.code === 0) { // 假设成功码是0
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
      // 使用实际的logout API函数
      await logout();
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

  /**
   * 测试API调用
   */
  const handleApiTest = async () => {
    setIsLoading(true);
    setError(null);
    
    try {
      // 测试API调用
      const response = await fetch('/api/test', { method: 'GET' });
      
      if (!response.ok) {
        throw new Error(`API请求失败: ${response.status}`);
      }
      
      const data = await response.json();
      setMessage(data.message || 'API测试成功');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'API请求失败');
    } finally {
      setIsLoading(false);
    }
  };

  /**
   * 提交表单
   */
  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    setIsLoading(true);

    try {
      // 发送POST请求
      const response = await fetch('/api/submit', {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({ message: inputText }),
      });

      if (!response.ok) {
        throw new Error(`请求失败: ${response.status}`);
      }

      const result = await response.json();
      setMessage(result.message || '提交成功');
    } catch (err) {
      setError(err instanceof Error ? err.message : '提交失败');
    } finally {
      setIsLoading(false);
    }
  };

  // 渲染登录表单
  if (!isLoggedIn) {
    return (
      <div className="auth-container">
        <h2>理购 - 智能购物助手</h2>
        <form onSubmit={handleLogin} className="login-form">
          <div className="form-group">
            <label htmlFor="account">账号:</label>
            <input
              id="account"
              type="text"
              value={loginForm.account}
              onChange={(e) => setLoginForm({...loginForm, account: e.target.value})}
              placeholder="请输入账号/手机号/邮箱"
              required
            />
          </div>
          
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
          <div className="search-form">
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
          
          {error && <div className="error-message">{error}</div>}
        </section>
        
        {/* 表单提交测试 */}
        <section className="test-section">
          <h3>测试表单</h3>
          <form onSubmit={handleSubmit}>
            <input
              type="text"
              value={inputText}
              onChange={(e) => setInputText(e.target.value)}
              placeholder="输入测试文本"
            />
            <button type="submit" disabled={isLoading}>提交</button>
          </form>
          <button onClick={handleApiTest} disabled={isLoading}>测试API</button>
          {message && <div className="message">{message}</div>}
        </section>
        
        {/* 搜索结果 */}
        {searchResults.length > 0 && (
          <section className="results-section">
            <h3>搜索结果 ({searchResults.length})</h3>
            
            <div className="results-grid">
              {searchResults.map((product, index) => (
                <div key={index} className="product-card">
                  {product.image && (
                    <img src={product.image} alt={product.name} className="product-image" />
                  )}
                  
                  <div className="product-info">
                    <h4>{product.name}</h4>
                    
                    <div className="prices-section">
                      <h5>各平台价格:</h5>
                      {product.prices && product.prices.map((price: any, idx: number) => (
                        <div key={idx} className="price-item">
                          <span className="platform">{price.platform}</span>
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

export default LeeGoExampleComponent;
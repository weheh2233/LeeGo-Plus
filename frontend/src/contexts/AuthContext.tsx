'use client';

import { createContext, useContext, useState, useEffect, useCallback } from 'react';
import { useRouter } from 'next/navigation';
import { toast } from 'sonner';
import { 
  LoginRequest, 
  UserInfo, 
} from '@/types/api';
import { login, getProfile, refreshToken, logout } from '@/lib/api';
import { TOKEN_KEY, REFRESH_TOKEN_KEY, USER_INFO_KEY } from '@/config/api';

interface AuthContextType {
  user: UserInfo | null;
  isAuthenticated: boolean;
  isLoading: boolean;
  login: (account: string, password: string, loginType?: number) => Promise<void>;
  logout: () => Promise<void>;
  updateUser: (user: UserInfo) => void;
  checkAuth: () => Promise<void>;
  refreshAccessToken: () => Promise<boolean>; // 添加刷新token的方法
}

const AuthContext = createContext<AuthContextType | undefined>(undefined);

export function AuthProvider({ children }: { children: React.ReactNode }) {
  const [user, setUser] = useState<UserInfo | null>(null);
  const [isLoading, setIsLoading] = useState(true);
  const router = useRouter();

  // 清除登录状态
  const clearAuth = () => {
    localStorage.removeItem(TOKEN_KEY);
    localStorage.removeItem(REFRESH_TOKEN_KEY);
    localStorage.removeItem(USER_INFO_KEY);
    setUser(null);
  };

  // 刷新访问令牌
  const refreshAccessToken = async (): Promise<boolean> => {
    const refresh = localStorage.getItem(REFRESH_TOKEN_KEY);
    if (!refresh || refresh.trim() === '') {
      console.error('没有可用的刷新令牌');
      return false;
    }

    try {
      const refreshResponse = await refreshToken({ refreshToken: refresh });
      if ((refreshResponse.code === 0 || refreshResponse.code === 200) && refreshResponse.data) {
        localStorage.setItem(TOKEN_KEY, refreshResponse.data.accessToken);
        localStorage.setItem(REFRESH_TOKEN_KEY, refreshResponse.data.refreshToken);
        
        // 获取最新的用户信息
        const profileResponse = await getProfile();
        if (profileResponse.code === 0 || profileResponse.code === 200) {
          setUser(profileResponse.data);
          localStorage.setItem(USER_INFO_KEY, JSON.stringify(profileResponse.data));
          return true;
        } else {
          console.error('刷新令牌后获取用户信息失败:', profileResponse.message);
          return false;
        }
      } else {
        console.error('刷新令牌失败:', refreshResponse.message);
        return false;
      }
    } catch (error) {
      console.error('刷新令牌时发生错误:', error);
      return false;
    }
  };

  // 初始化时检查登录状态
  const checkAuth = useCallback(async () => {
    const token = localStorage.getItem(TOKEN_KEY);
    const storedUser = localStorage.getItem(USER_INFO_KEY);

    // 检查token是否存在且非空
    if (token && token.trim() !== '' && storedUser) {
      try {
        // 尝试获取最新用户信息
        const response = await getProfile();
        if (response.code === 0 || response.code === 200) {
          setUser(response.data);
          localStorage.setItem(USER_INFO_KEY, JSON.stringify(response.data));
        } else {
          console.log('获取用户信息失败，尝试刷新令牌:', response.message);
          // Token失效，尝试刷新
          const refresh = localStorage.getItem(REFRESH_TOKEN_KEY);
          if (refresh && refresh.trim() !== '') {
            const refreshResponse = await refreshToken({ refreshToken: refresh });
            if ((refreshResponse.code === 0 || refreshResponse.code === 200) && refreshResponse.data) {
              localStorage.setItem(TOKEN_KEY, refreshResponse.data.accessToken);
              localStorage.setItem(REFRESH_TOKEN_KEY, refreshResponse.data.refreshToken);
              const profileResponse = await getProfile();
              if (profileResponse.code === 0 || profileResponse.code === 200) {
                setUser(profileResponse.data);
                localStorage.setItem(USER_INFO_KEY, JSON.stringify(profileResponse.data));
              } else {
                console.error('刷新令牌后获取用户信息仍失败:', profileResponse.message);
                // 获取用户信息失败，清除认证状态
                clearAuth();
              }
            } else {
              console.error('刷新令牌失败:', refreshResponse.message);
              // 刷新失败，清除登录状态
              clearAuth();
            }
          } else {
            console.error('没有可用的刷新令牌');
            clearAuth();
          }
        }
      } catch (error) {
        console.error('认证检查失败:', error);
        // 如果是网络错误或其他非认证错误，可以考虑保留当前状态一段时间
        if (error instanceof Error && error.message.includes('Token已过期')) {
          // 确实是认证问题，清除登录状态
          clearAuth();
        } else {
          // 其他错误（如网络问题），暂时保留状态
          console.warn('非认证错误，保留当前登录状态');
          setIsLoading(false);
          return;
        }
      }
    } else {
      console.log('没有找到有效的token或用户信息，清除认证状态');
      clearAuth();
    }
    setIsLoading(false);
  }, []);

  // 登录
  const handleLogin = async (loginData: LoginRequest) => {
    try {
      // 调用API进行登录
      const response = await login(loginData);
      // 修改成功码判断，兼容常见的成功状态码
      if (response.code === 0 || response.code === 200) {
        const { accessToken, refreshToken: rt, userInfo } = response.data;
        localStorage.setItem(TOKEN_KEY, accessToken);
        localStorage.setItem(REFRESH_TOKEN_KEY, rt);
        localStorage.setItem(USER_INFO_KEY, JSON.stringify(userInfo));
        setUser(userInfo);
        toast.success('登录成功');
        router.push('/'); // 跳转到首页
      } else {
        throw new Error(response.message || '登录失败');
      }
    } catch (error) {
      console.error('登录失败:', error);
      toast.error('登录失败，请重试');
      throw error;
    }
  };

  const authLogin = async (account: string, password: string, loginType: number = 1) => {
    // 测试模式
    if (password === 'test_token_123456') {
      const testUser: UserInfo = {
        userId: 1,
        username: account || 'test_user',
        phone: account || '13800138000',
        email: 'test@example.com',
        avatarUrl: '',
        createdAt: new Date().toISOString(),
      };
      localStorage.setItem(TOKEN_KEY, 'test_token_123456');
      localStorage.setItem(REFRESH_TOKEN_KEY, 'test_refresh_token');
      localStorage.setItem(USER_INFO_KEY, JSON.stringify(testUser));
      setUser(testUser);
      toast.success('测试登录成功');
      return;
    }

    // 根据登录类型构建请求数据
    const loginData: { loginType: number; account: string; password?: string; smsCode?: string } = {
      loginType,
      account
    };
    
    if (loginType === 1) {
      loginData.password = password;
    } else if (loginType === 2) {
      loginData.smsCode = password; // 在验证码登录情况下，password参数实际上是验证码
    }

    await handleLogin(loginData);
  };

  // 登出
  const authLogout = async () => {
    try {
      await logout();
    } catch {
      // 即使API失败也清除本地状态
    }
    clearAuth();
    toast.success('已退出登录');
  };

  // 更新用户信息
  const updateUser = (updatedUser: UserInfo) => {
    setUser(updatedUser);
    localStorage.setItem(USER_INFO_KEY, JSON.stringify(updatedUser));
  };

  useEffect(() => {
    checkAuth();
  }, [checkAuth]);

  return (
    <AuthContext.Provider
      value={{
        user,
        isAuthenticated: !!user,
        isLoading,
        login: authLogin,
        logout: authLogout,
        updateUser,
        checkAuth,
        refreshAccessToken,
      }}
    >
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth() {
  const context = useContext(AuthContext);
  if (context === undefined) {
    throw new Error('useAuth must be used within an AuthProvider');
  }
  return context;
}
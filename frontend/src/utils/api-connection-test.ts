/**
 * API连接测试脚本
 * 用于验证前端能否成功调用后端API
 */

async function testApiConnection() {
  console.log('开始测试API连接...');

  // 测试基本连接
  try {
    console.log('1. 测试基础连接...');
    
    // 测试登录API连接
    console.log('2. 测试登录API端点可达性...');
    
    // 尝试发送一个格式正确的登录请求（预期会返回认证错误，但HTTP连接应该成功）
    const testLoginData = {
      loginType: 1,
      account: 'test',
      password: 'test'
    };
    
    const response = await fetch('http://localhost:8080/api/v1/user/login', {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
      },
      body: JSON.stringify(testLoginData)
    });
    
    console.log(`登录API响应状态: ${response.status}`);
    console.log('登录API连接成功！后端服务正在运行。');
    
    // 尝试获取响应内容（不抛出错误）
    try {
      const responseData = await response.json();
      console.log('API响应示例:', responseData);
    } catch (e) {
      console.log('无法解析响应JSON，但连接成功');
    }
  } catch (error) {
    console.error('API连接失败:', error);
    console.log('请确保后端服务正在 http://localhost:8080 上运行');
  }
  
  console.log('API连接测试完成');
}

// 在浏览器环境中运行测试
if (typeof window !== 'undefined') {
  // 延迟执行以确保页面完全加载
  setTimeout(testApiConnection, 1000);
}
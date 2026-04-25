/**
 * 理购(LeeGo) - 智能购物助手 API测试文件
 * 用于验证前后端数据绑定是否正常工作
 */

import { ApiService } from '@/services/ApiService';

// 模拟浏览器环境下的测试
if (typeof window !== 'undefined') {
  // 测试API连接
  console.log('开始测试API连接...');
  
  // 测试商品搜索功能
  const testProductSearch = async () => {
    console.log('测试商品搜索功能...');
    
    try {
      const searchRequest = {
        userId: 'test_user',
        keyword: '测试商品',
        budget: 100,
        gender: 'unisex'
      };
      
      const response = await ApiService.Product.searchProducts(searchRequest);
      console.log('商品搜索响应:', response);
      
      if (response.code === 200) {
        console.log('✅ 商品搜索API连接正常');
      } else {
        console.log('❌ 商品搜索API响应错误:', response.message);
      }
    } catch (error) {
      console.log('❌ 商品搜索API请求失败:', error);
    }
  };
  
  // 测试用户登录功能（如果已登录，可测试获取用户信息）
  const testUserProfile = async () => {
    console.log('测试获取用户信息功能...');
    
    try {
      const response = await ApiService.User.getProfile();
      console.log('用户信息响应:', response);
      
      if (response.code === 200) {
        console.log('✅ 用户信息API连接正常');
      } else {
        console.log('⚠️  用户信息API响应错误:', response.message);
        console.log('   提示: 此错误可能是由于未登录导致的，这是正常现象');
      }
    } catch (error) {
      console.log('⚠️  用户信息API请求失败:', error);
      console.log('   提示: 此错误可能是由于未登录导致的，这是正常现象');
    }
  };
  
  // 运行测试
  testProductSearch();
  testUserProfile();
  
  console.log('API测试完成，请检查控制台输出');
} else {
  console.log('此测试需要在浏览器环境中运行');
}
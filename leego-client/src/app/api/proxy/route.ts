import { NextRequest } from 'next/server';

// 后端API基础URL - 容器内使用服务名，本地开发使用 localhost
const BACKEND_API_BASE_URL = process.env.INTERNAL_API_BASE_URL || 'http://localhost:8080';
const API_PREFIX = '/api/v1';

export async function GET(request: NextRequest) {
  try {
    // 从请求URL中提取API路径
    const { searchParams } = new URL(request.url);
    const apiPath = searchParams.get('path');
    
    if (!apiPath) {
      return Response.json({ error: 'API path is required' }, { status: 400 });
    }
    
    // 构建后端API URL
    const backendUrl = `${BACKEND_API_BASE_URL}${API_PREFIX}/${apiPath}`;
    
    // 提取认证token
    const authHeader = request.headers.get('authorization');
    
    // 转发请求到后端
    const response = await fetch(backendUrl, {
      method: 'GET',
      headers: {
        'Content-Type': 'application/json',
        ...(authHeader && { 'Authorization': authHeader })
      },
    });
    
    if (!response.ok) {
      const errorData = await response.text();
      throw new Error(`Backend error: ${response.status} - ${errorData}`);
    }

    if (response.headers.get('content-type')?.includes('text/event-stream')) {
      return new Response(response.body, {
        status: response.status,
        headers: {
          'Content-Type': 'text/event-stream',
          'Cache-Control': 'no-cache',
          Connection: 'keep-alive',
        },
      });
    }
    
    const data = await response.json();
    
    return Response.json(data);
  } catch (error: any) {
    console.error('API proxy GET error:', error);
    return Response.json(
      { error: error.message || 'Failed to fetch data from backend' }, 
      { status: 500 }
    );
  }
}

export async function POST(request: NextRequest) {
  try {
    // 从请求URL中提取API路径
    const { searchParams } = new URL(request.url);
    const apiPath = searchParams.get('path');
    
    if (!apiPath) {
      return Response.json({ error: 'API path is required' }, { status: 400 });
    }
    
    // 会话创建接口允许空请求体，不能强制调用 request.json()
    const rawBody = await request.text();
    const body = rawBody.trim() ? JSON.parse(rawBody) : undefined;
    
    // 构建后端API URL
    const backendUrl = `${BACKEND_API_BASE_URL}${API_PREFIX}/${apiPath}`;
    
    // 提取认证token
    const authHeader = request.headers.get('authorization');
    
    // 转发请求到后端
    const response = await fetch(backendUrl, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        ...(authHeader && { 'Authorization': authHeader })
      },
      ...(body === undefined ? {} : { body: JSON.stringify(body) }),
    });
    
    if (!response.ok) {
      const errorData = await response.text();
      throw new Error(`Backend error: ${response.status} - ${errorData}`);
    }

    if (response.headers.get('content-type')?.includes('text/event-stream')) {
      return new Response(response.body, {
        status: response.status,
        headers: {
          'Content-Type': 'text/event-stream',
          'Cache-Control': 'no-cache',
          Connection: 'keep-alive',
        },
      });
    }
    
    const data = await response.json();
    
    return Response.json(data);
  } catch (error: any) {
    console.error('API proxy POST error:', error);
    return Response.json(
      { error: error.message || 'Failed to send data to backend' }, 
      { status: 500 }
    );
  }
}

export async function PUT(request: NextRequest) {
  try {
    // 从请求URL中提取API路径
    const { searchParams } = new URL(request.url);
    const apiPath = searchParams.get('path');
    
    if (!apiPath) {
      return Response.json({ error: 'API path is required' }, { status: 400 });
    }
    
    // 从请求体中获取数据
    const body = await request.json();
    
    // 构建后端API URL
    const backendUrl = `${BACKEND_API_BASE_URL}${API_PREFIX}/${apiPath}`;
    
    // 提取认证token
    const authHeader = request.headers.get('authorization');
    
    // 转发请求到后端
    const response = await fetch(backendUrl, {
      method: 'PUT',
      headers: {
        'Content-Type': 'application/json',
        ...(authHeader && { 'Authorization': authHeader })
      },
      body: JSON.stringify(body),
    });
    
    if (!response.ok) {
      const errorData = await response.text();
      throw new Error(`Backend error: ${response.status} - ${errorData}`);
    }
    
    const data = await response.json();
    
    return Response.json(data);
  } catch (error: any) {
    console.error('API proxy PUT error:', error);
    return Response.json(
      { error: error.message || 'Failed to update data on backend' }, 
      { status: 500 }
    );
  }
}

export async function DELETE(request: NextRequest) {
  try {
    // 从请求URL中提取API路径
    const { searchParams } = new URL(request.url);
    const apiPath = searchParams.get('path');
    
    if (!apiPath) {
      return Response.json({ error: 'API path is required' }, { status: 400 });
    }
    
    // 构建后端API URL
    const backendUrl = `${BACKEND_API_BASE_URL}${API_PREFIX}/${apiPath}`;
    
    // 提取认证token
    const authHeader = request.headers.get('authorization');
    
    // 转发请求到后端
    const response = await fetch(backendUrl, {
      method: 'DELETE',
      headers: {
        'Content-Type': 'application/json',
        ...(authHeader && { 'Authorization': authHeader })
      },
    });
    
    if (!response.ok) {
      const errorData = await response.text();
      throw new Error(`Backend error: ${response.status} - ${errorData}`);
    }
    
    const data = await response.json();
    
    return Response.json(data);
  } catch (error: any) {
    console.error('API proxy DELETE error:', error);
    return Response.json(
      { error: error.message || 'Failed to delete data on backend' }, 
      { status: 500 }
    );
  }
}

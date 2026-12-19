import { NextRequest } from 'next/server';

// 后端API基础URL - 容器内使用服务名，本地开发使用 localhost
const BACKEND_API_BASE_URL = process.env.INTERNAL_API_BASE_URL || 'http://localhost:8080';
const API_PREFIX = '/api/v1';

/**
 * 只允许 /api/v1 下的普通路径。path 来自查询串，
 * 不拦住 "../" 就能拼出 /api/v1/../chat 这种跨前缀访问。
 */
function resolveBackendUrl(request: NextRequest): string | null {
  const apiPath = new URL(request.url).searchParams.get('path');
  if (!apiPath) {
    return null;
  }
  // 路径部分只允许普通字符，查询串原样保留（收藏、历史这类列表接口都带分页参数）
  const queryIndex = apiPath.indexOf('?');
  const pathname = queryIndex >= 0 ? apiPath.slice(0, queryIndex) : apiPath;
  const query = queryIndex >= 0 ? apiPath.slice(queryIndex + 1) : '';
  if (!/^[A-Za-z0-9\-_/]+$/.test(pathname) || pathname.includes('//')) {
    return null;
  }
  return `${BACKEND_API_BASE_URL}${API_PREFIX}/${pathname}${query ? `?${query}` : ''}`;
}

export async function GET(request: NextRequest) {
  try {
    const backendUrl = resolveBackendUrl(request);
    if (!backendUrl) {
      return Response.json({ error: 'API path is required' }, { status: 400 });
    }
    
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
    const backendUrl = resolveBackendUrl(request);
    if (!backendUrl) {
      return Response.json({ error: 'API path is required' }, { status: 400 });
    }
    
    // 会话创建接口允许空请求体，不能强制调用 request.json()
    const rawBody = await request.text();
    const body = rawBody.trim() ? JSON.parse(rawBody) : undefined;
    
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
    const backendUrl = resolveBackendUrl(request);
    if (!backendUrl) {
      return Response.json({ error: 'API path is required' }, { status: 400 });
    }

    // 从请求体中获取数据
    const body = await request.json();
    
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
    const backendUrl = resolveBackendUrl(request);
    if (!backendUrl) {
      return Response.json({ error: 'API path is required' }, { status: 400 });
    }
    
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

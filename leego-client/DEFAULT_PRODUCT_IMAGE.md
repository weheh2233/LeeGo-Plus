# 默认商品图片使用说明

## 图片保存步骤

1. **保存你提供的康师傅冰红茶图片**：
   - 将图片保存到：`D:\LeegoWeb\leego-client\public\default-product.png`
   - 确保文件名为 `default-product.png`

2. **图片已经配置的位置**：

以下所有位置都已经修改为使用 `/default-product.png` 作为默认商品图片：

### ✅ 已修改的文件和位置

1. **搜索结果页面** (`src/app/search/page.tsx`)
   - 商品卡片显示：使用 `product.img || "/default-product.png"`
   - 收藏时传递的图片：使用 `product.img || "/default-product.png"`
   - 图片加载失败时的降级：使用 `/default-product.png`

2. **收藏页面** (`src/app/favorites/page.tsx`)
   - 收藏商品卡片显示：使用 `item.mainImage || item.productImage || "/default-product.png"`
   - 图片加载失败时的降级：使用 `/default-product.png`

3. **分类页面** (`src/app/category/page.tsx`)
   - 商品卡片显示：使用 `product.image || '/default-product.png'`

## 使用说明

- 当商品没有图片（`img` 字段为空或 null）时，会自动显示默认商品图片
- 当图片加载失败时（`onError` 事件），也会降级显示默认商品图片
- 所有商品卡片现在都会显示康师傅冰红茶的图片作为默认图

## 注意事项

- 图片文件必须放在 `public` 目录下
- 图片文件名必须是 `default-product.png`
- 图片会在 Next.js 开发服务器重启后自动生效
- 如果需要更换默认图片，只需替换 `public/default-product.png` 文件即可

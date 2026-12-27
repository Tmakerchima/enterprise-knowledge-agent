// 引入 Vite 自带的类型说明书，让编辑器认识环境变量和静态资源
/// <reference types="vite/client" />

// 定义前端可以读取的环境变量清单
interface ImportMetaEnv {
  // 可选的后端接口基础网址（只读，不能在代码里乱改）
  readonly VITE_API_BASE_URL?: string
}

// 扩展全局 ImportMeta 类型，告诉编辑器 env 的结构
interface ImportMeta {
  // 只读的环境变量对象
  readonly env: ImportMetaEnv
}

// 引入 Pinia 仓库定义工具和 Vue 响应式盒子 ref
import { defineStore } from 'pinia'
import { ref } from 'vue'

// 提示气泡的四种颜色类型：成功、错误、普通消息、警告
export type ToastKind = 'success' | 'error' | 'info' | 'warning'

// 单条弹出提示气泡的数据格式
export interface ToastItem {
  // 这条提示独一无二的编号，用来精准关闭它
  id: string
  // 提示的严重程度类型
  kind: ToastKind
  // 粗体主标题（一句话说明发生了什么）
  title: string
  // 可选的补充小字说明
  detail?: string
}

// 定义负责在屏幕角落弹出小提示条的全局管家
export const useToastStore = defineStore('toast', () => {
  // 当前正在屏幕上排队显示的所有提示气泡
  const items = ref<ToastItem[]>([])

  // 往屏幕上新增一条提示气泡，默认 4.2 秒后自动消失
  function push(kind: ToastKind, title: string, detail?: string, durationMs = 4200) {
    // 用当前时间戳加随机字符拼出一个不会撞车的编号
    const id = `${Date.now()}-${Math.random().toString(36).slice(2, 8)}`
    // 把新提示塞进列表，页面会立刻渲染出来
    items.value.push({ id, kind, title, detail })
    // 如果设置了自动消失时间，就定个小闹钟到点移除它
    if (durationMs > 0) {
      // 时间一到就把这条提示收走
      setTimeout(() => remove(id), durationMs)
    }
    // 把编号返回给调用方，方便需要时手动关闭
    return id
  }

  // 根据编号把某一条提示从屏幕上撤掉
  function remove(id: string) {
    // 只留下编号不一样的提示，相当于把目标删掉
    items.value = items.value.filter((t) => t.id !== id)
  }

  // 对外暴露列表、基础方法，以及 4 个省事的快捷弹出函数
  return {
    items,
    push,
    remove,
    // 弹出绿色的成功提示
    success: (title: string, detail?: string) => push('success', title, detail),
    // 弹出红色的错误提示，停留 6 秒方便看清
    error: (title: string, detail?: string) => push('error', title, detail, 6000),
    // 弹出蓝色的普通消息提示
    info: (title: string, detail?: string) => push('info', title, detail),
    // 弹出黄色的警告提示，停留 5 秒
    warning: (title: string, detail?: string) => push('warning', title, detail, 5000)
  }
})

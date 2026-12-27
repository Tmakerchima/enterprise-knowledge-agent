// 引入 Markdown 转 HTML 引擎和按需加载的代码彩色高亮工具
import MarkdownIt from 'markdown-it'
import hljs from 'highlight.js/lib/core'
import bash from 'highlight.js/lib/languages/bash'
import css from 'highlight.js/lib/languages/css'
import java from 'highlight.js/lib/languages/java'
import javascript from 'highlight.js/lib/languages/javascript'
import json from 'highlight.js/lib/languages/json'
import markdownLang from 'highlight.js/lib/languages/markdown'
import plaintext from 'highlight.js/lib/languages/plaintext'
import python from 'highlight.js/lib/languages/python'
import sql from 'highlight.js/lib/languages/sql'
import typescript from 'highlight.js/lib/languages/typescript'
import xml from 'highlight.js/lib/languages/xml'
import yaml from 'highlight.js/lib/languages/yaml'

// 给高亮器注册 Bash 命令行语法
hljs.registerLanguage('bash', bash)
// 注册 sh 别名，同样按 Bash 上色
hljs.registerLanguage('sh', bash)
// 注册 CSS 样式语法
hljs.registerLanguage('css', css)
// 注册 Java 代码语法
hljs.registerLanguage('java', java)
// 注册 JavaScript 代码语法
hljs.registerLanguage('javascript', javascript)
// 注册 js 简写别名
hljs.registerLanguage('js', javascript)
// 注册 JSON 数据格式语法
hljs.registerLanguage('json', json)
// 注册 Markdown 语法
hljs.registerLanguage('markdown', markdownLang)
// 注册 md 简写别名
hljs.registerLanguage('md', markdownLang)
// 注册纯文本格式（不上多余颜色）
hljs.registerLanguage('plaintext', plaintext)
// 注册 text 简写别名
hljs.registerLanguage('text', plaintext)
// 注册 Python 代码语法
hljs.registerLanguage('python', python)
// 注册 py 简写别名
hljs.registerLanguage('py', python)
// 注册 SQL 数据库查询语法
hljs.registerLanguage('sql', sql)
// 注册 TypeScript 代码语法
hljs.registerLanguage('typescript', typescript)
// 注册 ts 简写别名
hljs.registerLanguage('ts', typescript)
// 注册 XML 标签语法
hljs.registerLanguage('xml', xml)
// 注册 HTML 别名，复用 XML 高亮规则
hljs.registerLanguage('html', xml)
// 注册 YAML 配置文件语法
hljs.registerLanguage('yaml', yaml)
// 注册 yml 简写别名
hljs.registerLanguage('yml', yaml)

// 创建 Markdown 渲染器，禁止原始 HTML 防止恶意脚本注入，并支持代码块上色
const md: MarkdownIt = new MarkdownIt({
  // 关闭原始 HTML 解析，守住网页安全防线（防 XSS）
  html: false,
  // 自动把网址文字变成可点击的链接
  linkify: true,
  // 开启智能排版，让引号和破折号更美观
  typographer: true,
  // 把普通换行也直接变成网页换行，贴近聊天习惯
  breaks: true,
  // 自定义代码块高亮逻辑，把代码染成彩色
  highlight(str: string, lang: string): string {
    // 如果标明了语言且高亮器认识这种语言，就按语法上色
    if (lang && hljs.getLanguage(lang)) {
      // 尝试进行语法高亮，防止怪异代码把渲染弄崩
      try {
        // 返回包着高亮结果的代码块 HTML
        return `<pre class="hljs"><code class="language-${lang}">${hljs.highlight(str, { language: lang, ignoreIllegals: true }).value}</code></pre>`
      } catch {
        // 高亮失败就往下走，退回到安全纯文本显示
      }
    }
    // 不认识的语言把特殊符号转义后原样包进代码块里
    return `<pre class="hljs"><code>${md.utils.escapeHtml(str)}</code></pre>`
  }
})

// 先保存 Markdown 默认的链接打开渲染规则，方便等会儿复用
const defaultLinkOpen =
  md.renderer.rules.link_open ||
  ((tokens, idx, options, _env, self) => self.renderToken(tokens, idx, options))

// 改写所有链接的渲染方式，让外部链接都在新标签页里安全打开
md.renderer.rules.link_open = (tokens, idx, options, env, self) => {
  // 加上 target="_blank"，点链接不会覆盖当前聊天页面
  tokens[idx].attrSet('target', '_blank')
  // 加上安全属性，防止新页面反向偷看或操控本页
  tokens[idx].attrSet('rel', 'noopener noreferrer')
  // 交给原来的渲染规则继续拼出完整 <a> 标签
  return defaultLinkOpen(tokens, idx, options, env, self)
}

// 把 AI 回复的 Markdown 变成 HTML，并把正文里的 [1]、[2] 变成可点击的引用小按钮
export function renderMarkdownWithCitations(content: string): string {
  // 内容为空就直接返回空字符串
  if (!content) return ''
  // 先用 Markdown 引擎把整段话渲染成基础 HTML
  const rawHtml = md.render(content)
  // 按 <pre> 和 <code> 切开，保证代码里面的数组下标 [1] 不会被误改成引用按钮
  const segments = rawHtml.split(/(<pre[\s\S]*?<\/pre>|<code[\s\S]*?<\/code>)/gi)
  // 逐段处理后再拼回完整的 HTML 字符串
  return segments
    .map((segment, index) => {
      // 奇数段是切出来的代码块，原封不动放行
      if (index % 2 === 1) {
        // 保留代码块原样
        return segment
      }
      // 偶数段是普通正文，把 [1]~[99] 替换成可点击的引用徽章按钮
      return segment.replace(/\[(\d{1,2})\]/g, (_match, num: string) => {
        // 生成带编号属性的按钮，点它就能跳到对应的原文证据
        return `<button type="button" class="eka-citation-chip" data-citation-index="${num}" title="查看引用来源 [${num}]">${num}</button>`
      })
    })
    .join('')
}

// 从一段 Markdown 文本里挑出所有引用过的编号（去重并从小到大排好）
export function extractCitationIndices(content: string): number[] {
  // 用正则找出文本里所有像 [1]、[2] 这样的引用标记
  const matches = content.matchAll(/\[(\d{1,2})\]/g)
  // 用集合去重，同一个编号出现多次只算一遍
  const seen = new Set<number>()
  // 把每个匹配到的数字转成真正的整数收进集合
  for (const m of matches) {
    // 取出括号里的数字字符串并转成数字
    const n = Number(m[1])
    // 只收录大于 0 的有效引用编号
    if (n > 0) seen.add(n)
  }
  // 把集合转成数组，按从小到大的顺序返回
  return Array.from(seen).sort((a, b) => a - b)
}

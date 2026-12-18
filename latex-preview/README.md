# LaTeX Preview Module

这是一个独立的预览模块，用于开发、测试和在线演示 LaTeX 渲染效果。
可通过 [Web Demo](https://huarangmeng.github.io/latex/) 在线体验。

## 特性

- ✅ 实时预览 LaTeX 渲染效果
- ✅ 支持 `LatexTheme.auto()` / `light()` / `dark()` / `material3()` 四种主题写法
- ✅ 提供常用示例快速测试
- ✅ 提供 `inlineContent()` 单公式及多公式 Compose 富文本混排示例
- ✅ 提供 PNG/JPEG/WEBP 光栅与 SVG PATH/TEXT 矢量导出预览
- ✅ 不参与 SDK 最终打包

## 运行

```bash
# 运行桌面预览应用（composeApp 加载 latex-preview 的所有分组）
./gradlew :composeApp:run

# 运行浏览器预览（Wasm，包含相同分组与 KaTeX 字体）
./gradlew :composeApp:wasmJsBrowserDevelopmentRun
```

## 注意事项

- Plain TeX 示例按功能融入现有分组：`1. Basic notation` 展示上下标别名与文本特殊字符，`4. Advanced formulas` 展示中缀方括号/花括号，`9. Accents and decorations` 展示长箭头拼接、重音偏移与文本重音，`18. Math styles and metrics` 展示积分尺寸与上下限，`Math atom classes` 展示数学符号及其间距。
- 嵌套标注样例融入 `9. Accents and decorations`、`11. Boxes and layout effects`、`14. Advanced annotations`：覆盖箭头上下方的 cramped 差异、堆叠上下限、`\substack` 固定 scriptstyle、`\sideset` 固定展示样式，以及张量/前置标注的嵌套字号。
- `9. Accents and decorations` 的 48–50 号样例对比 `\tilde` 与 `\widetilde`，覆盖长底字、嵌套重音、上下标、分式及偏移；宽波浪使用与 PNG/SVG 共用的矢量回退路径。
- 此模块仅用于开发测试，不会被包含在 `latex-sdk` 的发布版本中
- 通过 `composeApp` 支持 Desktop、Android、iOS 和 Web（Wasm/JS）预览
- 预览界面、分组、样例说明及操作提示统一使用英文，不使用 emoji；Web 首页不需要下载额外的中文或 emoji 字体，数学公式渲染时再加载 KaTeX 字体
- 可以在这里测试各种 LaTeX 表达式的渲染效果
- `composeApp` 已引入 KaTeX 字体资源，运行时自动加载，无需手动初始化；缺失或加载失败时回退系统字体且不再重试。强烈建议其他宿主也引入配套字体，系统字体可能出现排版差异，见[数学字体](../README_zh.md#数学字体)
- `BasicLatexPreview` 的 `24. Themes and fonts` 分组覆盖主题配置、显式系统/等宽字体，以及中文和混合文本的缺字回退边界；缺字样例依赖宿主可用字体，不打包额外中文字体
- `OpenTypeMathPreview(fontBytes, fontFamily, fallback)` 供宿主传入同一授权字体及回退字体集，展示数学字母、分式、上下标、积分、重音、纵向定界符，以及不同宽度的 widehat / widetilde、上下大括号和简单左右箭头。右侧 MathKern 示例含 `V_A`、两顺序双脚本和嵌套；是否非零取决于字体四角数据，`omega^f` 不保证有 kern。它还展示正文与展示算子的字形尺寸差异及 AMS `CD` 的双标签。`rememberOpenTypeGlyphSource` 成功时使用该平台的真实轮廓，失败时保留回退；不下载或携带测试字体。预览入口本身不代表所有平台均已通过真实字体显示验收。
- `数学模式切换` 分组包含 KaTeX 字体路由、Rule 15/18、积分上下限、重音符号和定界符数学轴回归样例
- `数学模式切换` 的 29–31 号样例覆盖二元减号、上标负号及文本连字符；`数学环境` 的 11d–11f 号样例覆盖分段函数列顺序、显式条件文字和空条件。
- 间距示例按功能融入 `17. Spacing`、`Math atom classes`、`2. Elementary formulas` 和 `18. Math styles and metrics`，覆盖源码空白、显式间距叠加、连续正负号、关系与标点、命名运算符、颜色/字体包装、上下标，以及 `\quad` 与真实分组的区别。
- `基础 LaTeX → 18. 数学模式切换` 的 23–28 号样例对照普通与 cramped 上标、分母、根式、重音、上下限和手动命令
- `physics / siunitx 常用子集` 分组覆盖导数、狄拉克符号、对易子、向量和现代 SI 单位排版
- `数学类代码` 分组演示 `\mathord/\mathbin/\mathrel/\mathopen/\mathclose/\mathpunct/\mathinner` 对原子间距的影响
- `SVG 矢量导出` 分组可比较可移植 PATH 模式与可选择 TEXT 模式的尺寸和文件体积

- `自定义命令` 分组包含显式分组、样式与局部宏恢复、延迟展开、含义快照、展开顺序和条件、分隔参数、环境起止体、数学样式分支、命名颜色、结构化/逐字文本、数组间距与虚线，以及小型大写、字体声明和嵌套强调示例。

- **Formula syntax compatibility** 和 **Explicit break hints** 分组展示 AMS 符号、文本重音、带标注箭头、列规格、mathtools、siunitx、混色、数学类代码及断行控制。

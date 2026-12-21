# Kotlin Multiplatform LaTeX Rendering Library

[![Kotlin](https://img.shields.io/badge/Kotlin-2.4.21-blue.svg)](https://kotlinlang.org)
[![Compose Multiplatform](https://img.shields.io/badge/Compose%20Multiplatform-1.12.2-brightgreen.svg)](https://www.jetbrains.com/lp/compose-multiplatform/)
[![Android API](https://img.shields.io/badge/Android%20API-23%2B-brightgreen.svg)](https://android-arsenal.com/api?level=24)
[![License](https://img.shields.io/badge/License-MIT-green.svg)](LICENSE)
[![Maven Central](https://img.shields.io/maven-central/v/io.github.huarangmeng/latex-base?filter=!*-kt*)](https://central.sonatype.com/search?q=io.github.huarangmeng.latex)

这是一个基于 Kotlin Multiplatform (KMP) 开发的高性能 LaTeX 数学公式解析与渲染库。支持在 Android、iOS、macOS Native（Apple Silicon）、Desktop (JVM) 和 Web (Wasm/JS) 平台上实现一致的渲染效果。

[English Version](./README.md)

**[在线体验 Web Demo →](https://huarangmeng.github.io/latex/)** — 在浏览器中查看公式渲染、化学公式、增量更新及编辑器效果。

> **Kotlin 2.1 维护说明：** 最后维护版本为 1.6.3（`1.6.3-kt2.1.0`）。主线已升级 Kotlin 2.4.21，后续不再维护 Kotlin 2.1 兼容版；旧版源码保留在 [`release-1.6.3`](https://github.com/huarangmeng/latex/tree/release-1.6.3)。

## 🌟 核心特性

- **高性能解析**：基于 AST 的递归下降解析器，支持增量更新。
- **多平台一致性**：使用 Compose Multiplatform 在 Android、iOS、macOS Native（Apple Silicon）、Desktop (JVM) 和 Web (Wasm/JS) 平台上实现一致渲染。
- **自动换行**：长公式在逻辑断点（运算符、关系符）处智能换行。
- **光栅与矢量导出**：支持 PNG/JPEG/WEBP 图片和与分辨率无关的 SVG 矢量输出。
- **行内公式 API**：通过 `LatexMeasurerState.inlineContent()` 直接生成 Compose `InlineTextContent`，同时保留精确尺寸预测量能力。
- **无障碍支持**：内置屏幕阅读器支持，基于 MathSpeak 风格生成公式自然语言描述。
- **LaTeX → MathML**：将 LaTeX AST 转换为 Presentation MathML 输出。
- **公式高亮**：通过 `HighlightConfig` 高亮子表达式。
- **动画过渡**：公式切换动画（crossfade / slide / fade+slide）。
- **所见即所得编辑器** *（实验性）*：内置 LaTeX 编辑器，支持光标定位、点击定位和实时渲染预览。
- **结构化诊断**：`parseWithDiagnostics()` 提供 8 种分类的结构化诊断信息，按严重级别过滤。
- **RTL 支持**：完整的从右到左文本方向支持（`\RLE`、`\LRE`、RTL/LTR 环境，支持嵌套）。

## 📐 已支持的 LaTeX 功能（450+）

**公式语法兼容**

支持更多 AMS 关系符号、双括号、带标注的鱼叉箭头、文本重音、显式断行、数组列重复，以及 mathtools、siunitx 和 xcolor 的常用子集。 示例和具体范围见[语法覆盖说明](latex-parser/PARSER_COVERAGE_ANALYSIS.md#公式兼容性补充)。

支持 Plain TeX 的 `\surd`、`\smallint`、`\intop`、`\ointop`、`\ldotp`、`\colon`、`\doteq`，通过 `\relbar\joinrel\rightarrow` 拼接箭头，通过 `\skew` 调整重音，以及中缀 `\brack`/`\brace` 和 `\sp`/`\sb` 别名。文本重音（含 `\t`、`\d`、`\b`）通过字体字形单独排版，无需字体支持组合字符；同时支持 `\l`、`\L`、`\dag`、`\ddag`、`\lq`、`\rq`。

<details>
<summary><b>数学公式</b> — 分数、根号、二项式、上下标</summary>

`\frac`, `\dfrac`, `\tfrac`, `\cfrac`, `\genfrac`, `\splitfrac`, `\splitdfrac`, `\binom`, `\tbinom`, `\dbinom`，以及 `\over`, `\atop`, `\choose`, `\above` 等 TeX 中缀形式；同时支持根号与上下标。
</details>

<details>
<summary><b>符号系统（130+）</b> — 希腊字母、运算符、箭头、AMS 符号</summary>

- **希腊字母**：全部小写 (α–ω，含 `\omicron`)、大写 (Γ–Ω)、KaTeX 风格大写别名（如 `\Alpha`、`\Beta`、`\Epsilon`、`\Omicron`）及变体 (ε/ϵ, θ/ϑ, φ/ϕ, `\varGamma`–`\varOmega` 等)
- **运算符**：`+`, `-`, `\times`, `\div`, `\pm`, `\mp`, `\cdot`, `\oplus`, `\otimes` 等
- **关系符**：`=`, `\neq`, `<`, `>`, `\leq`, `\geq`, `\approx`, `\equiv`, `\sim`, `\coloneqq`, `\eqqcolon` 等
- **集合论**：`\in`, `\notin`, `\subset`, `\cup`, `\cap`, `\emptyset`, `\mathbb{R}` 等
- **兼容简写**：数集 `\N`, `\Z`, `\R`, `\Complex`，关系 `\sube`，箭头 `\rarr`，角括号 `\lang` / `\rang`。
- **Plain TeX 字符与间距**：`\char`, `\hbox`, `\hskip`, `\mskip`, `\nobreakspace`。
- **证明树**：`prooftree` 支持一至五个前提、左右标签、推理线样式和结论方向。
- **布局记号**：`\set`, `\Set`, `\vcenter`, `\angl`, `\angln`, `\phase`。
- **逻辑**：`\land`, `\lor`, `\neg`, `\Rightarrow`, `\Leftrightarrow`, `\forall`, `\exists`
- **箭头**：`\to`, `\rightarrow`, `\leftarrow`, `\leftrightarrow`, `\Rightarrow`, `\hookrightarrow`, 鱼叉箭头等
- **省略号**：`\ldots`, `\cdots`, `\vdots`, `\ddots`, `\dots`（自适应）
- **否定修饰**：`\not=`, `\not\in`, `\nleq`, `\ngeq`, `\ncong`, `\nmid` 等（30+ AMS 否定关系符）
- **AMS 额外符号**：`\checkmark`, `\complement`, `\blacksquare`, `\aleph`, `\measuredangle`, 几何符号, 双头箭头等
</details>

<details>
<summary><b>大型运算符（28）</b> — 求和、积分、极限、取模</summary>

- **求和/积分**：`\sum`, `\prod`, `\int`, `\oint`, `\iint`, `\iiint`, `\bigcup`, `\bigcap`, `\bigvee`, `\bigwedge`, `\coprod`, `\bigoplus`, `\bigotimes`, `\bigsqcup`, `\bigodot`, `\biguplus`
- **极限类**：`\lim`, `\max`, `\min`, `\sup`, `\inf`, `\limsup`, `\liminf`
- **自定义运算符**：`\operatorname{名称}`, `\operatorname*{名称}`, `\DeclareMathOperator{\Tr}{Tr}`, `\mathop{内容}`
- **多行下标**：`\substack{条件1 \\ 条件2}`
- **取模运算**：`\bmod`（二元取模）, `\pmod{n}`（括号取模）, `\mod`（宽间距取模）
- **数学类代码**：`\mathord`, `\mathbin`, `\mathrel`, `\mathopen`, `\mathclose`, `\mathpunct`, `\mathinner` 控制 TeX 原子类与原子间距
</details>

<details>
<summary><b>矩阵</b> — 标准、星号与紧凑矩阵环境</summary>

`matrix`, `pmatrix`, `bmatrix`, `Bmatrix`, `vmatrix`, `Vmatrix`, `smallmatrix`，支持 mathtools 星号形式及 `[l|c|r]` 对齐；另支持 `array`, `subarray`。
</details>

<details>
<summary><b>括号与分隔符</b> — 自动伸缩与手动大小</summary>

- **自动伸缩**：`\left...\right`、内部 `\middle`，以及尖括号、取整括号、单双竖线变体
- **不对称分隔符**：`\left. \right|`（求值符号）、`\left\{ \right.`（分段函数）
- **手动大小**：`\big`, `\Big`, `\bigg`, `\Bigg` 及 `\bigl`, `\bigr`, `\bigm` 变体
</details>

<details>
<summary><b>装饰符号（42+）</b> — 重音、取消线、可扩展箭头、堆叠、括号标注</summary>

- **重音符号**：原有重音外，支持 `\widetilde`, `\widecheck`, `\overparen`, `\underparen`
- **大括号标注**：`\overbrace{...}^{text}`, `\underbrace{...}_{text}`, `\overbracket{...}`, `\underbracket{...}`
- **箭头装饰**：`\overrightarrow`, `\overleftarrow`, `\overleftrightarrow`, `\underleftarrow`, `\underrightarrow`
- **取消线**：`\cancel`, `\bcancel`（反向）, `\xcancel`（交叉）
- **可扩展箭头与等号**：`\xrightarrow`, `\xleftarrow`, `\xhookrightarrow`, `\xhookleftarrow`, `\xRightarrow`, `\xLeftarrow`, `\xLeftrightarrow`, `\xmapsto`, `\xlongequal`
- **堆叠**：`\overset`, `\underset`, `\stackrel`

`\widetilde{...}` 使用独立的 `AccentType.WIDETILDE` 语义，与固定大小的 `\tilde` 区分。默认复用现有矢量装饰路径，使波浪宽度跟随底字，不拉伸普通字体字形，也不要求字体专用变体。嵌套重音、上下标、分式和 `\skew` 在 Compose、PNG 与 SVG 中共用排版；MathML 显式标记可伸缩重音，无障碍描述为 “wide tilde”，编辑器源码回写保留命令。新枚举值追加于末尾，保留已有重音的 ordinal；外部穷尽 `when` 需补充该分支。
</details>

<details>
<summary><b>字体样式（17）</b></summary>

`\mathbf`, `\mathit`, `\mathrm`, `\mathsf`, `\mathtt`, `\mathbb`, `\mathfrak`, `\mathcal`, `\mathscr`, `\boldsymbol`, `\bm`, `\text`, `\mbox`, `\textnormal`, `\textup`, `\textmd`, `\textsc`, `\textsl`, `\emph` 及 Unicode-math 样式别名。

`\textsc{Mixed Case}` 对参数应用小型大写样式，`{\sc Mixed Case}` 和 `{\scshape Mixed Case}` 在所在分组内生效。Compose 将小写字母绘制为缩小的大写字形，原有大写字母保持全尺寸。

分组内可以叠加字体声明，例如 `{\sffamily\bfseries\scshape Abc}`。`\rmfamily`、`\sffamily`、`\ttfamily` 切换字族，`\bfseries`、`\mdseries` 切换粗细，`\itshape`、`\slshape`、`\upshape` 切换斜度。Compose 对 slanted 文本使用斜体字形。

`\textulc{...}` 和 `\ulcshape` 恢复正常大小写并保留其他字体属性。`\normalshape` 恢复默认斜度和大小写，`\textnormal{...}` 和 `\normalfont` 同时恢复默认字族和粗细。

`\textup{...}` 和 `\upshape` 遵循 LaTeX 的兼容规则。当前字形为直立小型大写时，它们恢复正常大小写。当前字形为倾斜的小型大写时，第一次切换恢复直立字形，第二次切换恢复正常大小写。两种命令都保留字族和粗细。

`\emph{...}` 和 `\em` 按 LaTeX 的默认强调规则在斜体和直立之间切换，并保留字族、粗细和小型大写。在文本模式中，旧式声明 `\bf`、`\it`、`\rm`、`\sf`、`\tt`、`\sl` 和 `\sc` 先恢复默认字体，再应用各自的属性。

渲染器采用 LaTeX 的回退规则。`\textsw{...}` / `\swshape` 回退为斜体，`\textssc{...}` / `\sscshape` 回退为普通小型大写。
</details>

<details>
<summary><b>字号（10）</b></summary>

`\tiny`, `\scriptsize`, `\footnotesize`, `\small`, `\normalsize`, `\large`, `\Large`, `\LARGE`, `\huge`, `\Huge`
</details>

<details>
<summary><b>数学模式切换</b></summary>

`\displaystyle`, `\textstyle`, `\scriptstyle`, `\scriptscriptstyle`, `$...$`（行内）, `$$...$$`（展示）。分母、根式、下标等位置会自动使用 cramped 样式；也支持 `\cramped{...}`、`\cramped[\scriptstyle]{...}` 和 LuaTeX 的四个 `\cramped...style` 命令。

箭头标注、堆叠标注及张量指标会转换数学样式，嵌套上下标和 `\mathchoice` 因而使用正确级别；下方标注/指标使用 cramped 样式。`\substack` 每行显式使用非 cramped 的 `\scriptstyle`，放入上下限不会再次缩小。AMS `\sideset` 使用展示样式的运算符及 script 样式的四角标注；mathtools `\prescript` 的两个参数盒均选择下一级字号并保持非 cramped。

数学模式中的 `-` 使用减号字形（−，U+2212），上下标中也一样；二元减法和一元负号遵循各自的 TeX 间距规则。`\text{well-known}` 等文本命令保留原始连字符。
</details>

<details>
<summary><b>环境</b> — 对齐、分段、矩阵、表格及 AMS 交换图</summary>

- **公式环境**：`equation(*)`, `displaymath`
- **对齐环境**：`align(*)`, `aligned`, `flalign(*)`, `alignat(*)`, `alignedat`
- **居中环境**：`gather(*)`, `gathered`
- **分段函数**：`cases`, `dcases`（displaystyle）, `rcases`（右花括号）及星号形式
- **多行/分割**：`split`, `multline(*)`
- **交换图**：AMS `CD` 矩形交换图，支持四向箭头、每边两个标签、双线、空连接及带作用域的 `\minCDarrowwidth`，渲染时支持 `\\[长度]` 行距。不包含 `tikz-cd`。
- **其他**：`eqnarray(*)`, `subequations`, `tabular`（l/c/r 列对齐）
- **行控制与编号**：`\\`, `\cr`, `\intertext`, `\shortintertext`, `\notag`, `\nonumber`, `\tag`/`\tag*`, `\label`/`\ref`/`\eqref`

分段函数环境按输入的 `表达式 & 条件` 顺序绘制，两列均左对齐。条件文字需显式输入，例如 `0.85 & \text{if Female,}`；渲染器不会自动添加 `if` 等文字。
</details>

<details>
<summary><b>空格控制</b></summary>

支持原有命名数学空格、`\hspace{...}`，并新增 `\kern`, `\mkern`, `\allowbreak`；同时支持常用特殊字符转义。

数学模式忽略源码中的普通空格、制表符和换行；文本命令保留文本空格。显式间距会叠加到数学原子间的自动间距上。`\quad` 不会重置数学列表，因此 `a\quad-x` 中的减号仍是二元运算符；`a\quad{-x}` 则将一元负号表达式单独分组。连续运算符、关系符、标点、命名运算符、颜色/样式声明和上下标在测量、绘制与换行时共用间距规则。字体命令保留参数的数学类别；真正的 `{+}` 分组仍是普通原子。
</details>

<details>
<summary><b>颜色与背景色</b></summary>

- **文本颜色**：`\color{red}{...}`, `\textcolor{#FF5733}{...}`（命名颜色 + 十六进制）
- **背景色**：`\colorbox{yellow}{文本}`, `\fcolorbox{borderColor}{bgColor}{文本}`
</details>

<details>
<summary><b>化学公式（13）</b> — mhchem 宏包</summary>

`\ce{...}` 支持分子、离子、系数、同位素、单/双/三键，以及带 `[上方][下方]` 标注的反应箭头；另支持 `\bond{...}` 与 `\pu{...}`。
</details>

<details>
<summary><b>特殊效果与布局（17）</b></summary>

- **方框**：`\boxed{E=mc^2}`, `\fbox{text}`
- **Menclose / enclose**：`\enclose{circle}{x}`, `\enclose{circle,box}{x}`, `\enclose{updiagonalstrike downdiagonalstrike}{x}`, `\circled{1}`
- **已支持 notation**：`box`, `roundedbox`, `circle`, `left`, `right`, `top`, `bottom`, `updiagonalstrike`, `downdiagonalstrike`, `verticalstrike`, `horizontalstrike`
- **已支持 attributes**：`mathcolor`, `mathbackground`
- **幻影与间距**：`\phantom`, `\smash`, `\vphantom`, `\hphantom`, `\mathstrut`
- **零宽叠加**：`\mathclap{内容}`, `\mathllap{内容}`, `\mathrlap{内容}`
- **TeX 布局**：`\clap`, `\llap`, `\rlap`, `\raisebox`, `\rule`
- **mathtools**：`\Aboxed`, `\MoveEqLeft`, `\splitfrac`, `\splitdfrac`、定义关系符与 `\DeclarePairedDelimiter`
</details>

<details>
<summary><b>物理与 SI 单位</b> — physics 与 siunitx 常用子集</summary>

- **导数简写**：`\dv{x}`, `\dv{f}{x}`, `\dv[2]{f}{x}` 以及对应的 `\pdv` 形式
- **狄拉克符号与算子**：`\bra`/`\Bra`, `\ket`/`\Ket`, `\braket`/`\Braket`, `\comm`, `\anticomm`, `\eval`, `\vb`, `\va`, `\abs`, `\norm`
- **数字与单位**：兼容 `\SI`, `\si`，新增 `\qty`, `\unit`, `\numrange`, `\qtyrange`, `\ang` 与常用 SI 前缀/单位命令
</details>

<details>
<summary><b>高级标注（6）</b> — 超链接、张量、四角标</summary>

- **超链接**：`\href{url}{text}`, `\url{url}`（蓝色下划线，支持点击回调和 `%20` 等 URL 字面字符）
- **图片和元数据**：`\includegraphics[width=1em,height=.8em,alt=图例]{icon.png}` 按源地址从 `LatexConfig.images` 获取宿主提供的 `ImageBitmap`，图片缺失时显示替代文字。`\htmlClass`、`\htmlId`、`\htmlData` 在 MathML 保留属性，`\htmlStyle` 的 `color` 声明在 Compose 和 MathML 生效。
- **四角标注**：`\sideset{_a^b}{_c^d}{\sum}`
- **前置上下标**：`\prescript{A}{Z}{X}`（同位素标记）
- **张量指标**：`\tensor{T}{^a_b^c}`, `\indices{^a_b}`
</details>

<details>
<summary><b>自定义命令与宏定义（9）</b></summary>

`\newcommand`, `\renewcommand`, `\def`（0–9 个参数，支持可选参数默认值）, `\newenvironment`, `\renewenvironment`, `\DeclarePairedDelimiter`

分组与 TeX 扩展：支持 `{...}`、`\begingroup/\endgroup`、`\bgroup/\egroup`，包括局部/全局定义及跨宏体配对。宏按 token 延迟展开，支持 `\providecommand`、`\let`、`\edef/\xdef`、展开控制与条件分支；补齐 `\mathchoice/\mathpalette`、命名颜色、结构化/逐字文本以及数组间距/虚线。功能边界及定义节点 API 变化见 [实现说明](latex-parser/PARSER_COVERAGE_ANALYSIS.md#15-自定义命令与宏定义)。
</details>

<details>
<summary><b>章节结构命令</b></summary>

`\section`, `\subsection`, `\subsubsection`, `\paragraph`, `\subparagraph`（含星号变体）
</details>

<details>
<summary><b>RTL 文本方向</b></summary>

- **命令**：`\RLE{...}`, `\LRE{...}`, `\textarabic{...}`, `\texthebrew{...}`
- **环境**：`\begin{RTL}...\end{RTL}`, `\begin{LTR}...\end{LTR}`
- **嵌套**：支持 RTL 内嵌 LTR，反之亦然
</details>

<details>
<summary><b>标签与引用</b></summary>

`\label`, `\ref`, `\eqref`, `\tag{1}`, `\tag*{A}`
</details>

<details>
<summary><b>错误处理</b></summary>

- 无法识别的命令以错误颜色渲染，而非静默忽略
- 嵌套过深、无法安全渲染的公式以错误颜色显示源码
- 尺寸过大、超过 100,000 字符或超过 20,000 个节点的公式以错误颜色显示源码，源码过长时截断
- 测量失败时若错误源码本身可测量，也会降级为错误颜色源码
- 超过 500,000 字符的输入返回错误文档和错误诊断
- `parseWithDiagnostics()` 提供结构化诊断（8 种分类，按严重级别过滤）
</details>

## 📸 渲染预览

项目包含一个演示 App (`composeApp`/`androidapp`)，展示了各种复杂的 LaTeX 场景。预览数据中也新增了独立的 `Enclose / menclose` 分组，用于展示圆圈、方框、组合边框、删除线以及颜色/背景属性效果：

| 基础数学 | 化学公式 | 增量解析 |
| :---: | :---: | :---: |
| ![基础数学](images/normal_latex.png) | ![化学公式](images/chemical_latex.png) | ![增量解析](images/incremental_latex.png) |
| 基础数学公式渲染 | 支持 `\ce{...}` 语法 | 支持不完整输入的实时预览 |

## 🛠️ 使用方法

在 Compose Multiplatform 项目中，你可以直接使用 `Latex` 组件。该组件会自动处理增量解析，支持实时预览：

```kotlin
import com.hrm.latex.renderer.Latex
import com.hrm.latex.renderer.model.LatexConfig
import com.hrm.latex.renderer.model.LatexTheme
import androidx.compose.ui.unit.sp

@Composable
fun MyScreen() {
    Latex(
        latex = "\\frac{-b \\pm \\sqrt{b^2 - 4ac}}{2a}",
        config = LatexConfig(
            fontSize = 20.sp,
            theme = LatexTheme.auto()
        )
    )
}
```

### 数学字体

> [!WARNING]
> **强烈建议添加配套的 `latex-fonts-katex` 字体库。**
> 布局引擎使用 KaTeX 专用数学度量。使用其他字体可能出现缺字、符号或重音错位、
> 上下标间距异常及括号缩放失真，**不使用配套字体时无法保证渲染正确性。**

添加可选的 `latex-fonts-katex` 依赖（见[安装](#-安装)）即可自动使用 KaTeX。
**无需手动初始化。** 字体模块只提供资源，
由 renderer 在运行时读取，不引用可选模块中的类。

```kotlin
commonMain.dependencies {
    implementation(libs.latex.renderer)
    implementation(libs.latex.fonts.katex)
}
```

直接使用默认配置 `Latex(latex = "E = mc^2")` 即可。首次请求会启动一次共享的异步加载：
加载期间使用系统字体，成功后自动更新正在显示的公式。每个字体资源在进程内只读取一次，
成功与失败结果均缓存；重组、新建页面和并发请求都不会重复加载。

支持不引入或 exclude 字体模块：资源不存在或加载失败时安全回退到系统字体，不会因此崩溃。
一次失败后不再重试，直到进程重启。Web 应用需要确保首次请求字体时资源已可访问。

KaTeX 不覆盖所有字符（例如中文）。Skia 平台遇到缺字时，墨迹测量会保留 Compose
实际文本布局，不按原字体的 `.notdef` 方框裁剪。具体回退外观仍取决于宿主可用字体，
库不会额外打包中文字体。

显式设置 `LatexConfig.fontFamilies` 的优先级最高，且会跳过自动加载。
例如 `LatexConfig(fontFamilies = systemLatexFontFamilies())` 始终使用系统字体；
`systemLatexFontFamilies` 位于 `com.hrm.latex.renderer.model` 包中。
将同一份 config 传给 `LatexAutoWrap`、`LatexEditor`、`rememberLatexMeasurer` 和
`rememberLatexExporter`，即可保持字体一致。

### 可选 OpenType MATH 度量（草稿）

`latex-fonts-opentype` 为宿主自行加载的 NCM、STIX 等字体提供有界 MATH/cmap 解析、数学字母映射及可注入的 `MathFontProvider`。默认 renderer 不依赖该模块；不配置 `LatexConfig.mathFontProvider` 时仍使用既有 KaTeX 排版。

字体和 provider 应成对配置，测量、绘制、编辑器及导出复用同一份 `LatexConfig`。Markdown 宿主可直接传递该配置，无需增加特定字体的 Markdown AST 或第二套正文引擎。

本版接入核心脚本缩放、根指数位置、无横线分式／stack 度量，以及可选的纵向变体／assembly：Skia 与 Android 目标使用真实 glyph 路径，定界符与展示模式大算子共用准备结果；非 KaTeX 重音使用实际字形的附着点和墨迹边界。可选横向变体／拼装支持 `\widehat`、`\widetilde`、上下大括号及简单左右带标签箭头；无覆盖、有限变体不足、连接不合法或无字形源时仍使用既有自绘回退。Android 使用平台 Typeface/Paint 路径与内部字形访问字体，不引入 JNI 或另一套字体引擎。有界数学 run 的墨迹与绘制共用准备结果；不支持的 run 及旧的外部字体配置保留 Compose 完整行框。右侧 MathKern 仅用于平台确认身份的真实单数学 glyph（两种双脚本顺序及局部嵌套）：先确定垂直位置，再按标准取两高度角 kern 和的最小值，负 kern 外伸计入边界。普通文本、fallback 和复合盒保持旧路径。根号连接、复杂箭头与完整数学 shaping 尚未接入。**这不是完整 OpenType 数学排版支持，编译、测试覆盖和真实字体验收需按平台分别确认。** 详细用法和边界见[可选模块说明](latex-fonts-opentype/README.md)。

### 主题配置

使用 `LatexTheme` 控制公式的前景色和背景色：

```kotlin
import com.hrm.latex.renderer.model.LatexTheme

// 跟随系统深浅色
LatexConfig(theme = LatexTheme.auto())

// 固定浅色主题
LatexConfig(theme = LatexTheme.light())

// 固定深色主题
LatexConfig(theme = LatexTheme.dark())

// 跟随当前 Material 3 ColorScheme
LatexConfig(theme = LatexTheme.material3())
```

如果需要自定义颜色，可以通过 `LatexThemeColors` 组合：

```kotlin
import androidx.compose.ui.graphics.Color
import com.hrm.latex.renderer.model.LatexTheme
import com.hrm.latex.renderer.model.LatexThemeColors

LatexConfig(
    theme = LatexTheme.auto(
        light = LatexThemeColors(
            color = Color(0xFF111111),
            backgroundColor = Color.Transparent
        ),
        dark = LatexThemeColors(
            color = Color(0xFFF5F5F5),
            backgroundColor = Color.Transparent
        )
    )
)
```

### 自动换行

对于需要在容器宽度内自动换行的长公式，使用 `LatexAutoWrap`：

```kotlin
import com.hrm.latex.renderer.LatexAutoWrap

@Composable
fun MyScreen() {
    LatexAutoWrap(
        latex = "E = mc^2 + \\frac{p^2}{2m} + V(x) + \\frac{1}{2}kx^2",
        modifier = Modifier.fillMaxWidth(),
        config = LatexConfig(fontSize = 20.sp)
    )
}
```

换行发生在数学上有效的位置：关系运算符（`=`、`<`、`>`），然后是加法运算符（`+`、`-`），然后是乘法运算符（`×`、`÷`）。分数、根号、矩阵等原子结构不会被拆分。

### 光栅图片与 SVG 矢量导出

将渲染后的 LaTeX 公式导出为 PNG、JPEG 或 WEBP 图片。在 Composable 作用域中使用 `rememberLatexExporter()` 创建导出器，然后在后台线程中调用 `export()` 方法：

```kotlin
import com.hrm.latex.renderer.export.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Composable
fun MyScreen() {
    val exporter = rememberLatexExporter()
    val scope = rememberCoroutineScope()

    Button(onClick = {
        scope.launch(Dispatchers.Default) {
            // 导出为 PNG（默认，2 倍分辨率）
            val result = exporter.export("E = mc^2")
            val pngBytes = result?.bytes       // PNG 字节数组
            val bitmap = result?.imageBitmap    // 可直接在 Compose 中展示

            // 导出为 JPEG（3 倍分辨率，质量 85）
            val jpegResult = exporter.export(
                latex = "\\frac{a}{b}",
                exportConfig = ExportConfig(
                    scale = 3f,
                    format = ImageFormat.JPEG,
                    quality = 85
                )
            )

            // 导出透明背景（仅 PNG 支持）
            val transparentResult = exporter.export(
                latex = "x^2 + y^2 = r^2",
                exportConfig = ExportConfig(transparentBackground = true)
            )
        }
    }) {
        Text("导出")
    }
}
```

`ExportConfig` 参数说明：

| 参数 | 类型 | 默认值 | 说明 |
|------|------|--------|------|
| `scale` | `Float` | `2f` | 分辨率倍率（1x、2x、3x 等） |
| `format` | `ImageFormat` | `PNG` | `ImageFormat.PNG`、`ImageFormat.JPEG` 或 `ImageFormat.WEBP` |
| `transparentBackground` | `Boolean` | `false` | 是否使用透明背景（PNG 和 WEBP 支持；JPEG 始终使用不透明背景） |
| `quality` | `Int` | `90` | JPEG 和 WEBP 的压缩质量（1–100，PNG 忽略此参数） |

高清印刷、响应式 Web 嵌入或其他无损缩放场景使用 `exportSvg()`。它与屏幕渲染复用同一套
测量和绘制管线，输出 path、线条等原生矢量元素，不会把位图包装进 SVG：

```kotlin
val svgResult = exporter.exportSvg(
    latex = "\\frac{-b \\pm \\sqrt{b^2 - 4ac}}{2a}",
    exportConfig = SvgExportConfig(
        transparentBackground = true,
        textMode = SvgTextMode.PATH
    )
)

val svg = svgResult?.svg        // 可直接嵌入 Web 的 SVG 文本
val svgBytes = svgResult?.bytes // 可保存或分享的 UTF-8 字节
```

`SvgExportConfig` 与光栅参数刻意分离：

| 参数 | 类型 | 默认值 | 说明 |
|------|------|--------|------|
| `scale` | `Float` | `1f` | 调整 SVG viewport 和公式尺寸；结果仍与分辨率无关 |
| `transparentBackground` | `Boolean` | `true` | 透明背景；关闭时使用 `LatexConfig` 解析后的背景色 |
| `textMode` | `SvgTextMode` | `PATH` | `PATH` 输出可移植字形轮廓；`TEXT` 更小且可选择，但需由使用方提供匹配字体 |
| `prettyPrint` | `Boolean` | `true` | 是否格式化生成的 XML |

### 无障碍支持

本库内置了屏幕阅读器无障碍支持。启用后，每个 `Latex` 组件会通过 Compose Semantics 暴露 MathSpeak 风格的自然语言描述，使数学公式能够被 TalkBack（Android）、VoiceOver（iOS）等辅助技术正确朗读。

```kotlin
Latex(
    latex = "\\frac{1}{2}",
    config = LatexConfig(accessibilityEnabled = true)
)
// 屏幕阅读器朗读: "fraction: 1 over 2"
```

`AccessibilityVisitor` 会将 LaTeX AST 转换为描述性文本，覆盖分数、根号、上下标、矩阵、希腊字母、运算符等结构。

### 行内数学公式支持

`inlineContent()` 封装了公式预测量、`Placeholder` 尺寸和公式渲染，可直接与 Compose `Text` 配合：

```kotlin
val measurer = rememberLatexMeasurer(config)
val formula = measurer.inlineContent("\\frac{a}{b}", config, isDarkTheme = isSystemInDarkTheme())

Text(
    text = buildAnnotatedString {
        append("分数 ")
        appendInlineContent("formula", "a 除以 b")
        append(" 表示 a 除以 b。")
    },
    inlineContent = formula?.let { mapOf("formula" to it) }.orEmpty()
)
```

空输入或测量失败时 `inlineContent()` 返回 `null`，此时 Compose 会显示 `appendInlineContent()` 提供的替代文本。相同公式和配置会复用 `LatexMeasurerState` 内部缓存。返回的内容直接绘制预测量得到的布局，每个公式只解析和测量一次；`isDarkTheme` 需与当前系统主题一致，否则渲染时会按系统主题再测量一次。

需要自定义布局时仍可使用 `measure()`：`LatexDimensions` 提供 `widthPx`、`heightPx`、`baselinePx`（含内边距）及对应的纯内容尺寸字段。批量测量可使用 `measureBatch()`。

### 所见即所得编辑器（实验性）

> **注意**：编辑器 API 目前处于实验阶段，后续版本中可能会发生变更。所有编辑器 API 需要添加 `@ExperimentalComposeUiApi` 注解。

本库内置了所见即所得（WYSIWYG）LaTeX 编辑器组件。用户可以编辑 LaTeX 源文本并实时查看渲染结果，光标位置在源文本和渲染输出之间保持同步。

```kotlin
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun MyEditor() {
    val editorState = rememberEditorState(initialText = "x^{2} + y^{2} = r^{2}")

    LatexEditor(
        editorState = editorState,
        config = LatexConfig(fontSize = 20.sp),
        showSourceText = true // 显示源文本输入框
    )
}
```

## 📦 安装

### Kotlin 兼容性与维护策略

**1.6.3 是 Kotlin 2.1 兼容版最后维护的版本**，对应制品版本为
`1.6.3-kt2.1.0`。旧版源码和兼容版发布流程保留在
[`release-1.6.3`](https://github.com/huarangmeng/latex/tree/release-1.6.3) 分支。
从 1.7.0 起，主线使用 Kotlin 2.4.21，不再维护或发布 Kotlin 2.1 兼容制品。
Kotlin 2.1 项目请固定使用最后的兼容版本，或升级工具链后跟进主线。

根据项目的 Kotlin 版本选择制品：

| 变体 | Kotlin | Compose Multiplatform | 制品版本号 |
|------|--------|-----------------------|-----------|
| 主线（1.7.0 起） | 2.4.21 | 1.12.2 | `<version>` |
| Kotlin 2.1.0 兼容版（最后版本） | 2.1.0 | 1.9.3 | `1.6.3-kt2.1.0` |

将 `<version>` 替换为已发布版本，所有 LaTeX 模块使用相同版本号。
使用 KaTeX 字体时，需选择包含 `latex-fonts-katex` 的发布版本。

发布的 JVM 库以 Java 11 字节码和 JDK API 为目标；构建本仓库仍使用 JDK 21。

在 `gradle/libs.versions.toml` 中添加：

```toml
[versions]
latex = "<version>" # Kotlin 2.1.0 固定使用 "1.6.3-kt2.1.0"

[libraries]
latex-base = { module = "io.github.huarangmeng:latex-base", version.ref = "latex" }
latex-parser = { module = "io.github.huarangmeng:latex-parser", version.ref = "latex" }
latex-renderer = { module = "io.github.huarangmeng:latex-renderer", version.ref = "latex" }
latex-fonts-katex = { module = "io.github.huarangmeng:latex-fonts-katex", version.ref = "latex" }
```

在模块的 `build.gradle.kts` 的 `kotlin.sourceSets` 中添加：

```kotlin
commonMain.dependencies {
    implementation(libs.latex.renderer) // 已包含 parser 和 base
    implementation(libs.latex.fonts.katex) // 强烈推荐：配套 KaTeX 字体
}
```

Android/JVM 单平台模块将依赖放在 `dependencies` 中。
字体依赖虽然可选，但省略后可能导致排版差异；引入后自动启用，无需初始化，见[数学字体](#数学字体)。
只需要解析时，仅依赖 `libs.latex.parser`。

### macOS Native（Apple Silicon）

四个库均提供 `macosArm64`，使用上面的 `commonMain` 依赖。
`PlatformType.MACOS` 保持桌面语义，与 iOS 和 Desktop (JVM) 区分。
使用 Compose Multiplatform 1.12.2 / Material3 1.9.0 时，消费方须设置：

```properties
org.jetbrains.compose.experimental.macos.enabled=true
```

需要 KaTeX 字体时引入 `latex-fonts-katex`。应用宿主须将
`compose-resources/composeResources/` 放入 bundle 的 Resources 目录；
独立可执行文件须遵循 Compose 的 macOS 资源查找契约。

在 ARM64 Mac 上执行：

```bash
./gradlew :latex-base:macosArm64Test :latex-parser:macosArm64Test   :latex-renderer:macosArm64Test :latex-fonts-katex:macosArm64Test   --max-workers=2
```

CI 验证真实字节字体、字形、SVG/图片墨水像素、iOS 编译和发布元数据，但不发布。
Windows/Linux metadata 检查不能证明 Native 链接或运行成功；
本 job 不涵盖 Kotlin 2.1.0 别名版本。

## 🏗️ 项目结构

- `:latex-base`: 基础数据结构和接口。
- `:latex-parser`: 核心解析引擎，负责将 LaTeX 字符串转换为 AST。
- `:latex-renderer`: 将 AST 渲染为 Compose UI 组件，自动加载可选的 KaTeX 资源，缺失时回退系统字体。
- `:latex-fonts-katex`: 可选的 KaTeX TTF 字体资源，不依赖 renderer，也不提供初始化 API。
- `:latex-preview`: 预览组件和示例数据集。
- `:composeApp`: 跨平台 Demo 应用程序。
- `:androidapp`: Android Demo 应用程序。

## 🚀 快速开始

### 运行 Demo App

- **Android**: `./gradlew :androidapp:assembleDebug`
- **Desktop**: `./gradlew :composeApp:run`
- **Web (Wasm)**: `./gradlew :composeApp:wasmJsBrowserDevelopmentRun`
- **iOS**: 在 Xcode 中打开 `iosApp/iosApp.xcworkspace` 运行。

### Web Demo / GitHub Pages

Web Demo 复用桌面应用的 `latex-preview` 示例，并包含 KaTeX 字体资源。
预览界面、样例标题和说明统一使用英文，并移除 emoji，以减少首屏下载量。
数学公式渲染时再加载 KaTeX 字体。
请使用支持 WebAssembly GC 的新版浏览器。

本地开发运行 `./gradlew :composeApp:wasmJsBrowserDevelopmentRun`，
打开 Gradle 输出的 localhost 地址即可。

构建可部署的静态网站：

```bash
./gradlew :composeApp:wasmJsBrowserDistribution
```

完整网站（含 Wasm 和字体资源）输出到
`composeApp/build/dist/wasmJs/productionExecutable/`。
请通过 HTTP 服务访问该目录，不要直接双击 `index.html`。

[Web Demo 工作流](.github/workflows/demo.yml) 在 PR 中验证构建，
在推送到 `master` 或手动选择 `master` 运行时部署到 GitHub Pages。
首次部署前，在仓库 **Settings → Pages → Build and deployment → Source**
选择 **GitHub Actions**。部署成功后可访问
[在线 Demo](https://huarangmeng.github.io/latex/)。

### 运行测试

```bash
./run_parser_tests.sh
```

## 📊 功能覆盖

详细的功能支持列表及归入各章节的后续事项请参阅：[PARSER_COVERAGE_ANALYSIS.md](./latex-parser/PARSER_COVERAGE_ANALYSIS.md)

## 🙏 致谢

- [KaTeX](https://github.com/KaTeX/KaTeX) — 本项目使用 KaTeX v0.16.11 字体文件进行数学公式渲染；来源、署名和许可证详情见 [THIRD_PARTY_NOTICES.md](./THIRD_PARTY_NOTICES.md)。

## 💡 推荐项目

- [Markdown](https://github.com/huarangmeng/Markdown) — 同作者开发的 Kotlin Multiplatform Markdown 解析与渲染库。如果你的项目同时需要 LaTeX 和 Markdown 渲染能力，推荐一起使用！

## 📄 开源协议

本项目采用 MIT License 开源协议 - 详见 [LICENSE](LICENSE) 文件。

```
MIT License

Copyright (c) 2026 huarangmeng

特此免费授予任何获得本软件及相关文档文件（"软件"）副本的人不受限制地处理
软件的权利，包括但不限于使用、复制、修改、合并、发布、分发、再许可和/或
销售软件副本的权利，以及允许获得软件的人这样做，但须符合以下条件：

上述版权声明和本许可声明应包含在软件的所有副本或主要部分中。

本软件按"原样"提供，不提供任何形式的明示或暗示保证，包括但不限于对适销性、
特定用途的适用性和非侵权性的保证。在任何情况下，作者或版权持有人均不对
因软件或软件的使用或其他交易而产生的任何索赔、损害或其他责任承担责任，
无论是在合同诉讼、侵权行为还是其他方面。
```

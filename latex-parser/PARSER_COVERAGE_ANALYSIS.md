# LaTeX 解析器功能覆盖分析

## 公式兼容性补充

- Plain TeX 数学字符：`\surd` 为普通原子，`\ldotp`/`\colon` 为标点，`\doteq`、`\relbar`、`\Relbar` 为关系原子。`\joinrel` 为 `-3mu` 的关系间距，可用于 `\relbar\joinrel\rightarrow` 等箭头拼接。
- `\smallint` 使用固定的小型积分字形；`\intop`/`\ointop` 使用普通积分/环路积分字形。这三个命令默认上下限布局，可由 `\limits`/`\nolimits` 覆盖。
- `\skew{3}\hat{A}` 将重音向右移动 `1.5mu`，支持带正负号的分组参数；`\skew3\hat A` 也可用。`{n\brack k}` / `{n\brace k}` 为方括号/花括号包围的无横线分数。
- `\sp`/`\sb` 是上下标别名，支持宏展开和 `\let`；`\lq`/`\rq`、`\l`/`\L`、`\dag`/`\ddag` 同时可用于文本参数和独立字符。
- 文本重音 `\'`、`\``、`\^`、`\~`、`\=`、`\u`、`\.`、`\"`、`\r`、`\H`、`\v`、`\c`、`\t`、`\d`、`\b` 保留为 `TextAccent` 节点，支持访问者与 MathML，并复用 KaTeX 字体的独立重音字形排版，避免 Web 字体缺少组合字符时错位。
- 字体覆盖例外：KaTeX 未包含 U+0361 连音符及 `ł/Ł`；`\t` 采用字体内 `⌢` 字形按参数宽度缩放，`\l`/`\L` 采用字母加斜杠的组合回退。
- AST 兼容性：文本重音由组合字符文本改为 `TextAccent`；直接实现 `LatexVisitor` 的调用方需实现 `visitTextAccent`，继承基础访问者的调用方仍可自动遍历其内容。数学重音新增 `skewMu` 字段。
- AMS 符号补充 `\leqq`、`\gtreqless`、`\backepsilon`、`\lvertneqq`、`\npreceq`、`\upuparrows`。`\llbracket` 与 `\rrbracket` 可独立使用，也可随 `\left` / `\right` 或手动尺寸命令使用。
- `\dotsb`、`\dotsc`、`\dotsi`、`\dotsm`、`\dotso` 区分居中和基线省略号。`\argmax`、`\argmin` 在展示公式中默认使用上下限布局。
- 带标注的箭头包括 `\xrightleftharpoons`、`\xleftrightharpoons`、上下半箭头和双头箭头。参数格式为 `[下方]{上方}`。
- `\text{...}` 支持 `\AA`、`\textdegree`、`\textemdash`、`\textbackslash` 等字符和 `\'{e}`、`\c{c}` 等文本重音。
- 自动换行启用时，`\allowbreak` 提供候选断点，`\nobreak` 绑定相邻数学原子，`\newline` 直接换行。
- `array` 和 `tabular` 的 `*{n}{规格}` 可重复列规格，`@{}` 移除相邻列之间的间距。当前实现覆盖 `l/c/r`、竖线、空 `@{}` 与嵌套重复。
- `multlined` 可嵌在公式中，支持可选的垂直位置和宽度，如 `\begin{multlined}[b][8em]`。`\DeclarePairedDelimiterX` 支持带参数的定义体、`\delimsize`、星号自动伸缩与手动尺寸。
- `siunitx` 新增 `\numlist`、`\qtylist` 和单位的 `per-mode=symbol` / `per-mode=fraction` 子集。`xcolor` 支持基本命名颜色、已定义颜色和 RGB 十六进制颜色的百分比混合，如 `red!30!blue`、`red!30!blue!50`。
- `\mathcode` 支持十进制、八进制和十六进制赋值、局部作用域与 `\global`、数学原子类别、常见 TeX 字形槽位以及 `"8000` 数学活动字符。活动字符可用 `\def` 定义，作用限于数学模式。字体槽位兼容范围为直接字符槽位、OML 希腊字母及 OMS 的常用运算符。自定义字体寄存器与 catcode 仍在范围之外。

## 1. 基础结构

### ✅ 已支持
- ✅ 文本内容
- ✅ 分组 `{...}`、`\begingroup...\endgroup`、`\bgroup/\egroup`（含嵌套、源码范围与配对诊断）
- ✅ 分组内样式声明及自定义命令/环境定义的局部作用域，退出后恢复外层定义
- 范围：复用数学 `Group` 节点；不承诺完整 TeX 的参数扫描、透明数学组或跨宏体 token 展开语义
- ✅ 上标 `^`
- ✅ 下标 `_`
- ✅ 空格和换行
- ✅ 注释（词法层面）

### ❌ 缺失
- 无

**覆盖率**: 6/6 (100%)

---

## 2. 数学公式

### ✅ 已支持

#### 分数
- ✅ `\frac{分子}{分母}` 基础分数
- ✅ `\dfrac` 显示模式分数
- ✅ `\tfrac` 文本模式分数
- ✅ `\cfrac` 连分数
- ✅ `\binom{n}{k}` 二项式系数
- ✅ `\tbinom`, `\dbinom` 二项式系数样式变体
- ✅ `\genfrac{左}{右}{线宽}{样式}{分子}{分母}` 广义分数
- ✅ `\over`, `\atop`, `\choose`, `\above` TeX 中缀分数
- ✅ `\splitfrac`, `\splitdfrac` mathtools 分行分数

#### 根号
- ✅ `\sqrt{x}` 平方根
- ✅ `\sqrt[n]{x}` n次根

### ❌ 缺失
- 无

**覆盖率**: 7/7 (100%)

---

## 3. 符号系统

### ✅ 已支持

#### 希腊字母 (100+)
- ✅ 小写: α, β, γ, δ, ϵ, ζ, η, θ, ι, κ, λ, μ, ν, ξ, ο（含 `\omicron`）, π, ρ, σ, τ, υ, ϕ, χ, ψ, ω
- ✅ 大写: Γ, Δ, Θ, Λ, Ξ, Π, Σ, Υ, Φ, Ψ, Ω
- ✅ KaTeX 大写别名: `\Alpha`, `\Beta`, `\Epsilon`, `\Zeta`, `\Eta`, `\Iota`, `\Kappa`, `\Mu`, `\Nu`, `\Omicron`, `\Rho`, `\Tau`, `\Chi`
- ✅ 变体: ε/ϵ, θ/ϑ, π/ϖ, ρ/ϱ, σ/ς, φ/ϕ, `\varGamma`–`\varOmega`

#### 运算符
- ✅ 基础: +, −, ×, ÷, ±, ∓, ⋅, ∗, ⊕, ⊗, ⊖, ⊘, ⊙
- ✅ 数学模式 ASCII `-` 映射到 `Symbol("minus", "−")`（U+2212），覆盖二元、一元及上下标；保留源位置、文本连字符和显式 `\mathcode` 覆盖
- ✅ Unicode 运算符和 `*`、`!` 独立分词，保留源码范围，支持与命令形式一致的数学原子分类
- ✅ `SpaceType.SOURCE` 区分普通源码空白和显式空格；数学渲染及 MathML 忽略源码空白，文本内容保留空格
- ✅ `SpaceType.NON_BREAKING` 保留 `~` 的显式宽度和不换行约束
- ✅ 颜色、数学样式和字号声明不引入额外普通分组，也不丢弃显式空格；真实花括号分组仍保留语义
- ✅ 关系: =, ≠, <, >, ≤, ≥, ≈, ≡, ∼, ≃, ≅, ≪, ≫
- ✅ mathtools 定义关系: `\coloneqq`, `\eqqcolon`, `\dblcolon`
- ✅ 集合: ∈, ∉, ⊂, ⊃, ⊆, ⊇, ∪, ∩, ∅, ℕ, ℤ, ℚ, ℝ, ℂ
- ✅ 逻辑: ∧, ∨, ¬, ⇒, ⇔, ∀, ∃
- ✅ 箭头: →, ←, ↔, ⇒, ⇐, ⇔, ↑, ↓, ↕, ↗, ↖, ↪, ↩
- ✅ 箭头简写: `\to` (等同于 `\rightarrow`)
- ✅ 鱼叉箭头: ↼, ↽, ⇀, ⇁

#### 否定修饰
- ✅ `\not=` 否定等号
- ✅ `\not\in` 否定属于
- ✅ `\not\subset` 否定子集（给关系符号加斜线表示否定）

#### 省略号
- ✅ `\ldots` 底部省略号 …
- ✅ `\cdots` 居中省略号 ⋯
- ✅ `\vdots` 垂直省略号 ⋮
- ✅ `\ddots` 对角省略号 ⋱
- ✅ `\dots` 自适应省略号（根据上下文自动选择 `\ldots` 或 `\cdots`）

#### 特殊符号
- ✅ 无穷: ∞
- ✅ 其他: ∂, ∇, ℓ, ℏ, ℜ, ℑ, ∠, ∟, ⊥, ∥, △

#### AMS 否定关系符号
- ✅ `\nleq`, `\ngeq` 否定不等式
- ✅ `\nsubseteq`, `\nsupseteq` 否定集合关系
- ✅ `\nprec`, `\nsucc` 否定序关系
- ✅ `\ncong`, `\nsim` 否定相似/全等
- ✅ `\nmid`, `\nparallel` 否定整除/平行
- ✅ `\nvdash`, `\nvDash`, `\nVdash`, `\nVDash` 否定推导
- ✅ `\ntriangleleft`, `\ntriangleright`, `\ntrianglelefteq`, `\ntrianglerighteq` 否定三角关系
- ✅ `\nless`, `\ngtr` 否定比较
- ✅ `\leqslant`, `\geqslant` 等 AMS 额外关系符号
- ✅ `\vDash`, `\Vdash`, `\Vvdash`, `\models` 逻辑推导

#### AMS 额外常用符号
- ✅ `\checkmark` ✓, `\complement` ∁, `\eth` ð, `\mho` ℧
- ✅ `\twoheadrightarrow` ↠, `\twoheadleftarrow` ↞ 双头箭头
- ✅ `\leftleftarrows`, `\rightrightarrows`, `\leftrightarrows`, `\rightleftarrows` 双线箭头
- ✅ `\curvearrowright`, `\curvearrowleft`, `\circlearrowright`, `\circlearrowleft` 弯曲箭头
- ✅ `\lessdot`, `\gtrdot`, `\lll`, `\ggg` 特殊关系
- ✅ `\blacksquare`, `\square`, `\lozenge`, `\blacktriangle`, `\blacktriangledown` 几何符号
- ✅ `\aleph`, `\beth`, `\gimel`, `\daleth` 希伯来字母
- ✅ `\angle`, `\measuredangle`, `\sphericalangle` 角度符号

### ❌ 缺失
- 无

**覆盖率**: 130+/130+ (100%)

---

## 4. 大型运算符

### ✅ 已支持
- ✅ `\sum` 求和 Σ
- ✅ `\prod` 乘积 ∏
- ✅ `\int` 积分 ∫
- ✅ `\oint` 环路积分 ∮
- ✅ `\iint` 二重积分 ∬
- ✅ `\iiint` 三重积分 ∭
- ✅ `\bigcup` 大并集 ⋃
- ✅ `\bigcap` 大交集 ⋂
- ✅ `\bigvee` 大析取 ⋁
- ✅ `\bigwedge` 大合取 ⋀
- ✅ `\coprod` 余积 ∐
- ✅ `\bigoplus` 大直和 ⨁
- ✅ `\bigotimes` 大张量积 ⨂
- ✅ `\bigsqcup` 大方并 ⨆
- ✅ `\bigodot` 大圆点积 ⨀
- ✅ `\biguplus` 大多重并 ⨄
- ✅ `\lim` 极限
- ✅ `\max`, `\min` 最大值/最小值
- ✅ `\sup`, `\inf` 上确界/下确界
- ✅ `\limsup`, `\liminf` 上极限/下极限
- ✅ `\operatorname{名称}` / `\operatorname*{名称}` 自定义运算符（正体渲染，星号或 `\limits` 控制 display 上下限）
- ✅ `\DeclareMathOperator{\Tr}{Tr}` 声明式运算符定义（前言中定义自定义运算符）
- ✅ `\mathop{内容}` 将任意内容标记为大型运算符（可带上下限）

#### 数学类代码（原子间距控制）
- ✅ `\mathord{内容}` 强制归类为普通符号（Ord）
- ✅ `\mathbin{内容}` 强制归类为二元运算符（Bin）
- ✅ `\mathrel{内容}` 强制归类为关系符号（Rel）
- ✅ `\mathopen{内容}` 强制归类为开定界符（Open）
- ✅ `\mathclose{内容}` 强制归类为闭定界符（Close）
- ✅ `\mathpunct{内容}` 强制归类为标点（Punct）
- ✅ `\mathinner{内容}` 强制归类为内部原子（Inner）
- 说明：这些命令改变内容子公式所属的 TeX 原子类，从而影响与相邻原子之间的数学间距（参见 TeXbook 第 18 章间距表）。渲染器 `MathSpacing` 会依据显式类代码计算间距。

#### 多行下标条件
- ✅ `\substack{i<n \\ j<m}` 大型运算符上下限排列多行条件

#### 取模运算符
- ✅ `\bmod` 二元取模运算符（如 `a \bmod b`，渲染为 "a mod b"）
- ✅ `\pmod{n}` 括号取模（如 `a \equiv b \pmod{n}`，渲染为 "(mod n)"）
- ✅ `\mod` 取模运算符（如 `a \mod b`，渲染为 "mod b"，间距更宽）

### ❌ 缺失
- 无

**覆盖率**: 28/28 (100%) ✅

---

## 5. 矩阵

### ✅ 已支持
- ✅ `matrix` 无括号矩阵
- ✅ `pmatrix` 圆括号矩阵 ()
- ✅ `bmatrix` 方括号矩阵 []
- ✅ `Bmatrix` 花括号矩阵 {}
- ✅ `vmatrix` 单竖线矩阵 ||
- ✅ `Vmatrix` 双竖线矩阵 ||||
- ✅ `smallmatrix` 小矩阵（用于行内公式）
- ✅ `array` 数组环境（更通用的表格）
- ✅ `matrix*`, `pmatrix*`, `bmatrix*`, `Bmatrix*`, `vmatrix*`, `Vmatrix*` 及 `[l|c|r]` 对齐
- ✅ `smallmatrix*`, `subarray` 紧凑矩阵环境
- ✅ `\arraystretch`、`\arraycolsep`、`\setlength{\arraycolsep}{...}` 控制行列间距，`\hdashline` 绘制虚线；同步布局与导出。
- ✅ AMS `CD` 矩形交换图支持 `@>`、`@<`、`@A`、`@V`，各带两个可为空的标签，先识别标签边界再展开宏。支持 `@)`、`@(`、`@=`、`@|`、`@\vert`、`@.` 和 `\\[长度]` 行距，以及有作用域的 `\minCDarrowwidth` 直赋及 `\setlength`。行尾横向连接符或 `&` 后缺少对象时报告诊断并继续解析下一行，可用 `{}` 显式留空。斜箭头和 TikZ 在支持范围之外。

### ❌ 缺失
- 无

**覆盖率**: 8/8 (100%)

---

## 6. 括号和分隔符

### ✅ 已支持

#### 自动伸缩括号
- ✅ `\left( ... \right)` 自动伸缩圆括号
- ✅ `\left[ ... \right]` 方括号
- ✅ `\left\{ ... \right\}` 花括号
- ✅ `\left| ... \right|` 竖线
- ✅ `\left\langle ... \right\rangle` 尖括号 ⟨⟩
- ✅ `\left\lfloor ... \right\rfloor` 下取整 ⌊⌋
- ✅ `\left\lceil ... \right\rceil` 上取整 ⌈⌉
- ✅ `\left\lvert ... \right\rvert` 单竖线（同 `|`）
- ✅ `\left\lVert ... \right\rVert` 双竖线（同 `‖`）
- ✅ `\left\lbrace ... \right\rbrace` 花括号别名（同 `\left\{ ... \right\}`）

#### 不对称分隔符
- ✅ `\left. ... \right|` 不对称分隔符（求值符号）
- ✅ `\left\{ ... \right.` 左侧分段函数
- ✅ `.` 表示不显示该侧分隔符

#### 手动大小控制
- ✅ `\big(` 小括号 (1.2x)
- ✅ `\Big[` 中括号 (1.8x)
- ✅ `\bigg\{` 大括号 (2.4x)
- ✅ `\Bigg|` 特大竖线 (3.0x)
- ✅ `\bigl`, `\bigr`, `\bigm` 方向后缀支持
- ✅ `\big\lvert`, `\big\rvert`, `\big\lVert`, `\big\rVert` 竖线变体手动大小
- ✅ 支持所有括号类型：`()`, `[]`, `\{\}`, `||`, `⟨⟩`, `⌊⌋`, `⌈⌉`
- ✅ `\middle` 左右定界符之间的中间分隔符

### ❌ 缺失
- 无

**覆盖率**: 11/11 (100%) ✅

---

## 7. 装饰符号

### ✅ 已支持
- ✅ `\hat{x}` 帽子 x̂
- ✅ `\tilde{x}` 波浪线 x̃
- ✅ `\widetilde{ABC}` 独立 `WIDETILDE` 宽波浪语义；保留 `TILDE`，新枚举值追加于末尾以维持旧 ordinal。MathML 输出可伸缩重音，无障碍描述区分宽波浪；AST 打印保留类型，编辑器以原始 LaTeX 源码回写并重解析（AST 调试打印不是 LaTeX 序列化器）。渲染默认复用矢量波浪路径，不依赖字体变体。
- ✅ `\bar{x}` 上划线 x̄
- ✅ `\overline{AB}` 长上划线
- ✅ `\underline{text}` 下划线
- ✅ `\dot{x}` 单点 ẋ
- ✅ `\ddot{x}` 双点 ẍ
- ✅ `\dddot{x}` 三点
- ✅ `\grave{x}` 重音符
- ✅ `\acute{x}` 锐音符
- ✅ `\check{x}` 抑扬符 ˇ
- ✅ `\breve{x}` 短音符 ˘
- ✅ `\ring{x}` / `\mathring{x}` 圆圈 ˚
- ✅ `\vec{v}` 向量箭头 v⃗
- ✅ `\overbrace{...}` 上大括号
- ✅ `\underbrace{...}` 下大括号
- ✅ `\widehat{ABC}` 宽帽子
- ✅ `\overrightarrow{AB}` 上箭头
- ✅ `\overleftarrow{AB}` 左上箭头
- ✅ `\cancel{x}` 取消线
- ✅ `\bcancel{x}` 反向取消线（从左下到右上）
- ✅ `\xcancel{x}` 交叉取消线（双对角线）
- ✅ `\xrightarrow{f}` 可扩展右箭头
- ✅ `\xleftarrow{g}` 可扩展左箭头
- ✅ `\xrightarrow[下]{上}` 带上下标的箭头
- ✅ `\xhookrightarrow{f}` 可扩展钩右箭头
- ✅ `\xhookleftarrow{g}` 可扩展钩左箭头
- ✅ `\xRightarrow{f}` 可扩展双线右箭头
- ✅ `\xLeftarrow{g}` 可扩展双线左箭头
- ✅ `\xLeftrightarrow{h}` 可扩展双线双向箭头
- ✅ `\xmapsto{f}` 可扩展映射箭头
- ✅ `\xlongequal[下]{上}` 可扩展长等号，支持上下标注
- ✅ `\overset{上}{基础}` 上堆叠
- ✅ `\underset{下}{基础}` 下堆叠
- ✅ `\stackrel{上}{基础}` 上下堆叠（同 overset）
- ✅ `\underbrace{x+y}_{text}` 下大括号带下方标注文本
- ✅ `\overbrace{a+b}^{text}` 上大括号带上方标注文本
- ✅ `\overbracket{x+y}` 上方括号标注
- ✅ `\underbracket{a+b}` 下方括号标注
- ✅ `\widecheck`, `\overparen`, `\underparen` 宽重音与圆括弧装饰
- ✅ `\overleftrightarrow`, `\underleftarrow`, `\underrightarrow` 箭头装饰

### ❌ 缺失
- 无

**覆盖率**: 36/36 (100%) ✅

---

## 8. 字体样式

字体资源由 renderer 在运行时自动加载，无需手动初始化；可选 KaTeX 模块缺失或加载失败时回退系统字体，进程内不再重试。此行为不改变下列命令的解析支持；系统字体的字形与排版效果可能不同。

### ✅ 已支持
- ✅ `\mathbf{x}` 粗体
- ✅ `\mathit{x}` 斜体
- ✅ `\mathrm{x}` 罗马体
- ✅ `\mathsf{x}` 无衬线体
- ✅ `\mathtt{x}` 等宽体
- ✅ `\mathbb{R}` 黑板粗体 ℝ
- ✅ 数集简写 `\N`、`\Z`、`\R`、`\Complex` 及 `\natnums`、`\reals`、`\Reals`、`\cnums`
- ✅ `\char` 支持十进制、八进制、十六进制和反引号字符编码；`\hbox`、`\hskip`、`\mskip`、`\nobreakspace` 复用文本和间距节点
- ✅ `\centernot`、`\slashed`、`\ddddot`、`\textcircled`、`\sout` 支持叠加斜线、四点重音、圈注和删除线
- ✅ `prooftree` 支持公理、一至五前提的推理、左右标签、结论方向及推理线样式
- ✅ `\set`、`\Set` 只替换第一个集合条件分隔符，`\vcenter` 以数学轴居中，`\angl` 和 `\phase` 绘制专用边框
- ✅ `\mathnormal`、`\sixptsize` 和 `\TeX`、`\LaTeX`、`\KaTeX` 标志，复合冒号关系、成对箭头和带装饰的极限记号
- ✅ `\futurelet` 和 `\@ifnextchar` 等分词分支控制，`\message`、`\errmessage` 分别产生信息和错误诊断
- ✅ `\includegraphics` 保留图片尺寸和替代文字，`\htmlClass`、`\htmlId`、`\htmlData` 导出元数据，`\htmlStyle` 处理颜色声明
- ✅ `\mathfrak{g}` 哥特体
- ✅ `\mathcal{F}` 花体
- ✅ `\mathscr{L}` 手写体
- ✅ `\boldsymbol{α}` 粗体符号
- ✅ `\bm{α}` 粗体符号简写
- ✅ `\text{普通文本}` 文本模式
- ✅ `\mbox{文本}` mbox模式
- ✅ `\text` / `\mbox` 保留嵌套样式与行内数学；`\verb` / `\verb*` 保留逐字内容。
- ✅ `\symbf{x}` Unicode 数学粗体符号（同 `\boldsymbol`）
- ✅ `\symit{x}` Unicode 数学斜体
- ✅ `\symsf{x}` Unicode 数学无衬线体
- ✅ `\symrm{x}` Unicode 数学罗马体
- ✅ `\textnormal`, `\textup`, `\textmd`, `\textsc`, `\textsl`, `\emph` 文本样式命令
- ✅ `\textsc{...}` 对参数应用小型大写样式；`\sc` / `\scshape` 在当前分组内声明该样式。
- ✅ `\rmfamily` / `\sffamily` / `\ttfamily`、`\bfseries` / `\mdseries`、`\itshape` / `\slshape` / `\upshape` 按属性叠加。
- ✅ `\textulc{...}` / `\ulcshape` 恢复正常大小写，`\normalshape` 恢复默认字形，`\textnormal{...}` / `\normalfont` 恢复默认字体。
- ✅ `\textup{...}` / `\upshape` 取消直立小型大写，或先将倾斜的小型大写切换为直立小型大写。
- ✅ `\emph{...}` / `\em` 支持默认嵌套强调。旧式字体声明在文本模式先恢复默认字体，再应用各自属性。
- ✅ `\textsw{...}` / `\swshape` 与 `\textssc{...}` / `\sscshape` 支持语法和字体回退，分别使用斜体和普通小型大写。
- ✅ `\tiny` / `\scriptsize` / `\footnotesize` / `\small` / `\normalsize`
- ✅ `\large` / `\Large` / `\LARGE` / `\huge` / `\Huge`

### ❌ 缺失
- 无

**覆盖率**: 27/27 (100%) ✅

---

## 9. 数学模式切换

### ✅ 已支持
- ✅ `\displaystyle` 显示模式（最大，用于独立公式）
- ✅ `\textstyle` 文本模式（正常大小）
- ✅ `\mathchoice{D}{T}{S}{SS}` / `\mathpalette` 按实际数学样式选择内容，覆盖渲染、MathML 和无障碍输出。
- ✅ `\scriptstyle` 脚本模式（上下标大小）
- ✅ `\scriptscriptstyle` 小脚本模式（二级上下标大小）
- ✅ `\cramped{...}`、`\cramped[\scriptstyle]{...}`（mathtools），以及四种 LuaTeX `\cramped...style` 声明
- ✅ `$...$` 行内数学模式（嵌入文本中的公式，使用 textstyle）
- ✅ `$$...$$` 展示数学模式（独立行公式，使用 displaystyle）

**特性说明：**
- 支持字体大小切换：displaystyle (1.0x) → textstyle (1.0x) → scriptstyle (0.7x) → scriptscriptstyle (0.5x)
- **大型运算符智能适配**：
  - displaystyle (fontSize ≥ 16)：求和符号放大 1.5x，上下标在**正上下方**
  - textstyle/scriptstyle (fontSize < 16)：求和符号保持 1.0x，上下标在**右侧**（节省空间）
  - 积分符号始终使用右侧模式

**使用示例：**
```latex
% displaystyle: 求和符号放大，上下标在上下方
\displaystyle{\sum_{i=1}^{n}}

% scriptstyle: 求和符号正常大小，上下标在右侧
\scriptstyle{\sum_{i=1}^{n}}

% 在分数中使用 displaystyle 使求和符号变大
\frac{\displaystyle{\sum_{i=1}^{n}}}{n}

% 求和符号作为上标时自动切换为紧凑模式
x^{\sum_{i=1}^{n}}
```

**覆盖率**: 6/6 (100%) ✅

---

## 10. 空格控制
    
### ✅ 已支持
- ✅ `\,` 细空格 (1/6 em)
- ✅ `\:` 中等空格 (2/9 em)
- ✅ `\;` 粗空格 (5/18 em)
- ✅ `\quad` quad空格 (1 em)
- ✅ `\qquad` 双quad空格 (2 em)
- ✅ 普通空格
- ✅ `\!` 负空格
- ✅ `\space`, `\thinspace`, `\medspace`, `\thickspace` 命名空格
- ✅ `\enspace`, `\enskip` 半方空格
- ✅ `\negthinspace`, `\negmedspace`, `\negthickspace` 负空格
- ✅ `\>` 中等空格别名
- ✅ `\hspace{1cm}` 自定义空格
- ✅ `\kern`, `\mkern` TeX 尺寸空格（含 `mu` 单位）
- ✅ `\allowbreak` 可断行提示
- ✅ `\{`, `\}`, `\$`, `\%`, `\#`, `\&`, `\_` 转义特殊字符；`\|` 双竖线（同 `\Vert`）
    
### ❌ 缺失
- 无
    
**覆盖率**: 13/13 (100%)

---

## 11. 环境

### ✅ 已支持
- ✅ `equation` 公式编号环境
- ✅ `displaymath` 展示数学环境
- ✅ `align`, `aligned` 对齐环境
- ✅ `gather`, `gathered` 居中环境
- ✅ `cases` 分段函数（`表达式 & 条件` 两列保持输入顺序，均左对齐，不自动插入 `if`）
- ✅ `split` 分割环境（用于单个方程内的多行分割）
- ✅ `multline` 多行环境（第一行左对齐,最后一行右对齐,中间行居中）
- ✅ `eqnarray` 方程数组（旧式语法,三列结构）
- ✅ `subequations` 子方程环境（用于相关方程组编号）
- ✅ `tabular` 文本模式表格（支持 l/c/r 列对齐）

#### 星号环境变体（无编号）
- ✅ `align*` 无编号对齐环境
- ✅ `equation*` 无编号公式环境
- ✅ `gather*` 无编号居中环境
- ✅ `multline*` 无编号多行环境
- ✅ `eqnarray*` 无编号方程数组

#### cases 变体环境
- ✅ `dcases` displaystyle cases（mathtools 包）
- ✅ `rcases` 右花括号 cases（mathtools 包）

#### 其他对齐环境
- ✅ `flalign`, `flalign*` 全宽对齐环境
- ✅ `alignat`, `alignat*` 指定列数对齐环境
- ✅ `alignedat` 内嵌指定列数对齐环境
- ✅ `subarray` 紧凑数组环境
- ✅ 矩阵星号变体及 `[l|c|r]` 列对齐
- ✅ `cases*`, `dcases*`, `rcases*` 星号变体
- ✅ `\cr`, `\notag`, `\nonumber`, `\intertext`, `\shortintertext` 行控制命令

#### 公式自动编号
- ✅ 自动编号计数器（equation/align/gather/multline/eqnarray 非星号变体自增）
- ✅ `\ref`/`\eqref` 渲染为实际编号
- ✅ 有 `\tag` 时跳过自动编号
- ✅ 星号环境（`equation*` 等）不参与编号

### 🛣 后续规划
- `enumerate` / `itemize` 基础列表环境

### ❌ 缺失
- 无

**覆盖率**: 21/21 (100%)

---

## 12. 颜色与背景色

### ✅ 已支持

#### 颜色命令
- ✅ `\color{red} a+b` 声明颜色，作用到当前组结束；`\textcolor` 只作用于参数。
- ✅ `\definecolor` / `\colorlet` 定义与复制局部命名颜色，支持 HTML/RGB/rgb/gray 模型及 `\color[model]{...}`。
- ✅ `\textcolor{red}{文本}` 文本颜色
- ✅ 支持常见颜色名称: red, blue, green, yellow, orange, purple, cyan, magenta, pink, brown, lime, navy, teal, violet
- ✅ 支持十六进制颜色: `\color{#FF5733}{文本}`

#### 背景色
- ✅ `\colorbox{color}{text}` 背景色（给文本加背景色）
- ✅ `\fcolorbox{borderColor}{bgColor}{text}` 带边框的背景色

### ❌ 缺失
- 完整 xcolor 混色语言。

---

## 13. 化学公式

### ✅ 已支持
- ✅ `\ce{H2O}` 化学式（基础分子）
- ✅ `\ce{H2SO4}` 化学式（多原子）
- ✅ `\ce{Na+}` 离子（正离子）
- ✅ `\ce{SO4^{2-}}` 离子（负离子，带电荷标注）
- ✅ `\ce{Fe^{3+}}` 离子（多价离子）
- ✅ `\ce{A + B -> C}` 化学反应（单向箭头 `→`）
- ✅ `\ce{A <- B}` 化学反应（左箭头 `←`）
- ✅ `\ce{A <-> B}` 化学反应（可逆箭头 `↔`）
- ✅ `\ce{A => B}` 化学反应（双线箭头 `⇒`）
- ✅ `\ce{A <=> B}` 化学平衡（双线可逆箭头 `⇔`）
- ✅ 系数解析（如 `\ce{2H2 + O2 -> 2H2O}`）
- ✅ 上标和下标混合（如 `\ce{^{235}_{92}U}`）
- ✅ 复杂配合物（如 `\ce{[Cu(NH3)4]^{2+}}`）
- ✅ 反应箭头 `[上方][下方]` 条件与催化剂标注
- ✅ 单键、双键、三键、芳香键以及 `\bond{...}`
- ✅ `\pu{...}` 物理单位写法

### ❌ 缺失
- 无

**覆盖率**: 13/13 (100%) ✅

---

## 14. 标签、引用与公式标签

### ✅ 已支持

#### 标签与引用
- ✅ `\label{eq:1}` 标签定义（不参与渲染）
- ✅ `\ref{eq:1}` 引用标签（渲染为实际编号）
- ✅ `\eqref{eq:1}` 公式引用（渲染为带括号的实际编号）

#### 公式标签
- ✅ `\tag{1}` 公式编号标签（右侧显示 `(1)`）
- ✅ `\tag*{A}` 无括号公式标签（右侧显示 `A`）

### ❌ 缺失
- 无

**覆盖率**: 5/5 (100%) ✅

---

## 15. 自定义命令与宏定义

### ✅ 已支持
- ✅ `\newcommand{\R}{\mathbb{R}}` 自定义命令定义
- ✅ `\newcommand{\diff}[1]{\frac{d}{d#1}}` 单参数命令
- ✅ `\newcommand{\pdiff}[2]{\frac{\partial #1}{\partial #2}}` 多参数命令
- ✅ `\newcommand{\cmd}[2][default]{body}` 可选参数默认值（第一个参数可省略）
- ✅ `\renewcommand{\cmd}{def}` 重定义已有命令（语法同 `\newcommand`）
- ✅ `\def\name{body}` TeX 原始宏定义
- ✅ `\def\name#1#2{body}` 带参数的 TeX 宏定义
- ✅ `\newenvironment{name}[args]{begin-def}{end-def}` 自定义环境定义
- ✅ `\renewenvironment{name}{begin-def}{end-def}` 重定义环境
- ✅ `\DeclarePairedDelimiter` 配对定界符定义，支持 `*` 与 `[size]` 调用形式

**展开与作用域：**
- 宏体保存原始 token，调用时展开；支持前向引用、分隔参数、局部与全局定义。
- 支持 `\providecommand`、定义星号形式、`\let`、`\relax`、`\gdef/\edef/\xdef`、`\global`。
- 支持 `\expandafter`、`\noexpand`、`\csname`、`\ifdefined`、`\ifx`，以及跨宏体分组配对。
- 支持 `\DeclareMathOperator*` 的 display 上下限，自定义环境的星号定义及起止体跨宏分组。

### 定义节点 API 与支持边界

`LatexNode.NewCommand.definition` 和 `NewEnvironment.beginDef/endDef` 现在保存 `List<LatexToken>`，不再是 `List<LatexNode>`。声明没有可渲染子节点；需要检查定义内容的调用方应读取 token。`CustomCommand` / `CustomEnvironment` 同样改为保存 token 定义。这里没有保留双份数据或兼容转换。

星号宏定义可识别，但本库没有 TeX 的段落 token/long 参数模型。颜色不覆盖完整 xcolor 混色语言，长度赋值覆盖 `\arraycolsep` 和 `\minCDarrowwidth`；不支持 catcode、寄存器运算、文件输入或完整 TeX 条件指令集。不能用命令数量宣称完整 TeX 兼容率。

### 展开机制与资源边界

沿用 `Tokenizer → Parser → AST → Visitors / Renderer`，在现有 token stream 中按需展开，不引入独立 Expander 或第二条解析链路。

- 定义体只保存 token，不提前生成 AST，也不保留旧 AST 替换实现。
- 普通公式不创建展开队列；缓存当前 token，展开结果前置到双端队列，不搬移剩余输入。
- 定义表首次写入时创建；分组记录实际修改项，不复制整张定义表。分隔参数顺序扫描文本，数学样式分支直接取字段。
- 增量分词沿现有 token 合并循环跟踪定义依赖。涉及定义、条件或状态声明的编辑复用 token，但使独立 AST 片段失效并重新解析；普通输入保留局部 AST 复用。
- 展开上限为 10,000 次、100,000 个输出 token；递归展开控制深度为 256，宏展开时分组深度为 128。超限报告 `MACRO_ERROR`，不会切换到另一种解释方式。

基准运行方式见 [测试覆盖报告](TEST_COVERAGE.md)。语义对照参考 [KaTeX 支持功能](https://katex.org/docs/supported)及 [TeX by Topic](https://ctan.math.illinois.edu/info/texbytopic/TeXbyTopic.pdf)。

---

## 16. 特殊效果与布局控制

### ✅ 已支持

#### 方框与通用 menclose 围框
- ✅ `\boxed{E = mc^2}` 方框（在公式周围绘制矩形边框）
- ✅ `\fbox{text}` 文本模式方框（同 `\boxed` 但使用 FBOX 样式）
- ✅ `\enclose{circle}{x}` 通用围框/圈注（对应 MathML `<menclose>`）
- ✅ `\circled{1}` 圆圈标注简写
- ✅ `\Aboxed{...}` mathtools 对齐方框
- ✅ 支持 menclose notation 子集：`box`, `roundedbox`, `circle`
- ✅ 支持边线 notation：`left`, `right`, `top`, `bottom`
- ✅ 支持删除线 notation：`updiagonalstrike`, `downdiagonalstrike`, `verticalstrike`, `horizontalstrike`
- ✅ 支持组合 notation：如 `\enclose{circle,box}{x}`、`\enclose{updiagonalstrike downdiagonalstrike}{x}`
- ✅ 支持可选 attributes 子集：`mathcolor`, `mathbackground`

#### 幻影与间距控制
- ✅ `\phantom{x}` 幻影空间（占据空间但不显示内容，用于对齐）
- ✅ `\smash{x}` 高度压缩（绘制内容但不占据垂直空间）
- ✅ `\vphantom{x}` 垂直幻影（只占据垂直空间，宽度为零）
- ✅ `\hphantom{x}` 水平幻影（只占据水平空间，高度为零）
- ✅ `\mathstrut` 数学支架（保留 `(` 的高度和深度，宽度为零）

#### 零宽叠加
- ✅ `\mathclap{内容}` 零宽居中叠加（绘制内容但宽度为0，内容居中对齐）
- ✅ `\mathllap{内容}` 零宽左叠加（内容向左扩展）
- ✅ `\mathrlap{内容}` 零宽右叠加（内容向右扩展）
- ✅ `\clap`, `\llap`, `\rlap` 文本模式别名

#### 尺寸与对齐控制
- ✅ `\raisebox`, `\rule` TeX 尺寸布局
- ✅ `\MoveEqLeft` mathtools 方程左移

### 🛣 后续规划
- `\includegraphics` 简化子集（由调用方提供图片及宽高）

### ❌ 缺失
- 无

**覆盖率**: 17/17 (100%) ✅

---

## 17. 高级标注

### ✅ 已支持

#### 超链接
- ✅ `\href` 和 `\url` 的花括号 URL 参数保留 `%20`、`$`、`#` 等字面字符
- ✅ `\href{url}{text}` 超链接（蓝色下划线渲染，支持点击回调）
- ✅ `\url{url}` URL 链接（显示 URL 文本，蓝色下划线渲染）

#### 四角标注与前置上下标
- ✅ `\sideset{_a^b}{_c^d}{\sum}` 大型运算符四角上下标
- ✅ `\prescript{A}{Z}{X}` 前置上下标（同位素标记，原子前方标注质量数和原子序数）

#### 张量/指标
- ✅ `\tensor{T}{^a_b^c}` 张量指标排列
- ✅ `\indices{^a_b}` 独立指标（无基础符号）

### ❌ 缺失
- 无

**覆盖率**: 6/6 (100%) ✅

---

## 18. API 与工程能力

### ✅ 已支持
- ✅ `onNodeClick` 交互式子表达式回调（点击公式子部分触发回调，返回 SourceRange）
- ✅ `contentDescription` AccessibilityVisitor：MathSpeak 风格的屏幕阅读器描述
- ✅ `highlight API` HighlightConfig + HighlightRange 支持子表达式视觉高亮
- ✅ `conversion API` MathMLVisitor：Presentation MathML 输出
- ✅ `animation API` AnimatedLatex 组件：crossfade / slide / fade+slide 过渡
- ✅ `export API` rememberLatexExporter()：渲染结果导出为 PNG/JPEG/WEBP 光栅图片或 SVG 原生矢量格式；SVG 支持字形 PATH/TEXT 模式、透明背景和统一 viewBox
- ✅ `measure / inline content API` rememberLatexMeasurer()：支持预测量公式精确渲染尺寸；`LatexMeasurerState.inlineContent()` 进一步封装 `Placeholder` 和渲染内容，可配合 Compose `appendInlineContent()` 与普通 `Text` 实现富文本公式混排，适用于聊天、笔记等行内公式场景
- ✅ `cursor/input API` 所见即所得编辑器支持（位于 `latex-renderer/editor/` 子包）
- ✅ `diagnostics API` parseWithDiagnostics()：结构化诊断（8 种分类，按严重级别过滤）
- ✅ 错误指示渲染：用 `errorColor` 标记无法识别的命令，而非静默降级
- ✅ `NodeLayout 缓存` LayoutCache：相同 AST 子树 + 相同 RenderContext → 复用 layout，LRU 淘汰策略，避免重复测量（长公式、编辑器实时预览）
- ✅ `增量测量` IncrementalLatexParser + LayoutCache 协同：AST 部分变更时未变更前缀子树自动命中缓存，仅重新测量受影响节点（WYSIWYG 编辑器实时渲染）
- ✅ `基准测试套件` kotlinx-benchmark/JMH：标准化 benchmark 覆盖解析速度、测量速度、缓存冷热对比、增量测量端到端性能（持续集成回归检测）

### 🛣 后续规划
- Path 缓存池与超长文档可视区域虚拟化
- LaTeX → Unicode 近似纯文本转换
- 编辑器语法补全、括号匹配与诊断修正建议
- 剪贴板、公式比较/Diff、AST 序列化能力
- 更多预定义渲染主题

### ❌ 缺失
- 无

**覆盖率**: 14/14 (100%) ✅

---

## 📊 总体覆盖率

| 类别 | 已支持 | 缺失 | 覆盖率 |
|-----|--------|------|--------|
| 基础结构 | 6/6 | 0 | 100% |
| 数学公式 | 7/7 | 0 | 100% |
| 符号系统 | 130+/130+ | 0 | 100% |
| 大型运算符 | 28/28 | 0 | 100% |
| 矩阵 | 8/8 | 0 | 100% |
| 括号分隔符 | 11/11 | 0 | 100% |
| 装饰符号 | 36/36 | 0 | 100% |
| 字体样式 | 17/17 | 0 | 100% |
| 数学模式切换 | 6/6 | 0 | 100% |
| 空格控制 | 8/8 | 0 | 100% |
| 环境 | 21/21 | 0 | 100% |
| 颜色与背景色 | 6/6 | 0 | 100% |
| 化学公式 | 13/13 | 0 | 100% |
| 标签与引用 | 5/5 | 0 | 100% |
| 自定义命令 | 9/9 | 0 | 100% |
| 特殊效果与布局 | 17/17 | 0 | 100% |
| 高级标注 | 6/6 | 0 | 100% |
| API 与工程能力 | 13/13 | 0 | 100% |
| 章节结构 | 6/6 | 0 | 100% |
| RTL 文本方向 | 7/7 | 0 | 100% |
| physics / siunitx 常用子集 | 高频子集 | 0 | 已覆盖 |
| mathtools / TeX 兼容语法 | 高频子集 | 0 | 已覆盖 |
| **总体** | **450+** | **0** | **100%** |

---

## 🎯 结论

当前解析器已覆盖数学公式核心功能及常用宏包高频子集，包含 450+ 项已实现语法。

**核心能力一览**：
- 完整的数学排版基础（分数、根号、上下标、矩阵、括号、装饰符号）
- 130+ 数学符号（希腊字母、运算符、关系符、箭头、AMS 扩展）
- 28 种大型运算符（含智能 displaystyle/textstyle 布局适配）
- 21 种环境（equation/align/gather/cases/multline 等，含星号变体和自动编号）
- 化学公式（`\ce{...}`，支持分子、离子、反应箭头）
- 自定义宏（`\newcommand`/`\renewcommand`/`\def`/`\newenvironment`/`\renewenvironment`，支持可选参数默认值）
- 章节结构命令（`\section`/`\subsection`/`\subsubsection`/`\paragraph`/`\subparagraph`，含星号变体）
- 丰富的 API（交互点击、可访问性、高亮、MathML 转换、动画、图片导出、编辑器集成、结构化诊断）

**推荐用于**：数学教科书排版、学术论文公式、物理公式、化学方程式、数学笔记、多行方程组、无障碍场景、公式高亮标注。

---

## 19. 章节结构命令

### ✅ 已支持
- ✅ `\section{title}` 一级标题（粗体 1.4x 字号）
- ✅ `\subsection{title}` 二级标题（粗体 1.2x 字号）
- ✅ `\subsubsection{title}` 三级标题（粗体 1.1x 字号）
- ✅ `\paragraph{title}` 段落标题（粗体正常字号）
- ✅ `\subparagraph{title}` 子段落标题（正常字号）
- ✅ 星号变体支持（`\section*{}` 等，无编号）

### ❌ 缺失
- 无

**覆盖率**: 6/6 (100%) ✅

---

## 20. RTL 文本方向

### ✅ 已支持

#### 命令
- ✅ `\RLE{...}` 强制从右到左排列
- ✅ `\LRE{...}` 强制从左到右排列（嵌套在 RTL 中使用）
- ✅ `\textarabic{...}` 阿拉伯语文本（RTL 方向）
- ✅ `\texthebrew{...}` 希伯来语文本（RTL 方向）

#### 环境
- ✅ `\begin{RTL}...\end{RTL}` RTL 环境
- ✅ `\begin{LTR}...\end{LTR}` LTR 环境（嵌套在 RTL 中使用）

#### 嵌套支持
- ✅ 支持嵌套方向切换（RTL 内嵌套 LTR，反之亦然）

### ❌ 缺失
- 无

**覆盖率**: 7/7 (100%) ✅

---

## 21. physics / siunitx 常用子集

### ✅ 已支持

#### physics
- ✅ `\dv{x}`、`\dv{f}{x}`、`\dv[n]{f}{x}` 常微分简写
- ✅ `\pdv{x}`、`\pdv{f}{x}`、`\pdv[n]{f}{x}` 偏微分简写
- ✅ `\bra{x}`、`\ket{x}`、`\braket{a|b}` 狄拉克符号
- ✅ `\abs{x}`、`\norm{x}` 绝对值与范数简写
- ✅ `\Bra`, `\Ket`, `\Braket` 大写狄拉克命令
- ✅ `\comm`, `\anticomm`, `\eval`, `\vb`, `\va` 常用算子与向量命令

#### siunitx
- ✅ `\SI{9.8}{m/s^2}` 数值与单位组合排版
- ✅ `\si{kg.m/s^2}` 单位排版（正体，`.` 转为单位乘号）
- ✅ `\num{1.23e4}` 科学计数法格式化为 `1.23 × 10^4`
- ✅ `\qty`, `\unit`, `\numrange`, `\qtyrange`, `\ang` siunitx v3 常用命令
- ✅ 常用 SI 前缀、基本单位与导出单位命令

### ❌ 缺失
- 无（仅承诺上述简化子集，不等同于完整 physics/siunitx 宏包）

**范围说明**: 支持上述高频语法子集，不等同于完整 physics/siunitx 宏包。

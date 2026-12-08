# latex-fonts-opentype

可选的 Kotlin Multiplatform **OpenType MATH 度量与数学 Unicode 字母**模块。用于调用方自行加载的 New Computer Modern、STIX Two Math 等带 `MATH` 表的独立 `.otf` / `.ttf` 字体；模块不附带字体，也不下载字体。

此草稿接入字体度量、数学 Unicode 字母及可选的纵横向字形变体／拼装绘制，不是完整 OpenType 数学排版引擎，不承诺与 TeX 或其他排版引擎等价。`latex-renderer` 不依赖此模块，不使用它时默认字体行为不变。

## 接入

```kotlin
implementation("io.github.huarangmeng:latex-fonts-opentype:$latexVersion")
```

在平台已有的字体加载路径中，将**相同字体文件**加载为 Compose `FontFamily`，并将字节交给 `OpenTypeMathFont`。字体授权与平台加载方式由调用方管理。

```kotlin
import androidx.compose.ui.text.font.FontFamily
import com.hrm.latex.fonts.opentype.OpenTypeMathFont
import com.hrm.latex.renderer.model.LatexConfig
import com.hrm.latex.renderer.model.LatexFontFamilies

fun openTypeConfig(
    bytes: ByteArray,
    family: FontFamily,
    fallback: LatexFontFamilies,
): LatexConfig {
    val font = OpenTypeMathFont(bytes)
    return LatexConfig(
        fontFamilies = font.fontFamilies(family, fallback),
        mathFontProvider = font.provider(family, fallback),
    )
}
```

解析与 provider 应由调用方缓存，不要在每次排版时重新读取或解析字体。`fontFamilies()` **只替换 main/math 及对应字节**，保留 AMS、花体、无衬线、等宽与 Size 系列；不是整套字体集替换。provider 的 ROMAN、MATH_ITALIC、LARGE_OPERATOR、DELIMITER 使用传入的 family，其他角色委托 fallback。默认不提供字形源时，仍只启用度量；不会用 Unicode 替身冒充 glyph ID。

构造时复制输入资源。provider 与 `fontFamilies()` 各取得独立资源副本，其中 main/math 共用同一数组；每个 provider 的 `fontBytes()` 返回身份稳定的数组，供既有原生字体缓存使用。调用方必须将这些数组视为只读；修改它们不会修改私有解析数据，但会使绘制资源与度量不一致。

## 数据 API

- `unitsPerEm` 来自 `head`，`glyphCount` 来自 `maxp`。
- `glyphId(codePoint)` 使用一个优先选中的 Unicode cmap：format 12 优先，否则 format 4。缺字返回 `.notdef` ID 0；非法 Unicode scalar 抛 `IllegalArgumentException`。不合并子表，不执行 shaping。
- `constants[OpenTypeMathConstant.AXIS_HEIGHT]` 等返回标准 MathValueRecord 的**字体设计单位**。脚本缩放百分比、最小显示算子高度与根指数百分比作为独立属性提供。百分比不是 em 长度。
- `italicCorrection(glyphId)` 在未覆盖时按标准返回 0；`topAccentAttachment(glyphId)` 在未覆盖时返回 null，provider 使用 advance / 2。
- `mathKern(glyphId, corner, correctionHeight)` 查询四角 TR/TL/BR/BL 的分段值，输入高度和输出 kern 均为设计单位，基线上方为正。n 个高度对应 n+1 个值，等于分界高度进入后一段；缺表、缺字形或缺角返回 0，负值保留。查询不分配 glyph × height 矩阵。
- `isExtendedShape(glyphId)` 查询 ExtendedShape Coverage。
- `variants(glyphId, vertical = true)` 查询现成变体和可选 assembly 的 parts/connector/extender 元数据。所有长度为设计单位；这些 ID **不是 Unicode 码点**，不能转换为字符串冒充字形；实际绘制需要下述同字体字形源。

provider 把 axis、分数线/间隙/位移、脚本位移与 drop、根式间隙/线宽、上下限间隙等可对应的 MATH 常量按 `value / unitsPerEm * fontSizePx` 接入现有接口。`OS/2` 版本至少为 2 且 `sxHeight` 为正时采用该 x-height，否则仅 xHeight 使用 fallback 的默认度量。italic 查询使用实际 glyph 文本末尾码点；单字形重音附着点在叶节点测量时确定，并与布局一起传递，支持非 BMP 码点，不根据外层 AST 再猜字体角色。

- `scriptScaleFactor` 使用字体指定的 script/scriptScript 百分比，两者均相对正文；脚本、分式子样式、上下限、显式数学样式、字号切换及根指数共用该比例。非正比例回退到既有默认值，不以设计单位缩放百分比。
- 根指数使用 `radicalDegreeBottomRaisePercent` 及前后 kern；允许负 kern，提升比例针对指数底部，绘制边界包含长指数。这不等于实现根号横线与字体轮廓的完整连接。
- 无横线分式和二项式使用 stack 的分母位移与最小间隙；有横线的分式仍使用 fraction 常量。
- 非 KaTeX 普通重音按同一字体的实际墨迹边界排列；底字与重音各使用自身附着点，没有对应数据时居中。默认 KaTeX 重音路径保持原有算法。

## 数学字母

`mathAlphabet(text, bold = false, italic = true)` 是无字体和平台依赖的纯函数，按 Unicode Mathematical Alphanumeric Symbols 编码映射：

- ASCII 拉丁字母：italic、upright bold、bold italic；斜体 `h` 使用 U+210E，而非保留的 U+1D455。
- 常见希腊字母、final sigma、数学 theta/epsilon/phi 等变体以及 ∂、∇；普通 italic 还包含 dotless i/j。
- 数字、标点、其他文字及已映射的数学字符保持不变，不做 normalization，安全保留其他非 BMP 字符和未配对代理项。

provider **只在 `MATH_ITALIC` 角色**调用此函数：默认或 Italic 样式使用数学斜体，显式 Normal 样式关闭斜体；至少 SemiBold 的字重选择粗体字形。ROMAN / `\mathrm`、普通文本及其他 fallback 角色不会因此转换。渲染器仅清除已转换片段的合成样式，未转换的数字、标点保留原粗斜体；`\pmod` / `\pod` 的数学参数沿正常节点测量链处理，`mod` 本身仍为正体。这里只复用既有字体样式命令，不增加 parser AST。

## 可选纵向字形绘制

在 Compose 宿主中，可将同一字体的 glyph source 传给 provider：

```kotlin
val font = remember(bytes) { OpenTypeMathFont(bytes) }
val glyphs = rememberOpenTypeGlyphSource(font)
val config = remember(font, family, fallback, glyphs) {
    LatexConfig(
        fontFamilies = font.fontFamilies(family, fallback),
        mathFontProvider = font.provider(family, fallback, glyphs),
    )
}
```

- `OpenTypeGlyphSource` 同时提供 advance、基线墨迹边界及同一 glyph 的绘制。source 必须属于同一 `OpenTypeMathFont` 实例，不能混用字体的 glyph ID。
- 优先选择满足目标高度的最小纵向 variant；不足时按 MATH 的自底至顶顺序展开 assembly，保留共享横向原点，并在允许的 connector overlap 区间调整重叠。
- extender 等量增加，重复最多 1024 次、布局最多 4096 个 part；目标无效、无法增长、连接不合法或任一 part 无可绘制路径时返回 null，整个字形沿用原回退，而不绘制半截拼装。
- 核心自动／手动定界符和展示模式符号大算子通过 `MathFontProvider.stretchVertical` 使用同一次准备结果；大算子保留现有上下限布局，默认 KaTeX provider 不进入新路径。
- JVM、Apple、JS、Wasm 的实现使用 Skia 的真实 glyph path，并以 `asComposePath()` 零拷贝包装，测量、绘制和矢量导出使用同一几何。绘制闭包强持有 Path，不提前关闭它；缓存淘汰不会使已准备布局失去轮廓，原生路径由平台托管对象回收。纵向 glyph 缓存只归本 source、上限 128 项（单 scalar 准备另有独立 128 项缓存）。
- **Android 默认返回 null，仍使用原有定界符／算子回退。** API 31 的原生 `drawGlyphs` 不能直接维持本项目现有 SVG Canvas 的矢量导出契约；不把屏幕绘制支持冒充导出支持，也不增加轮廓解析引擎绕过。
- `rememberOpenTypeGlyphSource` 随组合关闭源；非 Compose 宿主需提供并管理自己的 source，关闭后不得继续向它请求字形。源码接线和平台实测是不同的支持层级。

## 右侧上下标 MathKern

提供字形源后，`MathFontProvider.prepareSingleGlyph` 可选能力将单个数学 scalar 交给平台 `TextLine` 准备。只有确认 **单 glyph、同一 Typeface、零 glyph 定位偏移**且有轮廓时，返回 `MathSingleGlyph`，以该 glyph 的真实 path 同时测量和绘制，并从同一字体/glyph 查询 MathKern。不是从 AST 或 cmap 推测 Compose 已绘制的字形。旧 provider 和只支持 `glyph()` 的 source 默认返回 null；不要求 renderer 依赖可选模块。

- 只接入右侧单上标、单下标、两种输入顺序的双脚本及其局部嵌套；单叶分组与样式保留准备元数据，复合盒不冒充单 glyph。
- 先确定最终上下标垂直位置（含双脚本最小间隙调整），再分别在“上标底部/基底顶部”或“下标顶部/基底底部”取两个水平截面。每一截面按各自基线和字号查询 base TR + script BL（上标）或 base BR + script TL（下标），取两和最小值。
- 默认横向位置使用真实 advance，上标再加基底 italic correction；kern 允许为负，不钳制到零。左外伸统一平移并纳入布局边界，测量、PNG 与 SVG 复用相同准备结果。
- 每个准备字形自身处理设计单位到像素的转换，允许上下标不同字号/字体。任一侧身份未知或为复杂盒时保留原位置和零 kern；`notdef` 不作为缺字形替身。
- 普通 `\text` / 命名运算符、多码点文本、不支持的合成粗斜体、缺字/fallback、带定位偏移的 run、无路径及 Android 均沿用 Compose/既有回退。不会为启用 MathKern 拆开复杂文本；不实现 `ssty`、`dtls`、`flac` 或自建 shaping 引擎。
- Skia source 的准备结果缓存最多 128 项，持有自己的 path。缓存淘汰不影响已有布局重绘；已关闭 source 不能再准备新字形。

## 可选横向字形绘制

此能力仍是未发布草稿，依赖 OpenType 基础能力（PR #77）及独立 `WIDETILDE` 语义／矢量回退（PR #79）；下述 API 不能视为已发布版本的可用接口。

- 同一个 glyph source 也为 `MathFontProvider.stretchHorizontal(codePoint, fontSizePx, minimumWidthPx)` 准备横向字形；接口默认返回 null，不改变默认 KaTeX，也不改变已有 `MathGlyphLayout`、`NodeLayout`、`LatexConfig` 构造器。
- 查询 `variants(gid, vertical = false)`，优先选择满足目标的最小 variant，否则用与纵向共用的有界长度规划器展开 assembly。横向 parts 保留从左到右的顺序与共用基线，只平移路径；不旋转纵向路径，也不将普通字形横向拉伸。
- 返回 `MathHorizontalGlyphLayout`：advance、基线相对的有符号 inkBounds、归一化布局内的 origin、同一 variant 的 attachment 及绘制闭包。variant 使用实际字形 advance（与 MATH 变体的选择长度可不同），缺 attachment 时用 advance / 2；assembly 用完整拼装长度及其中点。布局框包含左右悬伸，测量与 PNG/SVG 绘制复用同一准备结果。
- 首批接入 `\widehat` / `\widetilde`（U+0302 / U+0303，而非 ASCII `^` / `~`）、`\overbrace` / `\underbrace`（U+23DE / U+23DF）、`\xleftarrow` / `\xrightarrow`；over/under arrow 装饰仍使用原路径。上、下装饰按真实墨迹留间隙；宽重音使用基底与实际变体附着点，箭头标签在真实墨迹上下排列，保留字体基线。
- 现成变体可能是有限集合且没有 assembly，超过最大长度仍回退自绘。无横向 Coverage、无 source、缺少任一 part 路径、非法 connector 或预算超限均整体返回 null；不按字体名修补连接值，也不以缺字替代证明成功。复杂多层箭头、harpoon 等仍走原有路径。
- Android 沿用既有回退；其他目标的源码接线不等于跨平台实际验收。真实 NCM/STIX 验收需记录 variant 切换、assembly extender 重复、无覆盖与坏连接回退，并比较默认路径修改前后的真实渲染；字体与临时证据留在仓外。

## 解析边界

依据 [OpenType MATH](https://learn.microsoft.com/en-us/typography/opentype/spec/math)、[cmap](https://learn.microsoft.com/en-us/typography/opentype/spec/cmap) 与 Coverage 标准独立实现，不使用其他数学引擎源码或新增第三方依赖。

- 仅接收 standalone SFNT，签名为 TrueType 1.0 或 OTTO；不解压 TTC、WOFF、WOFF2。
- MATH 按 `1.0` 已定义的公共结构读取：要求 major 为 1，保留 minor，不读取未知扩展字段。头部三个子表偏移为 Offset16；这不表示支持未来 minor 版本新增的能力。
- Coverage format 1/2、Unicode cmap format 4/12；format 4 按需查询段及 range offset，format 12 二分查找范围，不展开整个 Unicode。
- 文件最多 32 MiB，SFNT 表与 cmap encoding 记录各最多 4096，cmap 12 最多 65536 个 group，每个 glyph 最多 4096 个 variant / assembly part，解析记录总预算 1000000。
- 32 位偏移先按无符号数保留为 Long，校验表内范围后才收窄；计数必须容纳于所属表剩余字节。重复表、表重叠、无效 Coverage、无效引用、超预算和缺失 MATH 均抛 `IllegalArgumentException`。查询时也检查 glyph ID，不把损坏映射当成缺字成功返回。
- 只对本模块读取的表结构负责，不是字体文件完整性或原生字体加载的安全认证器；不校验整个字体的 checksum、outline 或所有非选中 cmap 的语义。

`commonTest` 使用手写的小 SFNT 元数据 fixture，覆盖偏移/计数/格式拒绝、Coverage 1/2、cmap 4/12、代理对、角色与 fallback；不包含下载字体或版权字体 fixture。

## 明确不包含

- 自有 CFF/CFF2/glyf 轮廓解析器、复杂多层箭头专用排版、根号横线连接排版及完整 OpenType shaping。纵横向绘制使用平台正式提供的真实 glyph 路径，不引入另一套字体引擎。
- 左侧脚本、多 glyph/复杂盒 MathKern、完整数学 GSUB/GPOS 特性控制、`ssty` / `dtls` / `flac` shaping。单 scalar 准备仅使用平台 TextLine，不解析 shaping 表。
- Device 像素修正、VariationIndex/可变字体实例修正（只检查结构、使用未修正的设计单位）。
- 将所有 MATH 常量与全部命令接入字体专用布局；tensor、substack、部分箭头标签等仍可能使用原有显式缩小比例，不能把核心脚本路径接入泛化成所有命令均遵循 MATH。
- 正文中西文间距、标点避头尾、两端对齐、独立 AST 或第二套正文渲染器；这些不属于数学字体模块。
- 自动字体加载、缺字自动换 provider、所有数学 alphabet 风格，或消除所有 Compose 合成粗斜体与数学专用字形之间的差异。

## 验证边界

此模块仍是草稿，不承诺任意字体与 TeX 等价。合成元数据用例检查解析、字体角色与布局契约；JVM、Apple 和浏览器任务分别检查各自实际编译和测试结果，某个 job 绿色不代表未列入该 job 的模块已通过。

真实字体验收需由宿主提供合法 NCM/STIX 等字体，检查普通/嵌套脚本、根指数、无横线分式、重音、模参数及高定界符，人工查看 PNG 与 SVG，并核对行内/块级尺寸、基线和缓存淘汰后重绘。临时验收字体和图像不打包进库；具体提交的执行记录与未通过范围见 PR/CI，不能用预览入口或单平台结果代替跨平台验收。

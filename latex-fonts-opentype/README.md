# latex-fonts-opentype

可选的 Kotlin Multiplatform **OpenType MATH 度量与数学 Unicode 字母**模块。用于调用方自行加载的 New Computer Modern、STIX Two Math 等带 `MATH` 表的独立 `.otf` / `.ttf` 字体；模块不附带字体，也不下载字体。

此草稿接入字体度量、数学 Unicode 字母及可选的纵向字形变体／拼装绘制，不是完整 OpenType 数学排版引擎，不承诺与 TeX 或其他排版引擎等价。`latex-renderer` 不依赖此模块，不使用它时默认字体行为不变。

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
- `isExtendedShape(glyphId)` 查询 ExtendedShape Coverage。
- `variants(glyphId, vertical = true)` 查询现成变体和可选 assembly 的 parts/connector/extender 元数据。所有长度为设计单位；这些 ID **不是 Unicode 码点**，不能转换为字符串冒充字形；实际绘制需要下述同字体字形源。

provider 把 axis、分数线/间隙/位移、脚本位移与 drop、根式间隙/线宽、上下限间隙等可对应的 MATH 常量按 `value / unitsPerEm * fontSizePx` 接入现有接口。`OS/2` 版本至少为 2 且 `sxHeight` 为正时采用该 x-height，否则仅 xHeight 使用 fallback 的默认度量。italic/top accent 查询使用传入的实际 glyph 文本末尾码点，支持非 BMP 代理对；不推断连字或复杂 shaping 结果。

## 数学字母

`mathAlphabet(text, bold = false, italic = true)` 是无字体和平台依赖的纯函数，按 Unicode Mathematical Alphanumeric Symbols 编码映射：

- ASCII 拉丁字母：italic、upright bold、bold italic；斜体 `h` 使用 U+210E，而非保留的 U+1D455。
- 常见希腊字母、final sigma、数学 theta/epsilon/phi 等变体以及 ∂、∇；普通 italic 还包含 dotless i/j。
- 数字、标点、其他文字及已映射的数学字符保持不变，不做 normalization，安全保留其他非 BMP 字符和未配对代理项。

provider **只在 `MATH_ITALIC` 角色**调用此函数：默认或 Italic 样式使用数学斜体，显式 Normal 样式关闭斜体；至少 SemiBold 的字重选择粗体字形。ROMAN / `\mathrm`、普通文本及其他 fallback 角色不会因此转换。这里只复用既有字体样式命令，不增加 parser AST。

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
- JVM、Apple、JS、Wasm 的实现使用 Skia 的真实 glyph path，再复制为独立 Compose `Path`，测量、绘制和矢量导出使用同一几何。路径闭包不引用已关闭的 Font／Typeface；缓存只归本 source、上限 128 项。
- **Android 默认返回 null，仍使用原有定界符／算子回退。** API 31 的原生 `drawGlyphs` 不能直接维持本项目现有 SVG Canvas 的矢量导出契约；不把屏幕绘制支持冒充导出支持，也不增加轮廓解析引擎绕过。
- `rememberOpenTypeGlyphSource` 随组合关闭源；非 Compose 宿主需提供并管理自己的 source。此接口不执行 shaping、MathKern、可变字体修正；字形路径及平台编译效果均未运行验证。

## 解析边界

依据 [OpenType MATH](https://learn.microsoft.com/en-us/typography/opentype/spec/math)、[cmap](https://learn.microsoft.com/en-us/typography/opentype/spec/cmap) 与 Coverage 标准独立实现，不使用其他数学引擎源码或新增第三方依赖。

- 仅接收 standalone SFNT，签名为 TrueType 1.0 或 OTTO；不解压 TTC、WOFF、WOFF2。
- MATH 仅支持 `1.0`：头部三个子表偏移均为 Offset16，校验必需子表地址；其他 minor 版本需要按官方结构核对后再支持。
- Coverage format 1/2、Unicode cmap format 4/12；format 4 按需查询段及 range offset，format 12 二分查找范围，不展开整个 Unicode。
- 文件最多 32 MiB，SFNT 表与 cmap encoding 记录各最多 4096，cmap 12 最多 65536 个 group，每个 glyph 最多 4096 个 variant / assembly part，解析记录总预算 1000000。
- 32 位偏移先按无符号数保留为 Long，校验表内范围后才收窄；计数必须容纳于所属表剩余字节。重复表、表重叠、无效 Coverage、无效引用、超预算和缺失 MATH 均抛 `IllegalArgumentException`。查询时也检查 glyph ID，不把损坏映射当成缺字成功返回。
- 只对本模块读取的表结构负责，不是字体文件完整性或原生字体加载的安全认证器；不校验整个字体的 checksum、outline 或所有非选中 cmap 的语义。

`commonTest` 使用手写的小 SFNT 元数据 fixture，覆盖偏移/计数/格式拒绝、Coverage 1/2、cmap 4/12、代理对、角色与 fallback；不包含下载字体或版权字体 fixture。

## 明确不包含

- 自有 CFF/CFF2/glyf 轮廓解析器、横向 assembly、根号横线连接排版及完整 OpenType shaping。纵向绘制使用平台正式提供的真实 glyph 路径，不引入另一套字体引擎。
- MathKern 排版（仅检查已引用结构）、GSUB/GPOS、`ssty` / `dtls` / `flac` shaping。
- Device 像素修正、VariationIndex/可变字体实例修正（只检查结构、使用未修正的设计单位）。
- 将所有 MATH 常量接入现有 renderer：脚本缩放、根指数、stack 等额外约束仍受 renderer 现有接口限制。例如分母位移接口不传 `hasRule`，无法单独指定无横线 stack 的分母位移。
- 自动字体加载、缺字自动换 provider、所有数学 alphabet 风格，或消除所有 Compose 合成粗斜体与数学专用字形之间的差异。

## 本次验证状态

草稿实现，已完成以下验证：

- JVM 上 `:latex-fonts-opentype`、`latex-renderer`、`latex-preview` 编译通过；两个模块的定向 JVM 测试通过；`skiaMain` 元数据编译通过。
- 用仓外临时程序读取完整 New Computer Modern Math 与 STIX Two Math 字体，均成功构造；左括号的纵向变体与 assembly 数据可读取。曾发现解析层把 `startConnectorLength`/`endConnectorLength` 误当作不得超过 `fullAdvance`，错误拒绝 STIX 官方字体，现已按 OpenType MATH 规范移除该过度校验。
- 在 JVM 离屏渲染默认 KaTeX、NCM、STIX 三套复杂公式并人工查看图像：数学字母、分式、根号、积分/ Limits、上下标、重音与纵向括号均正常显示，未见缺字、重叠或裁切。
- 用 Compose 官方源码与原生崩溃堆栈确认 `asComposePath()` 为零拷贝包装，关闭底层 Skia `Path` 后绘制会 `EXCEPTION_ACCESS_VIOLATION`；字形 Path 现随 glyph source 生命周期持有，不提前关闭。

未验证部分：Android 字形后端仍返回 null（沿用原有回退）；Apple/JS/Wasm 仅通过编译，未跑真实字形路径；横向 assembly、MathKern、GSUB/GPOS、`ssty`/`dtls`/`flac` 未实现。附带预览入口不是这些能力的验收证据。

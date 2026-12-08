// Copyright (c) 2026 huarangmeng. SPDX-License-Identifier: MIT
@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
@file:JsModule("./skiko.mjs")
package com.hrm.latex.fonts.opentype

import kotlin.js.JsAny
import kotlin.js.JsModule
import kotlin.js.Promise
import kotlin.js.JsName

// Match the renderer's readiness gate before touching Skia, fonts or image buffers.
@JsName("awaitSkiko")
internal external val awaitOpenTypeSkiko: Promise<JsAny?>

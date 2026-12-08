// Copyright (c) 2026 huarangmeng. SPDX-License-Identifier: MIT
@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
package com.hrm.latex.fonts.opentype

import kotlinx.coroutines.await

internal actual suspend fun awaitOpenTypeGraphics() {
    org.jetbrains.compose.resources.configureWebResources { resourcePathMapping { "/$it" } }
    awaitOpenTypeSkiko.await()
}

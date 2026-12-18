// Copyright (c) 2026 huarangmeng. SPDX-License-Identifier: MIT
package com.hrm.latex.fonts.opentype

import kotlinx.coroutines.await
import org.jetbrains.skiko.InternalSkikoApi
import org.jetbrains.skiko.wasm.awaitSkiko

@OptIn(InternalSkikoApi::class)
internal actual suspend fun awaitOpenTypeGraphics() {
    org.jetbrains.compose.resources.configureWebResources { resourcePathMapping { "/$it" } }
    awaitSkiko.await()
}

/*
 * Copyright (c) 2026 WhiteMoon319
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.whitemoon319.slx.yinli

import com.hchen.hooktool.kt.HookGroup
import com.hchen.hooktool.kt.hook
import java.lang.reflect.Method
import java.util.function.BiConsumer

object HookEntry {
    @JvmStatic
    fun listen(method: Method, callback: BiConsumer<Any?, Int>): HookGroup = hook(method) {
        after {
            if (throwable == null) callback.accept(thisObject, arg(0) as? Int ?: return@after)
        }
    }
}

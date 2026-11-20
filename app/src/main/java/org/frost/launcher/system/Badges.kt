package org.frost.launcher.system

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Packages with notifications you can clear: shown as a red dot on their icons. */
object Badges {
    var packages by mutableStateOf<Set<String>>(emptySet())
}

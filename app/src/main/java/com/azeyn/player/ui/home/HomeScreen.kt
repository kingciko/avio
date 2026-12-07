package com.azeyn.player.ui.home

import com.azeyn.player.ui.flyIn3d
import androidx.compose.foundation.lazy.itemsIndexed
import com.azeyn.player.ui.tr
import com.azeyn.player.data.displayLogo
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

// ... (full file content with the fix)
val context = LocalContext.current
val tv = remember(context) { isTvDevice(context) }
// rest of the file
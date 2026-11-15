package com.azeyn.player.data

/**
 * Logo to show for a channel: the provider's, else the one from the extra
 * programme guide (XMLTV), else null (the screens then show the name).
 */
val LiveChannel.displayLogo: String?
    get() = logoUrl?.takeIf { it.isNotBlank() } ?: ExtraEpg.logo(this)

package tessera.launcher

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import androidx.compose.ui.graphics.ImageBitmap
import tessera.core.TesseraIcons

/** A one-colour icon for an app: one of Tessera's glyphs, or a mask made from the app's own icon. */
sealed interface AppGlyph {
    data class Res(@androidx.annotation.DrawableRes val id: Int) : AppGlyph

    /** White where the icon is, see-through elsewhere; drawn tinted like a glyph. */
    data class Mask(val image: ImageBitmap) : AppGlyph
}

/**
 * One-colour icons for other apps, shown on the accent colour in the app list and on their tiles,
 * as Windows Phone did. Each app's own icon without its colours comes first: its themed icon
 * (Android 13+), else the logo of its adaptive icon. Without a usable one: popular apps' logos
 * (Simple Icons), then a Fluent glyph for what the phone's own apps are (camera, calculator, …),
 * found by the roles Android gives them.
 */
object AppGlyphs {

    /** Logos of popular apps, by package. */
    private val BRANDS = mapOf(
        "com.whatsapp" to R.drawable.ic_brand_whatsapp,
        "com.whatsapp.w4b" to R.drawable.ic_brand_whatsapp,
        "org.telegram.messenger" to R.drawable.ic_brand_telegram,
        "org.telegram.messenger.web" to R.drawable.ic_brand_telegram,
        "org.telegram.plus" to R.drawable.ic_brand_telegram,
        "com.instagram.android" to R.drawable.ic_brand_instagram,
        "com.instagram.barcelona" to R.drawable.ic_brand_threads,
        "com.google.android.youtube" to R.drawable.ic_brand_youtube,
        "com.google.android.apps.youtube.music" to R.drawable.ic_brand_youtubemusic,
        // Patched YouTube builds (Morphe, ReVanced, RVX)
        "app.morphe.android.youtube" to R.drawable.ic_brand_youtube,
        "app.revanced.android.youtube" to R.drawable.ic_brand_youtube,
        "app.rvx.android.youtube" to R.drawable.ic_brand_youtube,
        "app.morphe.android.apps.youtube.music" to R.drawable.ic_brand_youtubemusic,
        "app.revanced.android.apps.youtube.music" to R.drawable.ic_brand_youtubemusic,
        "app.rvx.android.apps.youtube.music" to R.drawable.ic_brand_youtubemusic,
        "com.google.android.googlequicksearchbox" to R.drawable.ic_brand_google,
        "com.spotify.music" to R.drawable.ic_brand_spotify,
        "com.facebook.katana" to R.drawable.ic_brand_facebook,
        "com.facebook.lite" to R.drawable.ic_brand_facebook,
        "com.facebook.orca" to R.drawable.ic_brand_messenger,
        "com.twitter.android" to R.drawable.ic_brand_x,
        "com.netflix.mediaclient" to R.drawable.ic_brand_netflix,
        "org.thoughtcrime.securesms" to R.drawable.ic_brand_signal,
        "com.discord" to R.drawable.ic_brand_discord,
        "com.google.android.gm" to R.drawable.ic_brand_gmail,
        "com.android.chrome" to R.drawable.ic_brand_googlechrome,
        "org.mozilla.firefox" to R.drawable.ic_brand_firefoxbrowser,
        "com.snapchat.android" to R.drawable.ic_brand_snapchat,
        "com.zhiliaoapp.musically" to R.drawable.ic_brand_tiktok,
        "com.ss.android.ugc.trill" to R.drawable.ic_brand_tiktok,
        "com.reddit.frontpage" to R.drawable.ic_brand_reddit,
        "tv.twitch.android.app" to R.drawable.ic_brand_twitch,
        "com.pinterest" to R.drawable.ic_brand_pinterest,
        "com.viber.voip" to R.drawable.ic_brand_viber,
        "com.paypal.android.p2pmobile" to R.drawable.ic_brand_paypal,
        "com.google.android.apps.docs" to R.drawable.ic_brand_googledrive,
        "com.google.android.apps.photos" to R.drawable.ic_brand_googlephotos,
        "com.android.vending" to R.drawable.ic_brand_googleplay,
        "com.google.android.apps.maps" to R.drawable.ic_brand_googlemaps,
        "com.google.android.apps.tachyon" to R.drawable.ic_brand_googlemeet,
        "com.google.android.apps.meetings" to R.drawable.ic_brand_googlemeet,
        "com.waze" to R.drawable.ic_brand_waze,
        "com.shazam.android" to R.drawable.ic_brand_shazam,
        "com.soundcloud.android" to R.drawable.ic_brand_soundcloud,
        "com.ubercab" to R.drawable.ic_brand_uber,
        "com.duolingo" to R.drawable.ic_brand_duolingo,
        "us.zoom.videomeetings" to R.drawable.ic_brand_zoom,
        "com.valvesoftware.android.steam.community" to R.drawable.ic_brand_steam,
        "com.bereal.ft" to R.drawable.ic_brand_bereal,
        "com.tinder" to R.drawable.ic_brand_tinder,
        "ch.protonmail.android" to R.drawable.ic_brand_protonmail,
        "org.videolan.vlc" to R.drawable.ic_brand_vlcmediaplayer,
        "com.revolut.revolut" to R.drawable.ic_brand_revolut,
        "com.binance.dev" to R.drawable.ic_brand_binance,
        "com.alibaba.aliexpresshd" to R.drawable.ic_brand_aliexpress,
    )

    /** Phone makers' own apps that Android's roles don't name. */
    private val SYSTEM_APPS = mapOf(
        // Notes
        "com.samsung.android.app.notes" to TesseraIcons.Note,
        "com.huawei.notepad" to TesseraIcons.Note,
        "com.google.android.keep" to TesseraIcons.Note,
        // Voice recorders
        "com.sec.android.app.voicenote" to TesseraIcons.Mic,
        "com.huawei.soundrecorder" to TesseraIcons.Mic,
        "com.android.soundrecorder" to TesseraIcons.Mic,
        "com.google.android.apps.recorder" to TesseraIcons.Mic,
        // Files
        "com.sec.android.app.myfiles" to TesseraIcons.Files,
        "com.huawei.filemanager" to TesseraIcons.Files,
        "com.huawei.hidisk" to TesseraIcons.Files,
        "com.google.android.apps.nbu.files" to TesseraIcons.Files,
        "com.android.documentsui" to TesseraIcons.Files,
        // Wallets
        "com.samsung.android.spay" to TesseraIcons.Wallet,
        "com.google.android.apps.walletnfcrel" to TesseraIcons.Wallet,
        "com.huawei.wallet" to TesseraIcons.Wallet,
        // Weather
        "com.sec.android.daemonapp" to TesseraIcons.Weather,
        "com.huawei.android.totemweather" to TesseraIcons.Weather,
        // Video players
        "com.samsung.android.video" to TesseraIcons.Video,
        "com.huawei.himovie" to TesseraIcons.Video,
        // Calculators (some don't declare the role)
        "com.sec.android.app.popupcalculator" to TesseraIcons.Calculator,
        "com.huawei.calculator" to TesseraIcons.Calculator,
        "com.android.calculator2" to TesseraIcons.Calculator,
        "com.google.android.calculator" to TesseraIcons.Calculator,
    )

    /**
     * A glyph for each app that has one. Draws every icon and asks Android which apps fill which
     * roles: call it off the main thread, once per change of the app list.
     */
    fun load(context: Context, apps: Collection<AppInfo>): Map<String, AppGlyph> {
        val roles = roles(context)
        return apps.mapNotNull { app ->
            val pkg = app.packageName
            val glyph = TESSERA_GLYPHS[pkg]?.let(AppGlyph::Res)
                ?: IconMask.of(app.icon)?.let(AppGlyph::Mask)
                ?: (BRANDS[pkg] ?: SYSTEM_APPS[pkg] ?: roles[pkg])?.let(AppGlyph::Res)
            glyph?.let { pkg to it }
        }.toMap()
    }

    // Every app that offers to be the phone's camera, gallery, browser, …, with that role's glyph.
    // The first role an app has wins, so a dialer that also handles contacts stays a phone.
    private fun roles(context: Context): Map<String, Int> {
        val pm = context.packageManager
        fun category(category: String) = Intent(Intent.ACTION_MAIN).addCategory(category)
        val roles = listOf(
            Intent(Intent.ACTION_DIAL) to TesseraIcons.Phone,
            Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA) to TesseraIcons.Camera,
            category(Intent.CATEGORY_APP_MESSAGING) to TesseraIcons.Messaging,
            category(Intent.CATEGORY_APP_CONTACTS) to TesseraIcons.People,
            category(Intent.CATEGORY_APP_EMAIL) to TesseraIcons.Email,
            category(Intent.CATEGORY_APP_CALENDAR) to TesseraIcons.Calendar,
            Intent(AlarmClock.ACTION_SHOW_ALARMS) to TesseraIcons.Clock,
            category(Intent.CATEGORY_APP_GALLERY) to TesseraIcons.Photos,
            category(Intent.CATEGORY_APP_MUSIC) to TesseraIcons.Music,
            category(Intent.CATEGORY_APP_MAPS) to TesseraIcons.Maps,
            category(Intent.CATEGORY_APP_MARKET) to TesseraIcons.Store,
            category(Intent.CATEGORY_APP_BROWSER) to TesseraIcons.Browser,
            category(Intent.CATEGORY_APP_CALCULATOR) to TesseraIcons.Calculator,
            category(Intent.CATEGORY_APP_FILES) to TesseraIcons.Files,
            Intent(MediaStore.Audio.Media.RECORD_SOUND_ACTION) to TesseraIcons.Mic,
            Intent(Settings.ACTION_SETTINGS) to TesseraIcons.Settings,
        )
        val result = mutableMapOf<String, Int>()
        for ((intent, glyph) in roles) {
            runCatching { pm.queryIntentActivities(intent, 0) }.getOrDefault(emptyList())
                .forEach { result.putIfAbsent(it.activityInfo.packageName, glyph) }
        }
        // Android itself answers some of these; it isn't an app in the list anyway.
        result.remove("android")
        return result
    }
}

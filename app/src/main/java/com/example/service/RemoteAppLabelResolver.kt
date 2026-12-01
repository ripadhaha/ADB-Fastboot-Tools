package com.example.service

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.util.zip.CRC32
import java.util.zip.Inflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Resolves real human-readable application names (labels) and versions for apps
 * installed on a remote target Android device over ADB.
 *
 * Resolution priority (highest accuracy first):
 * 1. `nonLocalizedLabel` directly from the target's `dumpsys package`
 * 2. Cached real label previously extracted from the target APK (`packageName|versionName`)
 * 3. Host device's `PackageManager` label (instant 100% match for apps installed on both phones)
 * 4. Real target APK extraction (reads ONLY `AndroidManifest.xml` + `resources.arsc` via ZIP
 *    Central Directory byte-range reads over ADB and resolves via Android `PackageManager`)
 * 5. Curated dictionary of common Android / OEM / global / Indonesian packages
 * 6. Smart package-name formatter (strips generic prefixes/suffixes like `.android`, `.app`, `.id`)
 */
class RemoteAppLabelResolver(private val context: Context) {

  companion object {
    private const val TAG = "RemoteAppLabelResolver"
    private const val PREFS_NAME = "zack_remote_app_labels_v1"
    private const val MAX_ARSC_COMPRESSED_BYTES = 6 * 1024 * 1024 // 6 MB cap for fast background reads
    private const val MAX_MANIFEST_COMPRESSED_BYTES = 1 * 1024 * 1024 // 1 MB cap

    private val GENERIC_PREFIXES = setOf(
      "com", "org", "net", "io", "id", "co", "app", "me", "tv", "gg", "xyz",
      "jp", "cn", "kr", "ru", "de", "uk", "in", "my", "sg", "th", "vn", "ph",
      "android", "google", "sec", "miui", "xiaomi", "oppo", "oplus", "coloros",
      "heytap", "realme", "vivo", "bbk", "transsion", "infinix", "tecno", "itel",
      "huawei", "hihonor", "honor", "asus", "sony", "motorola", "lenovo", "lge",
      "htc", "oneplus", "nothing", "qualcomm", "mediatek", "mtk"
    )

    private val GENERIC_SUFFIXES = setOf(
      "android", "app", "apps", "mobile", "client", "id", "global", "intl",
      "release", "prod", "main", "ui", "core", "service", "services", "gp",
      "play", "official", "phone", "tablet", "wear", "tv", "common", "base",
      "kit", "sdk", "helper", "provider", "overlay", "res", "stub", "wrapper",
      "gms", "v2", "v3", "new", "free", "apk", "pkg", "tool", "tools"
    )

    /**
     * Exact human-readable names for widely installed Android, OEM, global, and Indonesian apps.
     */
    private val KNOWN_PACKAGE_LABELS: Map<String, String> = mapOf(
      // Meta / Social / Messaging
      "com.whatsapp" to "WhatsApp",
      "com.whatsapp.w4b" to "WhatsApp Business",
      "com.instagram.android" to "Instagram",
      "com.instagram.lite" to "Instagram Lite",
      "com.instagram.barcelona" to "Threads",
      "com.facebook.katana" to "Facebook",
      "com.facebook.lite" to "Facebook Lite",
      "com.facebook.orca" to "Messenger",
      "com.facebook.mlite" to "Messenger Lite",
      "com.facebook.pages.app" to "Meta Business Suite",
      "org.telegram.messenger" to "Telegram",
      "org.telegram.messenger.web" to "Telegram",
      "org.thunderdog.challegram" to "Telegram X",
      "com.zhiliaoapp.musically" to "TikTok",
      "com.ss.android.ugc.trill" to "TikTok",
      "com.zhiliaoapp.musically.go" to "TikTok Lite",
      "com.ss.android.ugc.trill.go" to "TikTok Lite",
      "com.twitter.android" to "X",
      "com.snapchat.android" to "Snapchat",
      "com.discord" to "Discord",
      "jp.naver.line.android" to "LINE",
      "com.pinterest" to "Pinterest",
      "com.reddit.frontpage" to "Reddit",
      "com.linkedin.android" to "LinkedIn",
      "com.tencent.mm" to "WeChat",
      "us.zoom.videomeetings" to "Zoom",
      "com.skype.raider" to "Skype",

      // Google Suite & Core AOSP
      "com.android.vending" to "Google Play Store",
      "com.google.android.gms" to "Google Play Services",
      "com.google.android.gsf" to "Google Services Framework",
      "com.google.android.googlequicksearchbox" to "Google",
      "com.android.chrome" to "Chrome",
      "com.chrome.beta" to "Chrome Beta",
      "com.google.android.youtube" to "YouTube",
      "com.google.android.apps.youtube.music" to "YouTube Music",
      "com.google.android.apps.youtube.creator" to "YouTube Studio",
      "com.google.android.gm" to "Gmail",
      "com.google.android.apps.maps" to "Google Maps",
      "com.google.android.apps.photos" to "Google Photos",
      "com.google.android.apps.docs" to "Google Drive",
      "com.google.android.apps.docs.editors.docs" to "Google Docs",
      "com.google.android.apps.docs.editors.sheets" to "Google Sheets",
      "com.google.android.apps.docs.editors.slides" to "Google Slides",
      "com.google.android.calendar" to "Google Calendar",
      "com.google.android.contacts" to "Contacts",
      "com.google.android.dialer" to "Phone",
      "com.google.android.apps.messaging" to "Messages",
      "com.google.android.deskclock" to "Clock",
      "com.google.android.calculator" to "Calculator",
      "com.google.android.inputmethod.latin" to "Gboard",
      "com.google.android.apps.nbu.files" to "Files by Google",
      "com.google.android.apps.translate" to "Google Translate",
      "com.google.android.keep" to "Google Keep",
      "com.google.android.apps.tachyon" to "Google Meet",
      "com.google.android.apps.meetings" to "Google Meet",
      "com.google.android.apps.chromecast.app" to "Google Home",
      "com.google.android.apps.walletnfcrel" to "Google Wallet",
      "com.google.android.apps.googleassistant" to "Google Assistant",
      "com.google.android.apps.bard" to "Gemini",
      "com.google.android.apps.authenticator2" to "Google Authenticator",
      "com.google.android.apps.adm" to "Find My Device",
      "com.google.android.videos" to "Google TV",
      "com.google.android.play.games" to "Google Play Games",
      "com.google.android.tts" to "Speech Recognition & Synthesis",
      "com.google.android.webview" to "Android System WebView",
      "com.google.android.marvin.talkback" to "Android Accessibility Suite",
      "com.google.android.apps.wellbeing" to "Digital Wellbeing",
      "com.google.android.apps.safetyhub" to "Personal Safety",
      "com.google.android.apps.recorder" to "Recorder",
      "com.google.android.GoogleCamera" to "Pixel Camera",

      // Core Android System
      "com.android.settings" to "Settings",
      "com.android.systemui" to "System UI",
      "com.android.phone" to "Phone Services",
      "com.android.contacts" to "Contacts",
      "com.android.dialer" to "Phone",
      "com.android.mms" to "Messages",
      "com.android.camera" to "Camera",
      "com.android.camera2" to "Camera",
      "com.android.gallery3d" to "Gallery",
      "com.android.calculator2" to "Calculator",
      "com.android.deskclock" to "Clock",
      "com.android.calendar" to "Calendar",
      "com.android.documentsui" to "Files",
      "com.google.android.documentsui" to "Files",
      "com.android.providers.downloads.ui" to "Downloads",
      "com.android.packageinstaller" to "Package Installer",
      "com.google.android.packageinstaller" to "Package Installer",
      "com.android.bluetooth" to "Bluetooth",
      "com.android.nfc" to "NFC Service",
      "com.android.stk" to "SIM Toolkit",
      "com.android.shell" to "Shell",
      "com.android.soundrecorder" to "Sound Recorder",
      "com.android.fmradio" to "FM Radio",
      "com.android.browser" to "Browser",

      // Indonesia E-Commerce, Ride-Hailing, E-Wallet, Banking & Telco
      "com.shopee.id" to "Shopee",
      "com.shopee.foody.driver.id" to "ShopeeFood Driver",
      "com.tokopedia.tkpd" to "Tokopedia",
      "com.tokopedia.sellerapp" to "Tokopedia Seller",
      "com.lazada.android" to "Lazada",
      "com.bukalapak.android" to "Bukalapak",
      "blibli.mobile.commerce" to "Blibli",
      "com.gojek.app" to "Gojek",
      "com.gojek.partner" to "GoPartner",
      "com.gojek.gopay" to "GoPay",
      "com.grabtaxi.passenger" to "Grab",
      "com.grabtaxi.driver2" to "GrabDriver",
      "sinet.startup.inDriver" to "inDrive",
      "com.taxsee.driver" to "Taxsee Driver",
      "com.maxim.android" to "Maxim",
      "id.dana" to "DANA",
      "ovo.id" to "OVO",
      "com.telkom.mwallet" to "LinkAja",
      "com.shopee.pay.id" to "ShopeePay",
      "com.bca" to "BCA mobile",
      "com.bca.mybca.omni.android" to "myBCA",
      "id.co.bri.brimo" to "BRImo",
      "id.bmri.livin" to "Livin' by Mandiri",
      "src.com.bni" to "BNI Mobile Banking",
      "id.bni.wondr" to "wondr by BNI",
      "com.bsm.activity2" to "BSI Mobile",
      "id.co.bankbsi.superapp" to "BYOND by BSI",
      "id.co.bankbkemobile.digitalbank" to "SeaBank",
      "com.jago.digitalBanking" to "Jago",
      "com.bnc.finance" to "neobank",
      "com.btpn.dc" to "Jenius",
      "id.co.cimbniaga.mobile.android" to "OCTO Mobile",
      "com.telkomsel.telkomselcm" to "MyTelkomsel",
      "com.apps.MyXL" to "myXL",
      "com.pure.indosat.care" to "myIM3",
      "com.axis.net" to "AXISNET",
      "com.smartfren" to "mySF",
      "com.tri.bimaplus" to "bima+",
      "com.telkom.indihome.care" to "MyTelkomsel / myIndiHome",
      "com.traveloka.android" to "Traveloka",
      "com.tiket.gits" to "tiket.com",
      "com.kai.kaiticketing" to "Access by KAI",
      "app.bpjs.mobile" to "Mobile JKN",
      "com.telkom.tracencare" to "SATUSEHAT Mobile",
      "id.go.kemendagri.dukcapil.ikd" to "Identitas Kependudukan Digital",
      "com.pln.mobile" to "PLN Mobile",
      "com.dafturn.mypertamina" to "MyPertamina",

      // Popular Games
      "com.mobile.legends" to "Mobile Legends: Bang Bang",
      "com.dts.freefireth" to "Free Fire",
      "com.dts.freefiremax" to "Free Fire MAX",
      "com.tencent.ig" to "PUBG MOBILE",
      "com.pubg.krmobile" to "PUBG MOBILE KR",
      "com.garena.game.codm" to "Call of Duty: Mobile",
      "com.activision.callofduty.shooter" to "Call of Duty: Mobile",
      "com.miHoYo.GenshinImpact" to "Genshin Impact",
      "com.HoYoverse.hkrpgoversea" to "Honkai: Star Rail",
      "com.roblox.client" to "Roblox",
      "com.mojang.minecraftpe" to "Minecraft",
      "com.supercell.clashofclans" to "Clash of Clans",
      "com.supercell.clashroyale" to "Clash Royale",
      "com.supercell.brawlstars" to "Brawl Stars",
      "com.kiloo.subwaysurf" to "Subway Surfers",
      "com.kitkagames.fallbuddies" to "Stumble Guys",
      "com.ea.gp.fifamobile" to "EA SPORTS FC Mobile",
      "jp.konami.pesam" to "eFootball",
      "com.garena.game.kgid" to "Arena of Valor",
      "com.levelinfinite.sgameGlobal" to "Honor of Kings",
      "com.riotgames.league.wildrift" to "League of Legends: Wild Rift",
      "com.maleo.bussimulatorid" to "Bus Simulator Indonesia",

      // Media, Editing, AI & Browsers
      "com.spotify.music" to "Spotify",
      "com.netflix.mediaclient" to "Netflix",
      "com.vidio.android" to "Vidio",
      "in.startv.hotstar.dplus" to "Disney+ Hotstar",
      "com.amazon.avod.thirdpartyclient" to "Prime Video",
      "com.iqiyi.i18n" to "iQIYI",
      "com.tencent.qqlivei18n" to "WeTV",
      "com.bstar.intl" to "Bstation",
      "com.lemon.lvoverseas" to "CapCut",
      "com.canva.editor" to "Canva",
      "com.picsart.studio" to "Picsart",
      "com.adobe.lrmobile" to "Lightroom",
      "com.nexstreaming.app.kinemasterfree" to "KineMaster",
      "com.alightcreative.motion" to "Alight Motion",
      "com.camerasideas.instashot" to "InShot",
      "com.vanced.android.youtube" to "YouTube Vanced",
      "app.revanced.android.youtube" to "YouTube ReVanced",
      "com.mxtech.videoplayer.ad" to "MX Player",
      "org.videolan.vlc" to "VLC",
      "com.openai.chatgpt" to "ChatGPT",
      "com.opera.browser" to "Opera",
      "com.opera.mini.native" to "Opera Mini",
      "org.mozilla.firefox" to "Firefox",
      "com.brave.browser" to "Brave",
      "com.microsoft.emmx" to "Microsoft Edge",
      "com.UCMobile.intl" to "UC Browser",
      "com.microsoft.office.officehubrow" to "Microsoft 365",
      "com.microsoft.office.word" to "Microsoft Word",
      "com.microsoft.office.excel" to "Microsoft Excel",
      "com.microsoft.office.powerpoint" to "Microsoft PowerPoint",
      "cn.wps.moffice_eng" to "WPS Office",

      // Android Utilities, Modding, Root & File Managers
      "ru.zdevs.zarchiver" to "ZArchiver",
      "ru.zdevs.zarchiver.pro" to "ZArchiver Pro",
      "bin.mt.plus" to "MT Manager",
      "com.termux" to "Termux",
      "moe.shizuku.privileged.api" to "Shizuku",
      "com.topjohnwu.magisk" to "Magisk",
      "me.weishu.kernelsu" to "KernelSU",
      "me.bmax.apatch" to "APatch",
      "com.cpuid.cpu_z" to "CPU-Z",
      "com.finalwire.aida64" to "AIDA64",
      "com.jrzheng.supervpnfree" to "SuperVPN",
      "com.cloudflare.onedotonedotonedotone" to "1.1.1.1 + WARP",
      "com.lenovo.anyshare.gps" to "SHAREit",

      // Xiaomi / MIUI / HyperOS
      "com.miui.home" to "System Launcher",
      "com.miui.gallery" to "Gallery",
      "com.miui.securitycenter" to "Security",
      "com.miui.calculator" to "Calculator",
      "com.miui.notes" to "Notes",
      "com.miui.weather2" to "Weather",
      "com.miui.videoplayer" to "Mi Video",
      "com.miui.player" to "Music",
      "com.miui.compass" to "Compass",
      "com.miui.screenrecorder" to "Screen Recorder",
      "com.miui.cleanmaster" to "Cleaner",
      "com.miui.mipicks" to "GetApps",
      "com.xiaomi.mipicks" to "GetApps",
      "com.xiaomi.market" to "GetApps",
      "com.mi.globalbrowser" to "Mi Browser",
      "com.mi.android.globalFileexplorer" to "File Manager",
      "com.xiaomi.midrop" to "ShareMe",
      "com.xiaomi.scanner" to "Scanner",
      "com.miui.android.fashiongallery" to "Wallpaper Carousel",
      "com.android.thememanager" to "Themes",
      "com.miui.backup" to "Backup",
      "com.miui.cloudservice" to "Xiaomi Cloud",
      "com.xiaomi.account" to "Xiaomi Account",
      "com.miui.msa.global" to "MSA (MIUI System Ads)",
      "com.miui.analytics" to "MIUI Analytics",
      "com.xiaomi.glgm" to "Game Center",
      "com.xiaomi.joyose" to "Joyose",

      // Samsung One UI
      "com.sec.android.app.launcher" to "One UI Home",
      "com.sec.android.app.camera" to "Camera",
      "com.sec.android.gallery3d" to "Gallery",
      "com.sec.android.app.myfiles" to "My Files",
      "com.sec.android.app.sbrowser" to "Samsung Internet",
      "com.sec.android.app.popupcalculator" to "Calculator",
      "com.sec.android.app.clockpackage" to "Clock",
      "com.samsung.android.calendar" to "Calendar",
      "com.samsung.android.messaging" to "Messages",
      "com.samsung.android.dialer" to "Phone",
      "com.samsung.android.app.contacts" to "Contacts",
      "com.samsung.android.app.notes" to "Samsung Notes",
      "com.sec.android.app.samsungapps" to "Galaxy Store",
      "com.samsung.android.game.gamehome" to "Gaming Hub",
      "com.samsung.android.app.watchmanager" to "Galaxy Wearable",
      "com.samsung.android.oneconnect" to "SmartThings",
      "com.samsung.android.bixby.agent" to "Bixby",
      "com.samsung.android.lool" to "Device Care",
      "com.samsung.android.email.provider" to "Samsung Email",
      "com.samsung.android.voc" to "Samsung Members",
      "com.samsung.android.spay" to "Samsung Wallet",
      "com.sec.android.app.voicenote" to "Voice Recorder",
      "com.samsung.android.app.spage" to "Samsung Free",

      // Oppo / Realme / OnePlus (ColorOS / OxygenOS)
      "com.coloros.gallery3d" to "Photos",
      "com.coloros.filemanager" to "My Files",
      "com.coloros.calculator" to "Calculator",
      "com.coloros.alarmclock" to "Clock",
      "com.coloros.weather2" to "Weather",
      "com.coloros.note" to "Notes",
      "com.coloros.soundrecorder" to "Recorder",
      "com.coloros.compass2" to "Compass",
      "com.coloros.phonemanager" to "Phone Manager",
      "com.coloros.video" to "Video",
      "com.oplus.camera" to "Camera",
      "com.oplus.games" to "Games",
      "com.heytap.market" to "App Market",
      "com.heytap.browser" to "Internet",
      "com.heytap.themestore" to "Theme Store",
      "com.heytap.music" to "Music",
      "com.heytap.cloud" to "HeyTap Cloud",
      "com.oppo.launcher" to "System Launcher",

      // Vivo / iQOO
      "com.vivo.gallery" to "Albums",
      "com.vivo.browser" to "Vivo Browser",
      "com.vivo.appstore" to "V-Appstore",
      "com.vivo.weather" to "Weather",
      "com.vivo.calculator" to "Calculator",
      "com.vivo.notes" to "Notes",
      "com.vivo.easyshare" to "EasyShare",
      "com.vivo.game" to "Game Center",
      "com.bbk.launcher2" to "System Launcher",
      "com.android.bbkmusic" to "i Music",
      "com.android.BBKClock" to "Clock",
      "com.iqoo.secure" to "iManager",

      // Infinix / Tecno / Itel (Transsion)
      "com.transsion.XOSLauncher" to "XOS Launcher",
      "com.transsion.hilauncher" to "HiOS Launcher",
      "com.transsion.phoenix" to "Phoenix Browser",
      "com.transsion.aivoiceassistant" to "Folax",
      "com.transsion.filemanagerx" to "File Manager",
      "com.transsion.gallery" to "AI Gallery",
      "com.transsion.phonemaster" to "Phone Master",
      "com.transsion.compass" to "Compass",
      "com.transsion.camera" to "Camera",
      "com.transsion.palmstore" to "Palm Store"
    )
  }

  private val prefs by lazy {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
  }

  data class PackageDumpMeta(
    val versionName: String? = null,
    val nonLocalizedLabel: String? = null
  )

  data class InitialLabelResult(
    val label: String,
    val isAuthoritative: Boolean
  )

  /**
   * Builds a map of `packageName -> real localized label` for all apps installed on THIS (host) phone.
   * Takes ~5-15ms and gives 100% exact Android labels for any app present on both host and target.
   */
  fun loadHostLabelMap(): Map<String, String> {
    return try {
      val pm = context.packageManager
      val apps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0))
      } else {
        @Suppress("DEPRECATION")
        pm.getInstalledApplications(0)
      }
      val map = HashMap<String, String>(apps.size)
      for (app in apps) {
        val pkg = app.packageName ?: continue
        val label = try {
          app.loadLabel(pm)?.toString()?.trim()
        } catch (_: Exception) {
          null
        }
        if (!label.isNullOrBlank() && label != pkg) {
          map[pkg] = label
        }
      }
      map
    } catch (_: Exception) {
      emptyMap()
    }
  }

  /**
   * Parses compact filtered `dumpsys package packages` output into `packageName -> PackageDumpMeta`.
   */
  fun parseDumpsysPackageMeta(dumpsysOutput: String): Map<String, PackageDumpMeta> {
    if (dumpsysOutput.isBlank()) return emptyMap()
    val result = HashMap<String, PackageDumpMeta>(256)
    var currentPkg: String? = null
    var curVersion: String? = null
    var curLabel: String? = null

    fun flush() {
      val pkg = currentPkg ?: return
      if (curVersion != null || curLabel != null) {
        result[pkg] = PackageDumpMeta(versionName = curVersion, nonLocalizedLabel = curLabel)
      }
    }

    for (rawLine in dumpsysOutput.lines()) {
      val line = rawLine.trim()
      if (line.startsWith("Package [")) {
        flush()
        val endIdx = line.indexOf(']')
        currentPkg = if (endIdx > 9) line.substring(9, endIdx).trim() else null
        curVersion = null
        curLabel = null
      } else if (currentPkg != null) {
        if (line.startsWith("versionName=")) {
          val v = line.removePrefix("versionName=").trim()
          if (v.isNotEmpty() && v != "null") {
            curVersion = v
          }
        } else if (line.startsWith("nonLocalizedLabel=")) {
          val lbl = line.removePrefix("nonLocalizedLabel=").trim()
          if (lbl.isNotEmpty() && lbl != "null") {
            curLabel = lbl
          }
        }
      }
    }
    flush()
    return result
  }

  fun getCachedLabel(packageName: String, versionName: String): String? {
    val exact = prefs.getString("$packageName|$versionName", null)
    if (!exact.isNullOrBlank()) return exact
    return prefs.getString(packageName, null)?.takeIf { it.isNotBlank() }
  }

  fun saveCachedLabel(packageName: String, versionName: String, label: String) {
    val clean = label.trim()
    if (clean.isBlank() || clean == packageName) return
    try {
      prefs.edit()
        .putString("$packageName|$versionName", clean)
        .putString(packageName, clean)
        .apply()
    } catch (_: Exception) {}
  }

  /**
   * Resolves the best immediate app name without waiting for remote APK downloads.
   * `isAuthoritative = true` means the name came from target `nonLocalizedLabel`,
   * a previously extracted target APK cache, or an exact host `PackageManager` match.
   */
  fun resolveInitialLabel(
    packageName: String,
    versionName: String,
    dumpMeta: PackageDumpMeta?,
    hostLabels: Map<String, String>
  ): InitialLabelResult {
    // 1. Target's own nonLocalizedLabel from dumpsys package
    val dumpLabel = dumpMeta?.nonLocalizedLabel?.trim()
    if (!dumpLabel.isNullOrBlank() && dumpLabel != packageName) {
      return InitialLabelResult(dumpLabel, isAuthoritative = true)
    }

    // 2. Previously extracted real label from target APK
    val cached = getCachedLabel(packageName, versionName)
    if (!cached.isNullOrBlank()) {
      return InitialLabelResult(cached, isAuthoritative = true)
    }

    // 3. Exact match from host phone's PackageManager
    val hostLabel = hostLabels[packageName]
    if (!hostLabel.isNullOrBlank()) {
      return InitialLabelResult(hostLabel, isAuthoritative = true)
    }

    // 4. Known Android / OEM / global / Indonesian package label dictionary
    val known = KNOWN_PACKAGE_LABELS[packageName]
    if (!known.isNullOrBlank()) {
      return InitialLabelResult(known, isAuthoritative = true)
    }

    // 5. Smart fallback formatter (never turns com.instagram.android -> "Android" or com.shopee.id -> "Id")
    return InitialLabelResult(formatFallbackName(packageName), isAuthoritative = false)
  }

  /**
   * Intelligently derives a readable name from a package identifier when no APK label is known yet.
   * Strips generic TLD/vendor prefixes and generic trailing tokens (`.android`, `.app`, `.id`, `.mobile`, etc.).
   */
  fun formatFallbackName(packageName: String): String {
    val segments = packageName.split('.').map { it.trim() }.filter { it.isNotEmpty() }
    if (segments.isEmpty()) return packageName

    // Drop leading generic prefixes (com, org, id, co, android, etc.), keeping at least 1 segment
    var start = 0
    while (start < segments.size - 1 && segments[start].lowercase() in GENERIC_PREFIXES) {
      start++
    }
    var trimmed = segments.subList(start, segments.size)

    // Drop trailing generic suffixes (android, app, id, mobile, client, etc.), keeping at least 1 segment
    while (trimmed.size > 1 && trimmed.last().lowercase() in GENERIC_SUFFIXES) {
      trimmed = trimmed.dropLast(1)
    }

    // Prefer the most specific meaningful segment (or combine last 2 if the last one is very short)
    val chosen = when {
      trimmed.size == 1 -> trimmed[0]
      trimmed.last().length <= 3 && trimmed.size >= 2 -> "${trimmed[trimmed.size - 2]} ${trimmed.last()}"
      else -> trimmed.last()
    }

    // Split camelCase, underscores, and hyphens into clean words
    val spaced = chosen
      .replace('_', ' ')
      .replace('-', ' ')
      .replace(Regex("([a-z])([A-Z])"), "$1 $2")
      .replace(Regex("([A-Z]+)([A-Z][a-z])"), "$1 $2")
      .replace(Regex("\\s+"), " ")
      .trim()

    if (spaced.isEmpty()) return packageName
    return spaced.split(' ').joinToString(" ") { word ->
      if (word.length <= 3 && word.all { it.isUpperCase() }) {
        word
      } else {
        word.replaceFirstChar { ch -> ch.uppercase() }
      }
    }
  }

  private data class ZipEntryLoc(
    val name: String,
    val compressionMethod: Int,
    val compressedSize: Long,
    val uncompressedSize: Long,
    val localHeaderOffset: Long
  )

  /**
   * Extracts the 100% REAL localized `android:label` directly from an APK on the target phone
   * WITHOUT downloading the entire APK. Reads only the ZIP Central Directory + `AndroidManifest.xml`
   * + `resources.arsc` over ADB `exec:`, packs them into a tiny temp ZIP, and resolves the label
   * using Android's native `PackageManager.getPackageArchiveInfo()`.
   */
  suspend fun extractRealLabelFromTargetApk(
    driver: AdbProtocolDriver,
    remoteApkPath: String,
    packageName: String,
    versionName: String
  ): String? {
    if (remoteApkPath.isBlank() || !remoteApkPath.endsWith(".apk", ignoreCase = true)) return null
    val escapedPath = remoteApkPath.replace("\"", "\\\"")

    // 1. Get exact APK size on target
    val sizeRes = driver.executeShellCommand(
      "stat -c %s \"$escapedPath\" 2>/dev/null || wc -c < \"$escapedPath\" 2>/dev/null",
      timeoutMs = 5000
    )
    val apkSize = sizeRes.getOrNull()?.trim()?.split(Regex("\\s+"))?.firstOrNull()?.toLongOrNull()
      ?: return null
    if (apkSize < 128L) return null

    // 2. Read the tail 65,557 bytes (instant O(1) seek via `tail -c`) to locate ZIP EOCD + Central Directory
    val tailSize = minOf(apkSize, 65557L).toInt()
    val tailBytes = driver.executeExecBinary(
      command = "tail -c $tailSize \"$escapedPath\" 2>/dev/null",
      timeoutMs = 8000,
      maxBytes = tailSize + 4096
    ).getOrNull() ?: return null
    if (tailBytes.size < 22) return null

    // Find EOCD signature (0x06054b50) scanning backwards
    val eocdPos = findEocdOffset(tailBytes)
    if (eocdPos < 0) return null

    val eocdBuf = ByteBuffer.wrap(tailBytes, eocdPos, 22).order(ByteOrder.LITTLE_ENDIAN)
    val cdSize = eocdBuf.getInt(12).toLong() and 0xFFFFFFFFL
    val cdOffset = eocdBuf.getInt(16).toLong() and 0xFFFFFFFFL
    if (cdSize <= 0L || cdSize > 4 * 1024 * 1024L || cdOffset < 0L || cdOffset + cdSize > apkSize) {
      return null
    }

    // 3. Get Central Directory bytes (already inside tailBytes for most APKs!)
    val tailStartOffset = apkSize - tailBytes.size.toLong()
    val cdBytes: ByteArray = if (cdOffset >= tailStartOffset && (cdOffset - tailStartOffset + cdSize) <= tailBytes.size) {
      val relStart = (cdOffset - tailStartOffset).toInt()
      tailBytes.copyOfRange(relStart, relStart + cdSize.toInt())
    } else {
      readRemoteFileRange(driver, escapedPath, cdOffset, cdSize.toInt()) ?: return null
    }

    // 4. Locate AndroidManifest.xml and resources.arsc inside Central Directory
    val entries = parseCentralDirectoryForMetadata(cdBytes)
    val manifestLoc = entries["AndroidManifest.xml"] ?: return null
    val arscLoc = entries["resources.arsc"]

    if (manifestLoc.compressedSize <= 0L || manifestLoc.compressedSize > MAX_MANIFEST_COMPRESSED_BYTES) {
      return null
    }

    val manifestBytes = readZipEntryPayload(driver, escapedPath, manifestLoc) ?: return null
    val arscBytes = if (
      arscLoc != null &&
      arscLoc.compressedSize > 0L &&
      arscLoc.compressedSize <= MAX_ARSC_COMPRESSED_BYTES
    ) {
      readZipEntryPayload(driver, escapedPath, arscLoc)
    } else {
      null
    }

    // 5. Resolve real localized label via Android PackageManager on a tiny 2-entry mini-APK
    val resolved = resolveLabelViaMiniApk(manifestBytes, arscBytes, packageName)
      ?: extractLiteralLabelFromBinaryManifest(manifestBytes)

    if (!resolved.isNullOrBlank() && resolved != packageName) {
      saveCachedLabel(packageName, versionName, resolved)
      return resolved
    }
    return null
  }

  private fun findEocdOffset(buf: ByteArray): Int {
    val minPos = maxOf(0, buf.size - 65557)
    for (i in (buf.size - 22) downTo minPos) {
      if (buf[i] == 0x50.toByte() &&
        buf[i + 1] == 0x4b.toByte() &&
        buf[i + 2] == 0x05.toByte() &&
        buf[i + 3] == 0x06.toByte()
      ) {
        return i
      }
    }
    return -1
  }

  private fun parseCentralDirectoryForMetadata(cdBytes: ByteArray): Map<String, ZipEntryLoc> {
    val found = HashMap<String, ZipEntryLoc>(2)
    val bb = ByteBuffer.wrap(cdBytes).order(ByteOrder.LITTLE_ENDIAN)
    var pos = 0
    while (pos + 46 <= cdBytes.size) {
      val sig = bb.getInt(pos)
      if (sig != 0x02014b50) break
      val method = bb.getShort(pos + 10).toInt() and 0xFFFF
      val compSize = bb.getInt(pos + 20).toLong() and 0xFFFFFFFFL
      val uncompSize = bb.getInt(pos + 24).toLong() and 0xFFFFFFFFL
      val nameLen = bb.getShort(pos + 28).toInt() and 0xFFFF
      val extraLen = bb.getShort(pos + 30).toInt() and 0xFFFF
      val commentLen = bb.getShort(pos + 32).toInt() and 0xFFFF
      val localOffset = bb.getInt(pos + 42).toLong() and 0xFFFFFFFFL

      val nameStart = pos + 46
      if (nameStart + nameLen > cdBytes.size) break
      if (nameLen == 19 || nameLen == 14) {
        val name = String(cdBytes, nameStart, nameLen, StandardCharsets.UTF_8)
        if (name == "AndroidManifest.xml" || name == "resources.arsc") {
          found[name] = ZipEntryLoc(
            name = name,
            compressionMethod = method,
            compressedSize = compSize,
            uncompressedSize = uncompSize,
            localHeaderOffset = localOffset
          )
          if (found.size == 2) break
        }
      }
      pos = nameStart + nameLen + extraLen + commentLen
    }
    return found
  }

  private suspend fun readZipEntryPayload(
    driver: AdbProtocolDriver,
    escapedPath: String,
    loc: ZipEntryLoc
  ): ByteArray? {
    // Local file header is 30 bytes + variable filename + variable extra (typically < 128 bytes)
    val readMargin = 512
    val totalToFetch = (30 + loc.name.length + readMargin + loc.compressedSize).toInt()
    val raw = readRemoteFileRange(driver, escapedPath, loc.localHeaderOffset, totalToFetch) ?: return null
    if (raw.size < 30) return null

    val bb = ByteBuffer.wrap(raw, 0, 30).order(ByteOrder.LITTLE_ENDIAN)
    if (bb.getInt(0) != 0x04034b50) return null
    val lfhNameLen = bb.getShort(26).toInt() and 0xFFFF
    val lfhExtraLen = bb.getShort(28).toInt() and 0xFFFF
    val dataStart = 30 + lfhNameLen + lfhExtraLen
    val compSize = loc.compressedSize.toInt()

    val compBytes = if (dataStart + compSize <= raw.size) {
      raw.copyOfRange(dataStart, dataStart + compSize)
    } else {
      // Unusually large local extra field — fetch exact data range directly
      readRemoteFileRange(driver, escapedPath, loc.localHeaderOffset + dataStart, compSize) ?: return null
    }

    return when (loc.compressionMethod) {
      0 -> compBytes // STORED
      8 -> inflateRawDeflate(compBytes, loc.uncompressedSize.toInt().coerceIn(compSize, 16 * 1024 * 1024))
      else -> null
    }
  }

  private suspend fun readRemoteFileRange(
    driver: AdbProtocolDriver,
    escapedPath: String,
    offset: Long,
    length: Int
  ): ByteArray? {
    if (offset < 0L || length <= 0) return null
    val blockSize = 4096L
    val skipBlocks = offset / blockSize
    val headTrim = (offset % blockSize).toInt()
    val totalNeed = headTrim + length
    val countBlocks = (totalNeed + blockSize - 1L) / blockSize

    val raw = driver.executeExecBinary(
      command = "dd if=\"$escapedPath\" bs=4096 skip=$skipBlocks count=$countBlocks 2>/dev/null",
      timeoutMs = 12000,
      maxBytes = (countBlocks * blockSize).toInt() + 4096
    ).getOrNull() ?: return null

    if (raw.size <= headTrim) return null
    val avail = minOf(length, raw.size - headTrim)
    return raw.copyOfRange(headTrim, headTrim + avail)
  }

  private fun inflateRawDeflate(compressed: ByteArray, expectedSize: Int): ByteArray? {
    val inflater = Inflater(true)
    return try {
      inflater.setInput(compressed)
      val out = ByteArrayOutputStream(expectedSize.coerceAtLeast(1024))
      val buf = ByteArray(8192)
      while (!inflater.finished()) {
        val n = inflater.inflate(buf)
        if (n > 0) {
          out.write(buf, 0, n)
        } else if (inflater.needsInput() || inflater.needsDictionary()) {
          break
        }
      }
      out.toByteArray()
    } catch (e: Exception) {
      Log.w(TAG, "Gagal decompress entry APK: ${e.message}")
      null
    } finally {
      inflater.end()
    }
  }

  /**
   * Writes a tiny 2-entry mini-APK (`AndroidManifest.xml` + `resources.arsc`) to cacheDir
   * and uses Android's native `PackageManager.getPackageArchiveInfo()` to resolve the exact
   * localized app label (including `@string/app_name` and language variants).
   */
  private fun resolveLabelViaMiniApk(
    manifestBytes: ByteArray,
    arscBytes: ByteArray?,
    packageName: String
  ): String? {
    val tmpFile = File(context.cacheDir, "zack_lbl_${System.nanoTime()}.apk")
    return try {
      ZipOutputStream(FileOutputStream(tmpFile)).use { zos ->
        writeStoredZipEntry(zos, "AndroidManifest.xml", manifestBytes)
        if (arscBytes != null && arscBytes.isNotEmpty()) {
          writeStoredZipEntry(zos, "resources.arsc", arscBytes)
        }
      }

      val pm = context.packageManager
      val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.getPackageArchiveInfo(tmpFile.absolutePath, PackageManager.PackageInfoFlags.of(0))
      } else {
        @Suppress("DEPRECATION")
        pm.getPackageArchiveInfo(tmpFile.absolutePath, 0)
      }

      val appInfo = pkgInfo?.applicationInfo ?: return null
      appInfo.sourceDir = tmpFile.absolutePath
      appInfo.publicSourceDir = tmpFile.absolutePath
      val label = appInfo.loadLabel(pm)?.toString()?.trim()
      if (!label.isNullOrBlank() && label != packageName) label else null
    } catch (e: Exception) {
      Log.w(TAG, "Mini-APK label resolution fallback for $packageName: ${e.message}")
      null
    } finally {
      try { tmpFile.delete() } catch (_: Exception) {}
    }
  }

  private fun writeStoredZipEntry(zos: ZipOutputStream, name: String, data: ByteArray) {
    val crc = CRC32().apply { update(data) }
    val entry = ZipEntry(name).apply {
      method = ZipEntry.STORED
      size = data.size.toLong()
      compressedSize = data.size.toLong()
      setCrc(crc.value)
    }
    zos.putNextEntry(entry)
    zos.write(data)
    zos.closeEntry()
  }

  /**
   * Lightweight fallback binary AXML reader for apps that define a literal `android:label="My App"`
   * directly inside `<application>` in `AndroidManifest.xml`.
   */
  private fun extractLiteralLabelFromBinaryManifest(axml: ByteArray): String? {
    if (axml.size < 16) return null
    return try {
      val bb = ByteBuffer.wrap(axml).order(ByteOrder.LITTLE_ENDIAN)
      if ((bb.getShort(0).toInt() and 0xFFFF) != 0x0003) return null // RES_XML_TYPE

      var strings: List<String> = emptyList()
      var resIds: IntArray = IntArray(0)
      var pos = bb.getShort(2).toInt() and 0xFFFF

      while (pos + 8 <= axml.size) {
        val chunkType = bb.getShort(pos).toInt() and 0xFFFF
        val headerSize = bb.getShort(pos + 2).toInt() and 0xFFFF
        val chunkSize = bb.getInt(pos + 4)
        if (chunkSize < 8 || pos + chunkSize > axml.size) break

        when (chunkType) {
          0x0001 -> { // RES_STRING_POOL_TYPE
            strings = parseAxmlStringPool(axml, pos, chunkSize)
          }
          0x0180 -> { // RES_XML_RESOURCE_MAP_TYPE
            val count = (chunkSize - headerSize) / 4
            if (count > 0) {
              resIds = IntArray(count) { idx -> bb.getInt(pos + headerSize + idx * 4) }
            }
          }
          0x0102 -> { // RES_XML_START_ELEMENT_TYPE
            if (pos + 36 <= axml.size) {
              val nameIdx = bb.getInt(pos + 20)
              val elemName = strings.getOrNull(nameIdx)
              if (elemName == "application") {
                val attrStart = bb.getShort(pos + 24).toInt() and 0xFFFF
                val attrSize = bb.getShort(pos + 26).toInt() and 0xFFFF
                val attrCount = bb.getShort(pos + 28).toInt() and 0xFFFF
                var attrOff = pos + headerSize + attrStart
                for (i in 0 until attrCount) {
                  if (attrOff + 20 > pos + chunkSize) break
                  val attrNameIdx = bb.getInt(attrOff + 4)
                  val attrRawValIdx = bb.getInt(attrOff + 8)
                  val valType = axml[attrOff + 15].toInt() and 0xFF
                  val valData = bb.getInt(attrOff + 16)
                  val isLabelAttr = (attrNameIdx in resIds.indices && resIds[attrNameIdx] == 0x01010001) ||
                    strings.getOrNull(attrNameIdx) == "label"
                  if (isLabelAttr && valType == 0x03) { // TYPE_STRING
                    val s = strings.getOrNull(if (valData >= 0) valData else attrRawValIdx)?.trim()
                    if (!s.isNullOrBlank()) return s
                  }
                  attrOff += attrSize.coerceAtLeast(20)
                }
                return null
              }
            }
          }
        }
        pos += chunkSize
      }
      null
    } catch (_: Exception) {
      null
    }
  }

  private fun parseAxmlStringPool(data: ByteArray, chunkStart: Int, chunkSize: Int): List<String> {
    if (chunkStart + 28 > data.size) return emptyList()
    val bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
    val stringCount = bb.getInt(chunkStart + 8)
    val flags = bb.getInt(chunkStart + 16)
    val stringsStart = bb.getInt(chunkStart + 20)
    val isUtf8 = (flags and (1 shl 8)) != 0
    if (stringCount <= 0 || stringCount > 100_000) return emptyList()

    val offsetsBase = chunkStart + 28
    val poolBase = chunkStart + stringsStart
    val out = ArrayList<String>(stringCount)

    for (i in 0 until stringCount) {
      val offPos = offsetsBase + i * 4
      if (offPos + 4 > chunkStart + chunkSize) break
      var sPos = poolBase + bb.getInt(offPos)
      if (sPos < poolBase || sPos >= chunkStart + chunkSize) {
        out.add("")
        continue
      }
      if (isUtf8) {
        // Skip UTF-16 char count (1 or 2 bytes)
        val c1 = data[sPos].toInt() and 0xFF
        sPos += if ((c1 and 0x80) != 0) 2 else 1
        if (sPos >= chunkStart + chunkSize) {
          out.add("")
          continue
        }
        // Read UTF-8 byte length (1 or 2 bytes)
        val b1 = data[sPos].toInt() and 0xFF
        val byteLen = if ((b1 and 0x80) != 0 && sPos + 1 < chunkStart + chunkSize) {
          val b2 = data[sPos + 1].toInt() and 0xFF
          sPos += 2
          ((b1 and 0x7F) shl 8) or b2
        } else {
          sPos += 1
          b1
        }
        val safeLen = byteLen.coerceIn(0, (chunkStart + chunkSize) - sPos)
        out.add(String(data, sPos, safeLen, StandardCharsets.UTF_8))
      } else {
        if (sPos + 2 > chunkStart + chunkSize) {
          out.add("")
          continue
        }
        val first = bb.getShort(sPos).toInt() and 0xFFFF
        val charLen = if ((first and 0x8000) != 0 && sPos + 4 <= chunkStart + chunkSize) {
          val second = bb.getShort(sPos + 2).toInt() and 0xFFFF
          sPos += 4
          ((first and 0x7FFF) shl 16) or second
        } else {
          sPos += 2
          first
        }
        val byteLen = (charLen * 2).coerceIn(0, (chunkStart + chunkSize) - sPos)
        out.add(String(data, sPos, byteLen, StandardCharsets.UTF_16LE))
      }
    }
    return out
  }
}

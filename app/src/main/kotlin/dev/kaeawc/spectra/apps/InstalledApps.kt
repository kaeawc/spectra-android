package dev.kaeawc.spectra.apps

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.content.res.XmlResourceParser
import android.os.Build
import org.xmlpull.v1.XmlPullParser

/** One installed app as the engine's `AppMetadata` describes it. */
data class InstalledApp(
    val uid: Int,
    val packageName: String,
    val label: String,
    val permissions: List<String>,
    val hosts: List<HostEntry>,
    /** Why the hosts could not be read, if they could not. */
    val hostsError: String?,
)

/**
 * The apps with a launcher entry (what the manifest's `<queries>` makes visible), with their
 * requested permissions and the hosts their network security config names.
 */
class InstalledApps(private val pm: PackageManager) {
    fun load(): List<InstalledApp> {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val packages = queryActivities(launcher).map { it.activityInfo.packageName }.distinct()
        return packages.mapNotNull(::describe).sortedBy { it.label.lowercase() }
    }

    // Reading another app's resources can fail in many ways; each just leaves its hosts unknown.
    @Suppress("TooGenericExceptionCaught")
    private fun describe(packageName: String): InstalledApp? {
        val info =
            try {
                packageInfo(packageName, PackageManager.GET_PERMISSIONS)
            } catch (_: PackageManager.NameNotFoundException) {
                return null
            }
        val app = info.applicationInfo ?: return null
        val (hosts, hostsError) =
            try {
                declaredHosts(app) to null
            } catch (e: Exception) {
                emptyList<HostEntry>() to (e.message ?: e.javaClass.simpleName)
            }
        return InstalledApp(
            uid = app.uid,
            packageName = packageName,
            label = pm.getApplicationLabel(app).toString(),
            permissions = info.requestedPermissions?.toList().orEmpty().sorted(),
            hosts = hosts,
            hostsError = hostsError,
        )
    }

    private fun queryActivities(intent: Intent): List<ResolveInfo> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION") pm.queryIntentActivities(intent, 0)
        }

    private fun packageInfo(packageName: String, flags: Int): PackageInfo =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION") pm.getPackageInfo(packageName, flags)
        }

    /**
     * There is no public field for an app's network security config, so this reads the
     * `android:networkSecurityConfig` resource from its compiled manifest, then that XML resource.
     */
    private fun declaredHosts(app: ApplicationInfo): List<HostEntry> {
        val res = pm.getResourcesForApplication(app)
        val configId =
            res.assets.openXmlResourceParser(MANIFEST).use { parser ->
                var id = 0
                var manifestPackage: String? = null
                while (parser.next() != XmlPullParser.END_DOCUMENT) {
                    if (parser.eventType != XmlPullParser.START_TAG) continue
                    when (parser.name) {
                        "manifest" -> manifestPackage = parser.getAttributeValue(null, "package")
                        "application" -> {
                            id =
                                parser.getAttributeResourceValue(
                                    ANDROID_NS,
                                    "networkSecurityConfig",
                                    0,
                                )
                            break
                        }
                    }
                }
                check(manifestPackage == null || manifestPackage == app.packageName) {
                    "read the manifest of $manifestPackage"
                }
                id
            }
        if (configId == 0) return emptyList()
        return res.getXml(configId).use { NetworkSecurityConfig.declaredHosts(it.events()) }
    }

    private fun XmlResourceParser.events(): Sequence<XmlEvent> = sequence {
        while (true) {
            when (next()) {
                XmlPullParser.END_DOCUMENT -> break
                XmlPullParser.START_TAG ->
                    yield(
                        XmlEvent.Start(
                            name,
                            (0 until attributeCount).associate {
                                getAttributeName(it) to getAttributeValue(it)
                            },
                        ),
                    )
                XmlPullParser.TEXT -> yield(XmlEvent.Text(text))
                XmlPullParser.END_TAG -> yield(XmlEvent.End(name))
            }
        }
    }

    private companion object {
        const val MANIFEST = "AndroidManifest.xml"
        const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    }
}

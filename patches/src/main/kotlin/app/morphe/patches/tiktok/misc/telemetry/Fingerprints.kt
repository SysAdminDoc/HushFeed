/*
 * Forked from:
 * https://github.com/hxreborn/hxreborn-tiktok-patches/blob/56a335ce780de6da2d03d2b6dd8b00b98f22e26c/patches/src/main/kotlin/app/morphe/patches/tiktok/misc/telemetry/Fingerprints.kt
 * (GPL-3.0, a fork of tiktok-patches-for-morphe). Its header cites a ReVanced path that never
 * held this file.
 * Npth task selectors adapted from kveld9/kveld-morphe-patches at
 * fcb1768620b8f98a6dd31e801074589ce9a63356 (GPL-3.0).
 * That commit was on GitHub. The project has since moved to
 * https://codeberg.org/kveld9/kveld-morphe-patches
 */
package app.morphe.patches.tiktok.misc.telemetry

import app.morphe.patcher.Fingerprint
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val APP_LOG_DESCRIPTOR = "Lcom/bytedance/applog/AppLog;"
private const val APPS_FLYER_LIB_DESCRIPTOR = "Lcom/appsflyer/AppsFlyerLib;"
private const val BD_LOCATION_CONFIG_DESCRIPTOR = "Lcom/bytedance/bdlocation/client/BDLocationConfig;"
private const val FIREBASE_ANALYTICS_DESCRIPTOR = "Lcom/google/firebase/analytics/FirebaseAnalytics;"
private const val MONITOR_CRASH_DESCRIPTOR = "Lcom/bytedance/crash/MonitorCrash;"

private val publicStaticAccessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC)
private val publicFinalAccessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL)

internal object AppLogOnEventFingerprint : Fingerprint(
    definingClass = APP_LOG_DESCRIPTOR,
    name = "onEvent",
    accessFlags = publicStaticAccessFlags,
    returnType = "V",
    parameters = listOf("Ljava/lang/String;"),
)

internal object AppLogOnEventV3StringFingerprint : Fingerprint(
    definingClass = APP_LOG_DESCRIPTOR,
    name = "onEventV3",
    accessFlags = publicStaticAccessFlags,
    returnType = "V",
    parameters = listOf("Ljava/lang/String;"),
)

internal object AppLogOnEventV3JsonFingerprint : Fingerprint(
    definingClass = APP_LOG_DESCRIPTOR,
    name = "onEventV3",
    accessFlags = publicStaticAccessFlags,
    returnType = "V",
    parameters = listOf("Ljava/lang/String;", "Lorg/json/JSONObject;"),
)

internal object AppLogOnEventV3BundleFingerprint : Fingerprint(
    definingClass = APP_LOG_DESCRIPTOR,
    name = "onEventV3",
    accessFlags = publicStaticAccessFlags,
    returnType = "V",
    parameters = listOf("Ljava/lang/String;", "Landroid/os/Bundle;"),
)

internal object AppLogOnMiscEventFingerprint : Fingerprint(
    definingClass = APP_LOG_DESCRIPTOR,
    name = "onMiscEvent",
    accessFlags = publicStaticAccessFlags,
    returnType = "V",
    parameters = listOf("Ljava/lang/String;", "Lorg/json/JSONObject;"),
)

internal object AppLogFlushFingerprint : Fingerprint(
    definingClass = APP_LOG_DESCRIPTOR,
    name = "flush",
    accessFlags = publicStaticAccessFlags,
    returnType = "V",
    parameters = emptyList(),
)

internal object AppLogFlushAsyncFingerprint : Fingerprint(
    definingClass = APP_LOG_DESCRIPTOR,
    name = "flushAsync",
    accessFlags = publicStaticAccessFlags,
    returnType = "V",
    parameters = emptyList(),
)

internal object AppLogOnActivityPauseFingerprint : Fingerprint(
    definingClass = APP_LOG_DESCRIPTOR,
    name = "onActivityPause",
    accessFlags = publicStaticAccessFlags,
    returnType = "V",
    parameters = emptyList(),
)

internal object InitAppsFlyerClassFingerprint : Fingerprint(
    name = "<clinit>",
    strings = listOf("XY8Lpakui8g4kBcposRgxA"),
)

internal object InitAppsFlyerRunFingerprint : Fingerprint(
    classFingerprint = InitAppsFlyerClassFingerprint,
    name = "run",
    returnType = "V",
    parameters = listOf("Landroid/content/Context;"),
)

internal object AppsFlyerGetInstanceFingerprint : Fingerprint(
    definingClass = APPS_FLYER_LIB_DESCRIPTOR,
    name = "getInstance",
    accessFlags = publicStaticAccessFlags,
    returnType = APPS_FLYER_LIB_DESCRIPTOR,
    parameters = emptyList(),
)

internal object AppsFlyerLogEventFingerprint : Fingerprint(
    definingClass = APPS_FLYER_LIB_DESCRIPTOR,
    name = "logEvent",
    returnType = "V",
    parameters = listOf(
        "Landroid/content/Context;",
        "Ljava/lang/String;",
        "Ljava/util/Map;",
    ),
)

internal object AppsFlyerLogLocationFingerprint : Fingerprint(
    definingClass = APPS_FLYER_LIB_DESCRIPTOR,
    name = "logLocation",
    returnType = "V",
    parameters = listOf("Landroid/content/Context;", "D", "D"),
)

internal object BDLocationSetUploadFingerprint : Fingerprint(
    definingClass = BD_LOCATION_CONFIG_DESCRIPTOR,
    name = "setUpload",
    accessFlags = publicStaticAccessFlags,
    returnType = "V",
    parameters = listOf("Z"),
)

internal object BDLocationIsUploadFingerprint : Fingerprint(
    definingClass = BD_LOCATION_CONFIG_DESCRIPTOR,
    name = "isUpload",
    accessFlags = publicStaticAccessFlags,
    returnType = "Z",
    parameters = emptyList(),
)

internal object BDLocationIsUploadGPSFingerprint : Fingerprint(
    definingClass = BD_LOCATION_CONFIG_DESCRIPTOR,
    name = "isUploadGPS",
    accessFlags = publicStaticAccessFlags,
    returnType = "Z",
    parameters = emptyList(),
)

internal object BDLocationIsUploadLocationFingerprint : Fingerprint(
    definingClass = BD_LOCATION_CONFIG_DESCRIPTOR,
    name = "isUploadLocation",
    accessFlags = publicStaticAccessFlags,
    returnType = "Z",
    parameters = emptyList(),
)

internal object FirebaseSetCurrentScreenFingerprint : Fingerprint(
    definingClass = FIREBASE_ANALYTICS_DESCRIPTOR,
    name = "setCurrentScreen",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
    returnType = "V",
    parameters = listOf(
        "Landroid/app/Activity;",
        "Ljava/lang/String;",
        "Ljava/lang/String;",
    ),
)

internal object MonitorCrashReportCustomErrFingerprint : Fingerprint(
    definingClass = MONITOR_CRASH_DESCRIPTOR,
    name = "reportCustomErr",
    accessFlags = listOf(AccessFlags.PUBLIC),
    returnType = "V",
    parameters = listOf("Ljava/lang/String;", "Ljava/lang/String;", "Ljava/lang/Throwable;"),
)

internal object MonitorCrashReportEventFingerprint : Fingerprint(
    definingClass = MONITOR_CRASH_DESCRIPTOR,
    name = "reportEvent",
    accessFlags = listOf(AccessFlags.PUBLIC),
    returnType = "V",
    parameters = listOf(
        "Ljava/lang/String;",
        "I",
        "Lorg/json/JSONObject;",
        "Lorg/json/JSONObject;",
    ),
)

internal object NpthCoreInitTaskFingerprint : Fingerprint(
    definingClass = "Lcom/ss/android/ugc/aweme/legoImp/task/NpthCoreInitTask;",
    name = "run",
    accessFlags = publicFinalAccessFlags,
    returnType = "V",
    parameters = listOf("Landroid/content/Context;"),
)

internal object NpthSecondInitTaskFingerprint : Fingerprint(
    definingClass = "Lcom/ss/android/ugc/aweme/legoImp/task/NpthSecondInitTask;",
    name = "run",
    accessFlags = publicFinalAccessFlags,
    returnType = "V",
    parameters = listOf("Landroid/content/Context;"),
)

/**
 * The job that uploads the heap dumps TikTok's memory monitor writes to files/liko. Its start
 * hands the job to an upload thread and answers true. The job can't be switched off in the
 * manifest, since TikTok schedules it by name and JobScheduler.schedule throws for a disabled
 * service (48.4.2 `LX/0sZe;->LIZ()V`). Lite 47.8.2, which this patch doesn't target, has no such job.
 */
internal object HprofUploadJobStartFingerprint : Fingerprint(
    definingClass = "Lcom/bytedance/memdump/upload/HprofUploadJobService;",
    name = "onStartJob",
    returnType = "Z",
    parameters = listOf("Landroid/app/job/JobParameters;"),
)

/**
 * The AppLog pack send. The pack worker and the real-time sender hand it a pack and read the
 * status it returns, and it parses the server's config out of the response. The forward worker
 * and the priority uploader post on their own, through the SDK's network client, and have
 * fingerprints of their own below. On 47.0.3 it is LX/03R3;->LJFF([String], [B, config,
 * [String], I, String, Map, Z, I, pack)I. Named by the two strings only it carries together: the
 * response's magic tag and the forward header, both of which the SDK has kept across builds.
 */
internal object AppLogSendPackFingerprint : Fingerprint(
    returnType = "I",
    strings = listOf("ss_app_log", "applog_forward"),
    custom = { method, _ ->
        method.parameterTypes.size == 10 && method.parameterTypes[1].toString() == "[B"
    },
)

/**
 * The AppLog forward send. The forward worker reads the events flagged for forwarding out of
 * its own table, deletes them, and posts each pack to the forward hosts straight through the
 * SDK's network client, never through the pack send above. On 47.0.3 it is
 * LX/0Aom;->LJII(I, List, JSONObject)V. Named by its own log line, which the SDK has kept
 * across builds, and by its shape.
 */
internal object AppLogForwardSendFingerprint : Fingerprint(
    returnType = "V",
    strings = listOf("trySendForward start requestId={}, url={}"),
    custom = { method, _ ->
        method.parameterTypes.size == 3 &&
            method.parameterTypes[1].toString() == "Ljava/util/List;" &&
            method.parameterTypes[2].toString() == "Lorg/json/JSONObject;"
    },
)

/**
 * The AppLog priority uploader: events the SDK sends ahead of the pack queue, posted straight
 * through its network client. The native priority engine posts through the same method. Its
 * callers take a 2xx reply whose data says message success and magic_tag ss_app_log as
 * delivered and drop the events. Real names on every fixture.
 */
internal object AppLogPrioritySendFingerprint : Fingerprint(
    definingClass = "Lcom/bytedance/applog/priority/PriorityCallbackImpl;",
    name = "doHttpPost",
    returnType = "Lcom/bytedance/applog/priority/PriorityHttpResponse;",
    parameters = listOf("Ljava/lang/String;", "[B", "Lkotlin/Pair;"),
)

/**
 * The install SDK's activation check. Once a start, the SDK's active job fetches the log host's
 * app_alert_check path with the advertising id, carrier, SIM region and time zone in the query,
 * and reads the reply for the word success. This static helper is the one place that fetch goes
 * out: it takes the SDK's client, the URL and the headers and answers whether the reply said
 * success. On 47.0.3 it is LX/0fx7;->LIZ(client, String, Z, LX/07Wh, Z, HashMap)Z. Named by the
 * tag its error lines carry, which the SDK has kept across builds, and by its shape.
 */
internal object InstallActiveCheckFingerprint : Fingerprint(
    returnType = "Z",
    strings = listOf("Register#active http error = "),
    custom = { method, _ ->
        method.parameterTypes.size == 6 &&
            method.parameterTypes[1].toString() == "Ljava/lang/String;" &&
            method.parameterTypes[5].toString() == "Ljava/util/HashMap;"
    },
)

/**
 * The performance monitoring SDK's two batch uploads, an older and a newer copy of one method:
 * the batch's log types and the batch in, whether it was delivered out. Both post to
 * /monitor/collect/batch/ and its siblings on the mon hosts, traces included. Named by the two
 * settings a reply can make them store, which no other method taking a batch reads together. On
 * 48.3.3 they are LX/0sUP;->LJFF and LX/0pTl;->LJFF. Found by the HushPine telemetry check.
 */
internal object MonitoringBatchSendFingerprint : Fingerprint(
    returnType = "Z",
    strings = listOf("dict_interval", "force_zstd_timestamp"),
    custom = { method, _ -> takesMonitoringBatch(method) },
)

/**
 * Where the monitoring SDK posts the exceptions it caught in itself, straight through its HTTP
 * service. Named by the two parts of its debug line. On 48.4.2 it is LX/0sUL;->LIZJ.
 */
internal object MonitoringErrorSendFingerprint : Fingerprint(
    returnType = "V",
    strings = listOf("APM-CustomException", "http request:url:"),
    custom = { method, _ -> takesMonitoringBatch(method) },
)

/**
 * Where the monitoring SDK reports an exception of its own as an event, under app ID 44444 and not
 * TikTok's: the address and the event's bytes in, nothing out. On 48.4.2 it is LX/04MH;->LIZIZ
 * (48.3.3 LX/03wX;->LIZIZ). 48.4.2 moved the gzip and its Content-Encoding header out to a helper,
 * so the method is named by the app ID and the post it makes.
 */
internal object MonitoringSelfReportFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("Ljava/lang/String;", "[B"),
    strings = listOf("aid", "44444"),
    custom = { method, _ ->
        method.implementation?.instructions?.any { instruction ->
            instruction.getReference<MethodReference>()?.let {
                it.definingClass == "Lcom/bytedance/services/apm/api/IHttpService;" && it.name == "doPost"
            } == true
        } == true
    },
)

/**
 * Where the monitoring SDK asks the mon host for commands, at most every two minutes: turn a kind of
 * logging on, or send files and logs kept on the phone. Nothing in and nothing out. Named by its
 * debug line and the path. On 48.4.2 it is LX/0sOD;->LIZ.
 */
internal object MonitoringCommandPollFingerprint : Fingerprint(
    returnType = "V",
    parameters = emptyList(),
    strings = listOf("/monitor/collect/c/cloudcontrol/get", "fetchCommandImmediately: url="),
)

/** A string and the SDK's own holder of the bytes to send. */
internal fun takesMonitoringBatch(method: Method): Boolean =
    method.parameterTypes.size == 2 && method.parameterTypes[0].toString() == "Ljava/lang/String;" &&
        method.parameterTypes[1].toString().startsWith("L")

internal const val ORBU_LOG_PARAMS = "Lttp/orbu/sdk/logging/LogParams;"
internal const val ORBU_LOG_BODY = "Lttp/orbu/sdk/network/request/APIPutLogsDetailsBody;"
internal const val RESOLVER_LOOKUP_HOST = "whoami.akamai.net"

/**
 * The Orbu SDK's log upload: the suspend call that builds a put-logs body and posts it to
 * proxy.telemetry.us-ashburn-1.oci.oraclecloud.com, the host #379's DNS log shows being called
 * thousands of times a day. The SDK's classes are renamed but its model classes keep their
 * names. Only this implementation builds the body (47.9.3: Lttpobfuscated/ld;->a).
 */
internal object OrbuLogSendFingerprint : Fingerprint(
    returnType = "Ljava/lang/Object;",
    parameters = listOf(ORBU_LOG_PARAMS, "L"),
    custom = { method, _ -> buildsOrbuLogBody(method) },
)

internal fun buildsOrbuLogBody(method: Method): Boolean =
    method.implementation?.instructions?.any {
        it.getReference<MethodReference>()?.returnType == ORBU_LOG_BODY
    } == true

/**
 * The lookups of whoami.akamai.net, TikTok's way of learning which DNS resolver the phone uses.
 * Seven copies on 47.9.3, in the video and upload libraries and two renamed classes.
 */
internal object ResolverLookupFingerprint : Fingerprint(strings = listOf(RESOLVER_LOOKUP_HOST))

internal const val ORBU_SERVER_TYPE = "Lttp/orbu/sdk/configuration/model/ServerAPIType;"
internal const val ORBU_SERVER_CONFIG = "Lttp/orbu/sdk/configuration/model/ServerConfig;"

/**
 * The default base URL of each Orbu server type (#379). LOGGING, SAMPLING and CHALLENGE all
 * default to proxy.telemetry.us-ashburn-1.oci.oraclecloud.com, and this getter is the only
 * reader of the field. The SDK's model classes keep their names.
 */
internal object OrbuServerTypeBaseUrlFingerprint : Fingerprint(
    definingClass = ORBU_SERVER_TYPE,
    name = "getBaseUrl",
    returnType = "Ljava/lang/String;",
    parameters = listOf(),
)

/**
 * The one constructor of an Orbu server config (#379), the base URL the SDK's interceptor
 * rewrites every request's host to. Defaults, fallbacks and remote configs parsed from JSON all
 * come through it, with the base URL second after the server type.
 */
internal object OrbuServerConfigInitFingerprint : Fingerprint(
    definingClass = ORBU_SERVER_CONFIG,
    name = "<init>",
    custom = { method, _ ->
        method.parameterTypes.size >= 2 &&
            method.parameterTypes[0].toString() == ORBU_SERVER_TYPE &&
            method.parameterTypes[1].toString() == "Ljava/lang/String;"
    },
)
